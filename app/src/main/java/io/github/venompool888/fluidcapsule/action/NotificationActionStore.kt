package io.github.venompool888.fluidcapsule.action

import android.app.Notification
import java.util.concurrent.atomic.AtomicLong

/**
 * Bounded, TTL-scoped in-memory store for foreign [Notification.Action] instances so arbitrary
 * third-party extras/icons are never parceled across Intent boundaries.
 */
internal class BoundedActionStore<T>(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val ttlMillis: Long = DEFAULT_TTL_MILLIS,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private data class Entry<T>(
        val eventId: String,
        val value: T,
        val expiresAtMillis: Long,
    )

    private val entries = LinkedHashMap<String, Entry<T>>()
    private val nextTokenId = AtomicLong(0L)

    @Synchronized
    fun put(eventId: String, value: T): String {
        val now = clock()
        pruneExpiredLocked(now)
        val token = "act_${nextTokenId.incrementAndGet()}"
        entries[token] = Entry(
            eventId = eventId,
            value = value,
            expiresAtMillis = now + ttlMillis,
        )
        while (entries.size > maxEntries) {
            val oldestKey = entries.entries.firstOrNull()?.key ?: break
            entries.remove(oldestKey)
        }
        return token
    }

    @Synchronized
    fun get(token: String?): T? {
        if (token.isNullOrBlank()) return null
        val now = clock()
        pruneExpiredLocked(now)
        val entry = entries[token] ?: return null
        return if (entry.expiresAtMillis > now) entry.value else {
            entries.remove(token)
            null
        }
    }

    @Synchronized
    fun take(token: String?): T? {
        if (token.isNullOrBlank()) return null
        val now = clock()
        pruneExpiredLocked(now)
        val entry = entries.remove(token) ?: return null
        return if (entry.expiresAtMillis > now) entry.value else null
    }

    @Synchronized
    fun removeForEvent(eventId: String?) {
        if (eventId.isNullOrBlank()) return
        val iterator = entries.entries.iterator()
        while (iterator.hasNext()) {
            if (iterator.next().value.eventId == eventId) {
                iterator.remove()
            }
        }
    }

    @Synchronized
    fun size(): Int {
        pruneExpiredLocked(clock())
        return entries.size
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }

    private fun pruneExpiredLocked(now: Long) {
        val iterator = entries.entries.iterator()
        while (iterator.hasNext()) {
            if (iterator.next().value.expiresAtMillis <= now) {
                iterator.remove()
            }
        }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 64
        const val DEFAULT_TTL_MILLIS = 30 * 60_000L
    }
}

internal object NotificationActionStore {
    const val EXTRA_ACTION_TOKEN = "action_token"

    private val store = BoundedActionStore<Notification.Action>()

    fun put(eventId: String, action: Notification.Action): String = store.put(eventId, action)

    fun get(token: String?): Notification.Action? = store.get(token)

    fun take(token: String?): Notification.Action? = store.take(token)

    fun removeForEvent(eventId: String?) = store.removeForEvent(eventId)

    fun clear() = store.clear()
}
