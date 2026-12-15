package io.github.venompool888.fluidcapsule.publisher

import io.github.venompool888.fluidcapsule.core.CapsuleAction
import io.github.venompool888.fluidcapsule.core.CapsuleDownloadProgress
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.core.CapsulePrivacy
import io.github.venompool888.fluidcapsule.core.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CapsuleQueueReducerTest {
    @Test
    fun latestMessagePreemptsAndPreviousMessageReturnsAfterConsume() {
        val queue = CapsuleQueueReducer()
        queue.submit(event("telegram", CapsuleKind.NOTIFICATION, 0), 0)

        assertEquals("wechat", queue.submit(event("wechat", CapsuleKind.NOTIFICATION, 1), 1)?.eventId)
        assertEquals("telegram", queue.removeEvent("wechat", 2)?.eventId)
    }

    @Test
    fun otpPreemptsMessageAndMessageReturnsAfterCopy() {
        val queue = CapsuleQueueReducer()
        queue.submit(event("wechat", CapsuleKind.NOTIFICATION, 0), 0)

        assertEquals("otp", queue.submit(event("otp", CapsuleKind.OTP, 1), 1)?.eventId)
        assertEquals("wechat", queue.removeEvent("otp", 2)?.eventId)
    }

    @Test
    fun verificationRequestPreemptsMessageButNotOtp() {
        val queue = CapsuleQueueReducer()
        queue.submit(event("message", CapsuleKind.NOTIFICATION, 0), 0)
        assertEquals("verify", queue.submit(event("verify", CapsuleKind.VERIFICATION, 1), 1)?.eventId)
        assertEquals("otp", queue.submit(event("otp", CapsuleKind.OTP, 2), 2)?.eventId)
        assertEquals("verify", queue.removeEvent("otp", 3)?.eventId)
    }

    @Test
    fun removedPendingSourceIsNotRestored() {
        val queue = CapsuleQueueReducer()
        queue.submit(event("telegram", CapsuleKind.NOTIFICATION, 0), 0)
        queue.submit(event("wechat", CapsuleKind.NOTIFICATION, 1), 1)

        queue.removeEvent("telegram", 2)
        assertEquals(null, queue.removeEvent("wechat", 3))
    }

    @Test
    fun updatingSameSourceDoesNotCreateDuplicate() {
        val queue = CapsuleQueueReducer()
        queue.submit(event("telegram", CapsuleKind.NOTIFICATION, 0, dedupe = "source-key"), 0)
        queue.submit(event("telegram", CapsuleKind.NOTIFICATION, 1, dedupe = "source-key"), 1)

        assertEquals(listOf("telegram"), queue.activeEventIds(2))
    }

    @Test
    fun expiredCurrentRestoresStillValidPreviousEvent() {
        val queue = CapsuleQueueReducer()
        queue.submit(event("telegram", CapsuleKind.NOTIFICATION, 0, expiresAt = 300_000), 0)
        queue.submit(event("wechat", CapsuleKind.NOTIFICATION, 1, expiresAt = 10), 1)

        assertEquals("telegram", queue.current(10)?.eventId)
    }

    @Test
    fun queueKeepsOnlyEightNewestEvents() {
        val queue = CapsuleQueueReducer()
        repeat(9) { index ->
            queue.submit(event("event-$index", CapsuleKind.NOTIFICATION, index.toLong()), index.toLong())
        }

        val ids = queue.activeEventIds(10)
        assertEquals(8, ids.size)
        assertFalse(ids.contains("event-0"))
        assertTrue(ids.contains("event-8"))
    }

    @Test
    fun pinsVisibleActiveDownloadAgainstConcurrentDownloadThrashingUntilCompleteDismissOrStall() {
        val queue = CapsuleQueueReducer(downloadStallTimeoutMillis = 15_000L)

        // Download A starts and becomes pinned winner.
        assertEquals("dl-a", queue.submit(downloadEvent("dl-a", 0.10f, 1_000L), 1_000L)?.eventId)
        // Download B starts -> A stays pinned (no A <-> B thrashing!).
        assertEquals("dl-a", queue.submit(downloadEvent("dl-b", 0.15f, 1_200L), 1_200L)?.eventId)
        assertEquals("dl-a", queue.submit(downloadEvent("dl-a", 0.20f, 1_500L), 1_500L)?.eventId)
        assertEquals("dl-a", queue.submit(downloadEvent("dl-b", 0.25f, 1_800L), 1_800L)?.eventId)

        // Higher-priority OTP still preempts pinned download A, and A resumes after OTP is consumed.
        assertEquals("otp-1", queue.submit(event("otp-1", CapsuleKind.OTP, 2_000L), 2_000L)?.eventId)
        assertEquals("dl-a", queue.removeEvent("otp-1", 2_500L)?.eventId)

        // If A stalls past timeout while B actively advances, B takes over and stays pinned.
        assertEquals("dl-b", queue.submit(downloadEvent("dl-b", 0.40f, 20_000L), 20_000L)?.eventId)
        assertEquals("dl-b", queue.submit(downloadEvent("dl-a", 0.25f, 20_500L), 20_500L)?.eventId)

        // When B is dismissed, A becomes winner again.
        assertEquals("dl-a", queue.removeEvent("dl-b", 21_000L)?.eventId)

        // When A completes and is removed, queue becomes empty.
        assertEquals(
            "dl-a",
            queue.submit(downloadEvent("dl-a", 1.0f, 22_000L, status = DownloadStatus.COMPLETED), 22_000L)?.eventId,
        )
        assertEquals(null, queue.removeEvent("dl-a", 23_000L))
    }

    @Test
    fun drainExpiredEventIdsReportsAllPurgedEntries() {
        val queue = CapsuleQueueReducer()
        queue.submit(downloadEvent("dl-short", 0.2f, createdAt = 1_000L, expiresAt = 5_000L), 1_000L)
        queue.submit(downloadEvent("dl-long", 0.3f, createdAt = 1_500L, expiresAt = 50_000L), 1_500L)

        // Submitting at t=6_000 purges dl-short internally; drainExpiredEventIds still surfaces it.
        queue.submit(downloadEvent("dl-long", 0.4f, createdAt = 6_000L, expiresAt = 50_000L), 6_000L)
        assertEquals(listOf("dl-short"), queue.drainExpiredEventIds(6_000L))
        assertEquals(emptyList<String>(), queue.drainExpiredEventIds(6_000L))
    }

    private fun downloadEvent(
        id: String,
        fraction: Float,
        createdAt: Long,
        expiresAt: Long = 300_000L,
        status: DownloadStatus = DownloadStatus.ACTIVE,
    ) = CapsuleEvent(
        sourcePackage = "com.android.chrome",
        eventId = id,
        kind = CapsuleKind.CUSTOM,
        title = id,
        shortText = "${(fraction * 100).toInt()}%",
        body = id,
        action = CapsuleAction.None,
        privacy = CapsulePrivacy.SHOW_FULL,
        createdAtMillis = createdAt,
        expiresAtMillis = expiresAt,
        dedupeKey = id,
        progress = (fraction * 1000).toInt(),
        progressMax = 1000,
        downloadProgress = CapsuleDownloadProgress(
            status = status,
            fraction = fraction,
            percent = (fraction * 100).toInt(),
            downloadedBytes = null,
            totalBytes = null,
            etaSeconds = null,
            itemLabel = id,
            sessionId = 1L,
        ),
    )

    private fun event(
        id: String,
        kind: CapsuleKind,
        createdAt: Long,
        expiresAt: Long = 300_000,
        dedupe: String = id,
    ) = CapsuleEvent(
        sourcePackage = "test.package",
        eventId = id,
        kind = kind,
        title = id,
        shortText = id,
        body = id,
        action = CapsuleAction.None,
        privacy = CapsulePrivacy.SHOW_FULL,
        createdAtMillis = createdAt,
        expiresAtMillis = expiresAt,
        dedupeKey = dedupe,
    )
}
