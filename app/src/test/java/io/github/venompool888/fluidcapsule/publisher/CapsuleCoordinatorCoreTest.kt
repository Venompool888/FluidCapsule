package io.github.venompool888.fluidcapsule.publisher

import io.github.venompool888.fluidcapsule.core.CapsuleAction
import io.github.venompool888.fluidcapsule.core.CapsuleDownloadProgress
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.core.CapsulePrivacy
import io.github.venompool888.fluidcapsule.core.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CapsuleCoordinatorCoreTest {
    private class FakeEffects(
        private val displayDurationMs: Long = 300_000L,
    ) : CoordinatorEffects {
        val activeDownloads = mutableSetOf<String>()
        val activeOtps = mutableSetOf<String>()
        val rendered = mutableListOf<Pair<String, Boolean>>()
        val clearedMuted = mutableListOf<String>()
        val removedActions = mutableListOf<String>()
        val morphRequests = mutableListOf<Pair<String, (String) -> Unit>>()
        val deferredPublished = mutableListOf<Pair<String, Boolean>>()
        var cancelAllCount = 0
        var lastScheduledDelayMs: Long? = null

        override fun displayDurationMillis(): Long = displayDurationMs
        override fun isOtpOverlayActive(eventId: String): Boolean = eventId in activeOtps
        override fun isDownloadOverlayActive(eventId: String): Boolean = eventId in activeDownloads
        override fun dismissOtpOverlay(eventId: String?) {
            if (eventId == null) activeOtps.clear() else activeOtps.remove(eventId)
        }
        override fun dismissDownloadOverlay(eventId: String?) {
            if (eventId == null) activeDownloads.clear() else activeDownloads.remove(eventId)
        }
        override fun clearDownloadMuted(eventId: String) {
            clearedMuted += eventId
        }
        override fun removeStoredActions(eventId: String) {
            removedActions += eventId
        }
        override fun triggerDownloadCompletionMorph(eventId: String, onFinished: (String) -> Unit) {
            morphRequests += eventId to onFinished
        }
        override fun renderWinner(publishedEvent: CapsuleEvent, onlyAlertOnce: Boolean) {
            rendered += publishedEvent.eventId to onlyAlertOnce
            if (publishedEvent.downloadProgress != null) {
                activeDownloads.clear()
                activeDownloads += publishedEvent.eventId
            } else if (publishedEvent.kind == CapsuleKind.OTP) {
                activeOtps.clear()
                activeOtps += publishedEvent.eventId
                activeDownloads.clear()
            }
        }
        override fun publishDeferred(publishedEvent: CapsuleEvent, suppressHeadsUp: Boolean) {
            deferredPublished += publishedEvent.eventId to suppressHeadsUp
        }
        override fun cancelAll() {
            cancelAllCount++
            activeOtps.clear()
            activeDownloads.clear()
        }
        override fun cancelDeadline() {
            lastScheduledDelayMs = null
        }
        override fun scheduleDeadline(delayMillis: Long) {
            lastScheduledDelayMs = delayMillis
        }
    }

    @Test
    fun finishDownloadSourceEventPreventsGhostResurrectionWhenOtpPreemptsMorph() {
        val core = CapsuleCoordinatorCore()
        val effects = FakeEffects()

        val download = downloadEvent("dl-a", fraction = 0.95f, createdAt = 1_000L, expiresAt = 1_801_000L)
        core.submit(download, now = 1_000L, effects = effects)
        assertEquals("dl-a", core.visibleEventId)
        assertTrue(effects.isDownloadOverlayActive("dl-a"))

        // Download finishes -> morph begins, AND active entry is removed from queue immediately.
        core.finishDownloadSourceEvent(
            eventId = "dl-a",
            now = 2_000L,
            effects = effects,
            onFinishMorphComplete = { id -> core.onFinishMorphComplete(id, now = 3_800L, effects = effects) },
        )
        assertFalse(core.containsEvent("dl-a"))
        assertEquals(1, effects.morphRequests.size)
        assertTrue("dl-a" in effects.clearedMuted)

        // OTP arrives during the 1.8s morph window, cancelling the morph animation.
        val otp = otpEvent("otp-1", createdAt = 2_500L, expiresAt = 302_500L)
        core.submit(otp, now = 2_500L, effects = effects)
        assertEquals("otp-1", core.visibleEventId)

        // Even if the stale morph callback later fires, it must NOT disturb the active OTP.
        effects.morphRequests.single().second("dl-a")
        assertEquals("otp-1", core.visibleEventId)

        // User copies/consumes OTP -> ghost 95% download must NOT resurrect!
        core.consume("otp-1", now = 4_000L, effects = effects)
        assertNull(core.visibleEventId)
        assertEquals(1, effects.cancelAllCount)
        assertEquals(listOf("dl-a" to false, "otp-1" to false), effects.rendered)
    }

    @Test
    fun finishDownloadMorphFallbackAdvancesToQueuedDownloadIfCallbackDropped() {
        val core = CapsuleCoordinatorCore()
        val effects = FakeEffects()

        core.submit(downloadEvent("dl-a", fraction = 0.96f, createdAt = 1_000L, expiresAt = 100_000L), 1_000L, effects)
        core.submit(downloadEvent("dl-b", fraction = 0.20f, createdAt = 1_500L, expiresAt = 100_000L), 1_500L, effects)
        assertEquals("dl-a", core.visibleEventId)

        core.finishDownloadSourceEvent(
            eventId = "dl-a",
            now = 2_000L,
            effects = effects,
            onFinishMorphComplete = {}, // Dropped callback
        )
        assertEquals(CapsuleCoordinatorCore.FINISH_MORPH_FALLBACK_MS, effects.lastScheduledDelayMs)

        // Fallback deadline fires -> queued dl-b smoothly becomes visible.
        core.handleDeadline(now = 4_000L, effects = effects)
        assertEquals("dl-b", core.visibleEventId)
        assertEquals("dl-b", effects.rendered.last().first)
    }

    @Test
    fun deadlineExpiryClearsMutedOverlayEventIdsAndStoredActions() {
        val core = CapsuleCoordinatorCore()
        val effects = FakeEffects(displayDurationMs = 10_000L)

        // Download A expires at t=50_000; Download B expires earlier at t=20_000 in background.
        core.submit(downloadEvent("dl-a", fraction = 0.40f, createdAt = 1_000L, expiresAt = 50_000L), 1_000L, effects)
        core.submit(downloadEvent("dl-b", fraction = 0.10f, createdAt = 2_000L, expiresAt = 20_000L), 2_000L, effects)

        // At t=20_000, background dl-b expires inside queue -> muted & actions cleared for dl-b.
        core.handleDeadline(now = 20_000L, effects = effects)
        assertTrue("dl-b" in effects.clearedMuted)
        assertTrue("dl-b" in effects.removedActions)

        // At t=50_000, visible dl-a reaches deadline -> muted & actions cleared for dl-a.
        core.handleDeadline(now = 50_000L, effects = effects)
        assertTrue("dl-a" in effects.clearedMuted)
        assertTrue("dl-a" in effects.removedActions)
        assertNull(core.visibleEventId)
    }

    @Test
    fun skipsRedundantRenderWhenSubmittedBackgroundEventDoesNotChangeWinner() {
        val core = CapsuleCoordinatorCore()
        val effects = FakeEffects()

        core.submit(downloadEvent("dl-a", fraction = 0.30f, createdAt = 1_000L, expiresAt = 100_000L), 1_000L, effects)
        assertEquals(1, effects.rendered.size)

        // Concurrent download B ticks repeatedly while A stays pinned winner -> ZERO extra renders.
        core.submit(downloadEvent("dl-b", fraction = 0.10f, createdAt = 2_000L, expiresAt = 50_000L), 2_000L, effects)
        core.submit(downloadEvent("dl-b", fraction = 0.15f, createdAt = 3_000L, expiresAt = 50_000L), 3_000L, effects)
        assertEquals("dl-a", core.visibleEventId)
        assertEquals(1, effects.rendered.size)
        // Deadline timer still reflects the sooner expiry of dl-b (50_000 - 3_000 = 47_000).
        assertEquals(47_000L, effects.lastScheduledDelayMs)

        // Lower-priority notification under active OTP also skips redundant render.
        core.submit(otpEvent("otp-1", createdAt = 4_000L, expiresAt = 64_000L), 4_000L, effects)
        assertEquals(2, effects.rendered.size)
        core.submit(
            CapsuleEvent(
                sourcePackage = "com.chat",
                eventId = "msg-1",
                kind = CapsuleKind.NOTIFICATION,
                title = "Alice",
                shortText = "Alice",
                body = "Hi",
                action = CapsuleAction.None,
                privacy = CapsulePrivacy.SHOW_FULL,
                createdAtMillis = 5_000L,
                expiresAtMillis = 305_000L,
                dedupeKey = "msg-1",
            ),
            now = 5_000L,
            effects = effects,
        )
        assertEquals("otp-1", core.visibleEventId)
        assertEquals(2, effects.rendered.size)
    }

    @Test
    fun accessibilityOverlayLostFlushesDeferredNotificationOnceWithoutDoublePublish() {
        val core = CapsuleCoordinatorCore()
        val effects = FakeEffects()

        // OTP overlay defers the system notification.
        core.submit(otpEvent("otp-1", createdAt = 1_000L, expiresAt = 61_000L), 1_000L, effects)
        core.deferredSystemNotificationEventId = "otp-1"

        // Accessibility unbinds with null fallbackEventId (e.g., race before attach completed):
        // coordinator still flushes the deferred OTP notification with heads-up enabled.
        core.flushDeferredOnAccessibilityLost(eventId = null, now = 2_000L, effects = effects)
        assertNull(core.deferredSystemNotificationEventId)
        assertEquals(listOf("otp-1" to false), effects.deferredPublished)

        // Repeated callback (idempotency when onShowFailed already fired) must NOT double-publish.
        core.flushDeferredOnAccessibilityLost(eventId = "otp-1", now = 2_050L, effects = effects)
        assertEquals(listOf("otp-1" to false), effects.deferredPublished)

        // Download overlay defers system notification and flushes quietly (suppressHeadsUp = true).
        core.consume("otp-1", now = 3_000L, effects = effects)
        core.submit(downloadEvent("dl-1", fraction = 0.4f, createdAt = 3_500L, expiresAt = 63_500L), 3_500L, effects)
        core.deferredSystemNotificationEventId = "dl-1"
        core.flushDeferredOnAccessibilityLost(eventId = "dl-1", now = 4_000L, effects = effects)
        assertNull(core.deferredSystemNotificationEventId)
        assertEquals(listOf("otp-1" to false, "dl-1" to true), effects.deferredPublished)

        // If onShowFailed (publishDeferred) already flushed first, accessibility-lost is a no-op.
        core.deferredSystemNotificationEventId = "dl-1"
        core.publishDeferred("dl-1", now = 4_500L, suppressHeadsUp = true, effects = effects)
        core.flushDeferredOnAccessibilityLost(eventId = "dl-1", now = 4_501L, effects = effects)
        assertEquals(3, effects.deferredPublished.size)
    }

    private fun downloadEvent(
        id: String,
        fraction: Float,
        createdAt: Long,
        expiresAt: Long,
    ) = CapsuleEvent(
        sourcePackage = "com.android.chrome",
        eventId = id,
        kind = CapsuleKind.CUSTOM,
        title = id,
        shortText = "${(fraction * 100).toInt()}%",
        body = "Downloading",
        action = CapsuleAction.None,
        privacy = CapsulePrivacy.SHOW_FULL,
        createdAtMillis = createdAt,
        expiresAtMillis = expiresAt,
        dedupeKey = id,
        progress = (fraction * 1000).toInt(),
        progressMax = 1000,
        downloadProgress = CapsuleDownloadProgress(
            status = DownloadStatus.ACTIVE,
            fraction = fraction,
            percent = (fraction * 100).toInt(),
            downloadedBytes = null,
            totalBytes = null,
            etaSeconds = null,
            itemLabel = id,
            sessionId = 1L,
        ),
    )

    private fun otpEvent(id: String, createdAt: Long, expiresAt: Long) = CapsuleEvent(
        sourcePackage = "com.android.mms",
        eventId = id,
        kind = CapsuleKind.OTP,
        title = "Code",
        shortText = "482913",
        body = "Tap to copy",
        action = CapsuleAction.CopySensitiveText("482913"),
        privacy = CapsulePrivacy.SHOW_FULL,
        createdAtMillis = createdAt,
        expiresAtMillis = expiresAt,
        dedupeKey = id,
    )
}
