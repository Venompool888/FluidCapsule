package io.github.venompool888.fluidcapsule.sync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.IBinder
import android.util.Log
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.publisher.NotificationFactory
import io.github.venompool888.fluidcapsule.settings.activeLocale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.ThreadLocalRandom
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToLong

internal const val SYNC_LOG_TAG = "FcSync"

/**
 * Pure-JVM testable realtime sync state machine:
 * - Performs an initial pull on connect/reconnect.
 * - Only calls pull() again when waitForMessages() returns available == true (never on empty timeout).
 * - Pauses completely while offline and wakes immediately when network returns.
 * - Uses jittered exponential backoff on errors or unacknowledged hold conditions.
 * - Stops permanently on revoked/unauthorized tokens (HTTP 401/403).
 */
internal class SyncRealtimeRunner(
    private val isCurrentConnection: () -> Boolean,
    private val isNetworkAvailable: () -> Boolean,
    private val awaitNetwork: () -> Boolean,
    private val pull: () -> PullOutcome,
    private val waitForMessages: () -> Boolean,
    private val pauseBeforeRetry: (Long) -> Boolean,
    private val onRealtimeStateChanged: (Boolean, String) -> Unit,
    private val onTokenRevoked: () -> Unit,
    private val randomUnit: () -> Double = { ThreadLocalRandom.current().nextDouble() },
) {
    fun run() {
        var retryMs = INITIAL_RETRY_MS
        var needsPull = true

        while (!Thread.currentThread().isInterrupted && isCurrentConnection()) {
            if (!isNetworkAvailable()) {
                onRealtimeStateChanged(false, "network unavailable")
                needsPull = true
                retryMs = INITIAL_RETRY_MS
                if (!awaitNetwork()) break
                continue
            }

            try {
                if (needsPull) {
                    val outcome = pull()
                    if (!isCurrentConnection()) break
                    onRealtimeStateChanged(true, "realtime pull succeeded")
                    needsPull = false
                    if (outcome.unacknowledged > 0) {
                        // Avoid tight-spinning against /wait while an unacked held message exists.
                        needsPull = true
                        val delayMs = computeBackoffDelayMs(retryMs, randomUnit())
                        if (!pauseBeforeRetry(delayMs)) break
                        retryMs = nextRetryBaseMs(retryMs)
                        continue
                    }
                }

                if (!isCurrentConnection()) break
                val available = waitForMessages()
                if (!isCurrentConnection()) break
                retryMs = INITIAL_RETRY_MS
                onRealtimeStateChanged(true, if (available) "wait signaled messages" else "wait idle ok")
                if (available) {
                    needsPull = true
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                break
            } catch (error: Exception) {
                if (!isCurrentConnection()) break
                needsPull = true
                if (isRevokedToken(error)) {
                    onTokenRevoked()
                    break
                }
                if (!isNetworkAvailable()) {
                    onRealtimeStateChanged(false, "network lost")
                    retryMs = INITIAL_RETRY_MS
                    continue
                }
                val delayMs = computeBackoffDelayMs(retryMs, randomUnit())
                if (!pauseBeforeRetry(delayMs)) break
                retryMs = nextRetryBaseMs(retryMs)
            }
        }
    }

    companion object {
        const val INITIAL_RETRY_MS = 1_000L
        const val MAX_RETRY_MS = 60_000L
        private const val MIN_JITTERED_DELAY_MS = 500L

        internal fun nextRetryBaseMs(currentMs: Long): Long =
            (currentMs * 2L).coerceAtMost(MAX_RETRY_MS)

        internal fun computeBackoffDelayMs(baseMs: Long, randomUnit: Double): Long {
            val clampedUnit = randomUnit.coerceIn(0.0, 1.0)
            // Symmetric +/-20% jitter avoids thundering-herd reconnect spikes.
            val factor = 0.8 + 0.4 * clampedUnit
            return (baseMs.coerceAtLeast(INITIAL_RETRY_MS) * factor)
                .roundToLong()
                .coerceIn(MIN_JITTERED_DELAY_MS, MAX_RETRY_MS)
        }
    }
}

/**
 * Pure-JVM testable generation/startId guard that eliminates the disconnect->reconnect
 * stopSelf() race where an exiting worker loop tears down a freshly started connection.
 */
internal class RealtimeLifecycleGuard {
    private val generation = AtomicLong(0L)
    private val latestStartId = AtomicInteger(0)
    private val activeDeviceId = AtomicReference<String?>(null)
    private val loopActive = AtomicBoolean(false)

    val currentGeneration: Long get() = generation.get()
    val isActive: Boolean get() = loopActive.get()

    /**
     * Records a new start command. Returns a generation token to start a new loop, or null
     * if an active loop is already serving the exact same [deviceId].
     */
    @Synchronized
    fun onStart(startId: Int, deviceId: String): Long? {
        latestStartId.set(startId)
        if (loopActive.get() && activeDeviceId.get() == deviceId) {
            return null
        }
        val nextGen = generation.incrementAndGet()
        activeDeviceId.set(deviceId)
        loopActive.set(true)
        return nextGen
    }

    /** Invalidates any in-flight loop (e.g., disconnect or stop command). Returns startId to pass to stopSelf(id). */
    @Synchronized
    fun invalidateForStop(startId: Int? = null): Int {
        if (startId != null) latestStartId.set(startId)
        generation.incrementAndGet()
        activeDeviceId.set(null)
        loopActive.set(false)
        return latestStartId.get()
    }

    fun isCurrentGeneration(gen: Long): Boolean = generation.get() == gen && loopActive.get()

    /**
     * Marks loop exit for [gen]. Returns the exact startId to pass to `stopSelf(startId)` ONLY if
     * no newer start command superseded [gen]; returns null if a reconnect already took over.
     */
    @Synchronized
    fun onLoopFinished(gen: Long): Int? {
        if (generation.get() != gen) return null
        loopActive.set(false)
        activeDeviceId.set(null)
        return latestStartId.get()
    }
}

class SyncRealtimeService : Service() {
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "FcSync-realtime") }
    private val waitWatchdog = ScheduledThreadPoolExecutor(1) { Thread(it, "FcSync-watchdog") }.apply {
        removeOnCancelPolicy = true
    }
    private val lifecycleGuard = RealtimeLifecycleGuard()
    private val activeWaitConnection = AtomicReference<HttpURLConnection?>(null)
    private val realtimeStateLock = Any()
    private val networkLock = Object()
    private val networkAvailable = AtomicBoolean(true)
    @Volatile private var realtimeConnected = false
    private var startRefused = false
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallbackRegistered = false
    private var lastChannelLocaleTag: String? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            setNetworkAvailable(true)
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                setNetworkAvailable(true)
            } else {
                reevaluateNetworkState()
            }
        }

        override fun onLost(network: Network) {
            reevaluateNetworkState()
        }

        override fun onUnavailable() {
            setNetworkAvailable(false)
        }
    }

    override fun onCreate() {
        super.onCreate()
        activeService = this
        ensureNotificationChannel()
        registerNetworkCallback()
        try {
            startForeground(NOTIFICATION_ID, notification(getString(R.string.sync_service_connecting)))
        } catch (error: IllegalStateException) {
            // Android 12+ refuses foreground starts from the background (e.g. a sticky restart).
            // Stop instead of crashing the process; opening the app or a reboot starts it again.
            Log.w(SYNC_LOG_TAG, "foreground start refused type=${error.javaClass.simpleName}")
            startRefused = true
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel()
        val config = SyncConfig(this)
        if (startRefused || !config.isConnected) {
            val stopId = lifecycleGuard.invalidateForStop(startId)
            disconnectActiveWaitAsync()
            wakeNetworkWaiters()
            stopSelf(stopId)
            return START_NOT_STICKY
        }

        val deviceId = config.deviceId
        val generation = lifecycleGuard.onStart(startId, deviceId)
        if (generation != null) {
            // If a previous device connection was still waiting on a socket, sever it immediately.
            disconnectActiveWaitAsync()
            wakeNetworkWaiters()
            worker.execute { runLoop(generation, deviceId) }
        } else {
            // Already running for this device; refresh channel/notification and wake if waiting.
            wakeNetworkWaiters()
        }
        return START_STICKY
    }

    private fun runLoop(generation: Long, deviceId: String) {
        val config = SyncConfig(this)
        try {
            val runner = SyncRealtimeRunner(
                isCurrentConnection = { isCurrentConnection(config, deviceId, generation) },
                isNetworkAvailable = { networkAvailable.get() },
                awaitNetwork = { awaitNetworkRestore(config, deviceId, generation) },
                pull = {
                    val future = SyncEngine.executor.submit<PullOutcome> {
                        if (!isCurrentConnection(config, deviceId, generation)) {
                            return@submit PullOutcome(0, 0)
                        }
                        SyncEngine.pullWithOutcome(this)
                    }
                    future.get()
                },
                waitForMessages = { waitForMessages(config, deviceId, generation) },
                pauseBeforeRetry = { delayMs -> pauseInterruptibly(delayMs, config, deviceId, generation) },
                onRealtimeStateChanged = { connected, reason ->
                    if (isCurrentConnection(config, deviceId, generation)) {
                        updateRealtimeState(connected, reason)
                    }
                },
                onTokenRevoked = {
                    Log.w(SYNC_LOG_TAG, "device token rejected, stopping")
                    config.recordRealtimeError(deviceId, getString(R.string.sync_service_revoked))
                },
            )
            runner.run()
        } finally {
            val stopStartId = lifecycleGuard.onLoopFinished(generation)
            if (stopStartId != null) {
                updateRealtimeState(false, "loop stopped")
                stopSelf(stopStartId)
            }
        }
    }

    private fun waitForMessages(config: SyncConfig, deviceId: String, generation: Long): Boolean {
        val waitLock = Any()
        var finished = false
        var deadline: ScheduledFuture<*>? = null
        var openedConnection: HttpURLConnection? = null
        val timeout = SocketTimeoutException(getString(R.string.sync_service_wait_timeout))

        fun finishWait(report: () -> Unit): Boolean = synchronized(waitLock) {
            if (finished) return@synchronized false
            finished = true
            report()
            true
        }

        Log.d(SYNC_LOG_TAG, "wait start")
        try {
            val available = SyncApi.forConfig(this, config).waitForMessages { connection ->
                openedConnection = connection
                activeWaitConnection.set(connection)
                if (!isCurrentConnection(config, deviceId, generation)) {
                    runCatching { connection.disconnect() }
                    return@waitForMessages
                }
                // An HTTP read timeout applies to individual reads, not the entire long poll.
                deadline = waitWatchdog.schedule({
                    if (finishWait { reportWaitFailure(config, deviceId, generation, timeout) }) {
                        runCatching { connection.disconnect() }
                    }
                }, WAIT_WATCHDOG_SECONDS, TimeUnit.SECONDS)
            }
            if (!finishWait { Log.d(SYNC_LOG_TAG, "wait end available=$available") }) throw timeout
            return available
        } catch (error: Exception) {
            finishWait { reportWaitFailure(config, deviceId, generation, error) }
            throw error
        } finally {
            deadline?.cancel(false)
            openedConnection?.let { activeWaitConnection.compareAndSet(it, null) }
        }
    }

    private fun reportWaitFailure(config: SyncConfig, deviceId: String, generation: Long, error: Exception) {
        Log.w(SYNC_LOG_TAG, "wait failure type=${error.javaClass.simpleName}")
        if (!isCurrentConnection(config, deviceId, generation)) return
        if (!networkAvailable.get()) {
            updateRealtimeState(false, "wait interrupted by offline")
            return
        }
        config.recordRealtimeError(deviceId, error.message ?: error.javaClass.simpleName)
        updateRealtimeState(false, "wait failed")
    }

    private fun updateRealtimeState(connected: Boolean, reason: String) {
        synchronized(realtimeStateLock) {
            val active = activeService === this && lifecycleGuard.isActive
            if (connected && !active) return
            val changed = realtimeConnected != connected
            if (changed) {
                realtimeConnected = connected
                if (activeService === this) {
                    _connectedFlow.value = connected
                }
                Log.d(SYNC_LOG_TAG, "realtimeConnected=$connected ($reason)")
            }
            if (active && (changed || !connected)) {
                ensureNotificationChannel()
                updateNotification(
                    getString(
                        if (connected) R.string.sync_service_connected else R.string.sync_service_reconnecting,
                    ),
                )
            }
        }
    }

    private fun isCurrentConnection(config: SyncConfig, deviceId: String, generation: Long): Boolean =
        activeService === this &&
            lifecycleGuard.isCurrentGeneration(generation) &&
            config.isConnected &&
            config.deviceId == deviceId

    private fun awaitNetworkRestore(config: SyncConfig, deviceId: String, generation: Long): Boolean {
        synchronized(networkLock) {
            while (!networkAvailable.get() && isCurrentConnection(config, deviceId, generation)) {
                try {
                    networkLock.wait()
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return false
                }
            }
            return isCurrentConnection(config, deviceId, generation)
        }
    }

    private fun pauseInterruptibly(
        delayMs: Long,
        config: SyncConfig,
        deviceId: String,
        generation: Long,
    ): Boolean {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(delayMs.coerceAtLeast(1L))
        synchronized(networkLock) {
            while (isCurrentConnection(config, deviceId, generation)) {
                val remainingMs = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())
                if (remainingMs <= 0L) return true
                try {
                    networkLock.wait(remainingMs)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return false
                }
                // Wake immediately if network just returned after an offline dip or generation changed.
                if (!isCurrentConnection(config, deviceId, generation)) return false
            }
            return false
        }
    }

    private fun registerNetworkCallback() {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        connectivityManager = cm
        networkAvailable.set(hasInternetNetwork(cm))
        runCatching {
            cm.registerDefaultNetworkCallback(networkCallback)
            networkCallbackRegistered = true
        }.onFailure { error ->
            Log.w(SYNC_LOG_TAG, "registerDefaultNetworkCallback failed type=${error.javaClass.simpleName}")
        }
    }

    private fun unregisterNetworkCallback() {
        if (!networkCallbackRegistered) return
        networkCallbackRegistered = false
        runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
    }

    private fun reevaluateNetworkState() {
        val cm = connectivityManager ?: return
        setNetworkAvailable(hasInternetNetwork(cm))
    }

    private fun setNetworkAvailable(available: Boolean) {
        val previous = networkAvailable.getAndSet(available)
        if (previous != available) {
            Log.d(SYNC_LOG_TAG, "networkAvailable=$available")
        }
        if (available) {
            wakeNetworkWaiters()
        } else if (previous) {
            disconnectActiveWaitAsync()
        }
    }

    private fun wakeNetworkWaiters() {
        synchronized(networkLock) {
            networkLock.notifyAll()
        }
    }

    private fun disconnectActiveWaitAsync() {
        val connection = activeWaitConnection.getAndSet(null) ?: return
        Thread(
            { runCatching { connection.disconnect() } },
            "FcSync-close",
        ).apply {
            isDaemon = true
            start()
        }
    }

    private fun hasInternetNetwork(cm: ConnectivityManager): Boolean {
        val active = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(active) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun ensureNotificationChannel() {
        val localeTag = activeLocale().toLanguageTag()
        if (lastChannelLocaleTag == localeTag) return
        lastChannelLocaleTag = localeTag
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                getString(R.string.channel_sync_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply { setShowBadge(false) },
        )
    }

    private fun notification(status: String): Notification = NotificationFactory.applyServiceBranding(
        Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_capsule)
            .setContentTitle(status)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, SyncSettingsActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true),
    ).build()

    private fun updateNotification(status: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(status))
    }

    override fun onDestroy() {
        lifecycleGuard.invalidateForStop()
        unregisterNetworkCallback()
        disconnectActiveWaitAsync()
        wakeNetworkWaiters()
        updateRealtimeState(false, "service destroyed")
        if (activeService === this) {
            activeService = null
            _connectedFlow.value = false
        }
        worker.shutdownNow()
        waitWatchdog.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL = "sms_sync_connection"
        private const val NOTIFICATION_ID = 0xFC551
        private const val WAIT_WATCHDOG_SECONDS = SyncApi.WAIT_TIMEOUT_SECONDS + 10L
        @Volatile private var activeService: SyncRealtimeService? = null
        private val _connectedFlow = MutableStateFlow(false)
        val connectedFlow: StateFlow<Boolean> = _connectedFlow.asStateFlow()
        val connected: Boolean get() = activeService?.realtimeConnected == true

        internal fun onPullFailure() {
            activeService?.updateRealtimeState(false, "pull failed")
        }

        private fun shouldRun(context: Context): Boolean = SyncConfig(context).isConnected

        fun update(context: Context) {
            val intent = Intent(context, SyncRealtimeService::class.java)
            if (!shouldRun(context)) {
                context.stopService(intent)
                return
            }
            try {
                context.startForegroundService(intent)
            } catch (error: IllegalStateException) {
                // Refused from the background on Android 12+. The connection or route change that
                // got us here still succeeded; realtime resumes when the app is next opened.
                Log.w(SYNC_LOG_TAG, "realtime start refused type=${error.javaClass.simpleName}")
            }
        }
    }
}
