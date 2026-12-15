package io.github.venompool888.fluidcapsule.publisher

import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.core.DownloadStatus

internal class CapsuleQueueReducer(
    private val maxSize: Int = 8,
    private val downloadStallTimeoutMillis: Long = DEFAULT_DOWNLOAD_STALL_TIMEOUT_MS,
) {
    private data class Entry(
        val event: CapsuleEvent,
        val sequence: Long,
        val lastProgressChangeMillis: Long,
    )

    private val entries = linkedMapOf<String, Entry>()
    private val recentlyExpiredEventIds = linkedSetOf<String>()
    private var sequence = 0L
    private var pinnedDownloadEventId: String? = null

    fun submit(event: CapsuleEvent, now: Long): CapsuleEvent? {
        purgeExpired(now)
        val previous = entries.values.firstOrNull {
            it.event.eventId == event.eventId || it.event.dedupeKey == event.dedupeKey
        }
        val lastProgressChangeMillis = if (previous != null &&
            isActiveDownload(previous.event) &&
            isActiveDownload(event) &&
            !hasProgressAdvanced(previous.event, event)
        ) {
            previous.lastProgressChangeMillis
        } else {
            now
        }
        entries.entries.removeAll {
            it.value.event.eventId == event.eventId || it.key == event.dedupeKey
        }
        entries[event.dedupeKey] = Entry(event, ++sequence, lastProgressChangeMillis)
        while (entries.size > maxSize) {
            val evictable = entries.entries
                .filter { it.value.event.eventId != pinnedDownloadEventId }
                .minByOrNull { it.value.sequence }
                ?: entries.entries.minByOrNull { it.value.sequence }
                ?: break
            entries.remove(evictable.key)
            if (evictable.value.event.eventId == pinnedDownloadEventId) {
                pinnedDownloadEventId = null
            }
        }
        return current(now)
    }

    fun removeEvent(eventId: String, now: Long): CapsuleEvent? {
        if (pinnedDownloadEventId == eventId) {
            pinnedDownloadEventId = null
        }
        entries.entries.removeAll { it.value.event.eventId == eventId }
        purgeExpired(now)
        return current(now)
    }

    fun containsEvent(eventId: String): Boolean =
        entries.values.any { it.event.eventId == eventId }

    fun current(now: Long): CapsuleEvent? {
        purgeExpired(now)
        val activePinId = resolveActivePinnedDownloadId(now)
        val winner = entries.values.maxWithOrNull(
            compareBy<Entry> { effectivePriority(it.event) }
                .thenBy { if (it.event.eventId == activePinId) 1 else 0 }
                .thenBy { it.sequence },
        )
        when {
            winner == null -> pinnedDownloadEventId = null
            isActiveDownload(winner.event) -> pinnedDownloadEventId = winner.event.eventId
        }
        return winner?.event
    }

    fun nextExpiry(now: Long): Long? {
        purgeExpired(now)
        return entries.values.minOfOrNull { it.event.expiresAtMillis }
    }

    fun drainExpiredEventIds(now: Long): List<String> {
        purgeExpired(now)
        if (recentlyExpiredEventIds.isEmpty()) return emptyList()
        val drained = recentlyExpiredEventIds.toList()
        recentlyExpiredEventIds.clear()
        return drained
    }

    fun activeEventIds(now: Long): List<String> {
        purgeExpired(now)
        return entries.values
            .sortedByDescending { it.sequence }
            .map { it.event.eventId }
    }

    private fun resolveActivePinnedDownloadId(now: Long): String? {
        val pinId = pinnedDownloadEventId ?: return null
        val pinned = entries.values.firstOrNull { it.event.eventId == pinId }
        if (pinned == null || !isActiveDownload(pinned.event)) {
            pinnedDownloadEventId = null
            return null
        }
        val pinnedStalled = now - pinned.lastProgressChangeMillis > downloadStallTimeoutMillis
        if (pinnedStalled) {
            val pinnedPriority = effectivePriority(pinned.event)
            val hasHealthyPeerDownload = entries.values.any { other ->
                other.event.eventId != pinId &&
                    isActiveDownload(other.event) &&
                    effectivePriority(other.event) == pinnedPriority &&
                    now - other.lastProgressChangeMillis <= downloadStallTimeoutMillis
            }
            if (hasHealthyPeerDownload) {
                pinnedDownloadEventId = null
                return null
            }
        }
        return pinId
    }

    private fun purgeExpired(now: Long) {
        val iterator = entries.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next().value
            if (entry.event.expiresAtMillis <= now) {
                iterator.remove()
                recentlyExpiredEventIds += entry.event.eventId
                if (entry.event.eventId == pinnedDownloadEventId) {
                    pinnedDownloadEventId = null
                }
            }
        }
    }

    private fun hasProgressAdvanced(previous: CapsuleEvent, next: CapsuleEvent): Boolean {
        val prevProgress = previous.downloadProgress ?: return true
        val nextProgress = next.downloadProgress ?: return true
        if (nextProgress.status != prevProgress.status || nextProgress.sessionId != prevProgress.sessionId) {
            return true
        }
        // Indeterminate updates with no numeric metric still indicate the source is active.
        if (nextProgress.fraction == null && nextProgress.downloadedBytes == null && next.progress == null) {
            return true
        }
        return nextProgress.fraction != prevProgress.fraction ||
            nextProgress.downloadedBytes != prevProgress.downloadedBytes ||
            next.progress != previous.progress
    }

    private fun isActiveDownload(event: CapsuleEvent): Boolean =
        event.downloadProgress?.status == DownloadStatus.ACTIVE

    private fun effectivePriority(event: CapsuleEvent): Int =
        priority(event.kind) + event.priorityAdjustment * 20

    private fun priority(kind: CapsuleKind): Int = when (kind) {
        CapsuleKind.OTP -> 100
        CapsuleKind.VERIFICATION -> 90
        CapsuleKind.CUSTOM -> 70
        CapsuleKind.NOTIFICATION -> 50
    }

    companion object {
        const val DEFAULT_DOWNLOAD_STALL_TIMEOUT_MS = 15_000L
    }
}
