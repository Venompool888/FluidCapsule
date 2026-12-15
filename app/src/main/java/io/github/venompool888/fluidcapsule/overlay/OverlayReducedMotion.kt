package io.github.venompool888.fluidcapsule.overlay

import android.animation.ValueAnimator
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings

/**
 * Pure, testable single-observer cache for the system reduced-motion setting
 * (`Settings.Global.ANIMATOR_DURATION_SCALE`), eliminating per-VSYNC Binder IPCs
 * inside Choreographer `doFrame()` callbacks.
 */
internal class ReducedMotionCache(
    private val readSystemReducedMotion: () -> Boolean,
    private val registerObserver: (onChanged: () -> Unit) -> Boolean,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val fallbackCacheTtlMs: Long = 1_000L,
) {
    @Volatile
    private var cachedValue: Boolean? = null

    @Volatile
    private var dirty: Boolean = true

    @Volatile
    private var observerRegistered: Boolean = false

    @Volatile
    private var lastReadMillis: Long = 0L

    private val lock = Any()

    fun isReducedMotion(): Boolean {
        val snapshot = cachedValue
        if (observerRegistered && !dirty && snapshot != null) {
            return snapshot
        }
        return synchronized(lock) {
            val current = cachedValue
            if (observerRegistered && !dirty && current != null) {
                return@synchronized current
            }
            if (!observerRegistered) {
                val registered = runCatching {
                    registerObserver { invalidate() }
                }.getOrDefault(false)
                if (registered) {
                    observerRegistered = true
                } else if (current != null && !dirty && (nowMillis() - lastReadMillis) < fallbackCacheTtlMs) {
                    return@synchronized current
                }
            }
            val fresh = runCatching { readSystemReducedMotion() }.getOrDefault(false)
            cachedValue = fresh
            dirty = false
            lastReadMillis = nowMillis()
            fresh
        }
    }

    fun invalidate() {
        dirty = true
    }

    fun refresh(): Boolean {
        invalidate()
        return isReducedMotion()
    }
}

/**
 * Process-wide cached reduced-motion state for overlay views & animations, backed by
 * a single [ContentObserver] on `ANIMATOR_DURATION_SCALE`.
 */
internal object OverlayReducedMotion {
    @Volatile
    private var cache: ReducedMotionCache? = null

    private val initLock = Any()

    fun isReducedMotion(context: Context): Boolean {
        val resolvedCache = getOrCreateCache(context.applicationContext)
        if (resolvedCache.isReducedMotion()) return true
        // ValueAnimator.areAnimatorsEnabled() reads an in-process static field (zero Binder IPC).
        return !runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)
    }

    fun refresh(context: Context): Boolean {
        val resolvedCache = getOrCreateCache(context.applicationContext)
        return resolvedCache.refresh() ||
            !runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)
    }

    private fun getOrCreateCache(appContext: Context): ReducedMotionCache {
        cache?.let { return it }
        return synchronized(initLock) {
            cache?.let { return@synchronized it }
            val created = ReducedMotionCache(
                readSystemReducedMotion = {
                    val scale = runCatching {
                        Settings.Global.getFloat(
                            appContext.contentResolver,
                            Settings.Global.ANIMATOR_DURATION_SCALE,
                            1f,
                        )
                    }.getOrDefault(1f)
                    scale == 0f
                },
                registerObserver = { onChanged ->
                    val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
                    val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                        override fun onChange(selfChange: Boolean) {
                            onChanged()
                        }
                    }
                    runCatching {
                        appContext.contentResolver.registerContentObserver(uri, false, observer)
                        true
                    }.getOrDefault(false)
                },
            )
            cache = created
            created
        }
    }
}
