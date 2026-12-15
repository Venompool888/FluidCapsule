package io.github.venompool888.fluidcapsule.notification

import android.app.Notification
import android.service.notification.NotificationListenerService
import io.github.venompool888.fluidcapsule.parser.OtpParseResult
import io.github.venompool888.fluidcapsule.settings.AppRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CapsuleNotificationListenerServiceTest {
    @Test
    fun ignoresSyntheticKeysAndNeverQueuesOrRebinds() {
        val queue = PendingDismissalQueue(clock = { 1_000L })
        var rebindCalls = 0
        var dismissNowCalls = 0

        listOf(
            null,
            "",
            "   ",
            "demo-otp-1",
            "sync:evt-123",
            "sync:0|com.example|1|null|10001",
        ).forEach { syntheticKey ->
            assertFalse(
                "Synthetic key '$syntheticKey' must be rejected",
                CapsuleNotificationListenerService.dispatchSourceNotificationDismissal(
                    notificationKey = syntheticKey,
                    connectedDismissNow = null,
                    pendingQueue = queue,
                    requestRebind = { rebindCalls++ },
                ),
            )
            assertFalse(
                "Synthetic key '$syntheticKey' must be rejected even when connected",
                CapsuleNotificationListenerService.dispatchSourceNotificationDismissal(
                    notificationKey = syntheticKey,
                    connectedDismissNow = {
                        dismissNowCalls++
                        true
                    },
                    pendingQueue = queue,
                    requestRebind = { rebindCalls++ },
                ),
            )
        }
        assertEquals(0, queue.size())
        assertEquals(0, rebindCalls)
        assertEquals(0, dismissNowCalls)
    }

    @Test
    fun connectedAbsentKeyIsNotQueuedAndDoesNotKillFutureNotificationReusingKey() {
        val key = "0|com.tencent.mm|42|null|10234"
        val queue = PendingDismissalQueue(clock = { 10_000L })
        var rebindCalls = 0

        // Source notification already vanished while listener is connected.
        val dismissed = CapsuleNotificationListenerService.dispatchSourceNotificationDismissal(
            notificationKey = key,
            connectedDismissNow = { false },
            pendingQueue = queue,
            requestRebind = { rebindCalls++ },
        )

        assertFalse(dismissed)
        assertEquals(0, queue.size())
        assertEquals(0, rebindCalls)
        // A future message reusing the same notification key must NOT be silently dropped.
        assertFalse(queue.consumeIfPending(key))
    }

    @Test
    fun connectedPresentKeyDismissesImmediatelyWithoutQueueingOrRebinding() {
        val key = "0|org.telegram.messenger|7|null|10235"
        val queue = PendingDismissalQueue(clock = { 10_000L })
        var rebindCalls = 0
        val cancelled = mutableListOf<String>()

        val dismissed = CapsuleNotificationListenerService.dispatchSourceNotificationDismissal(
            notificationKey = key,
            connectedDismissNow = {
                cancelled += it
                true
            },
            pendingQueue = queue,
            requestRebind = { rebindCalls++ },
        )

        assertTrue(dismissed)
        assertEquals(listOf(key), cancelled)
        assertEquals(0, queue.size())
        assertEquals(0, rebindCalls)
    }

    @Test
    fun disconnectedListenerQueuesWithTtlAndCapacityCapAndExpiresCleanly() {
        var now = 1_000L
        val queue = PendingDismissalQueue(ttlMillis = 30_000L, maxSize = 3, clock = { now })
        var rebindCalls = 0
        val key = "0|com.google.android.apps.messaging|1|null|10100"

        assertTrue(
            CapsuleNotificationListenerService.dispatchSourceNotificationDismissal(
                notificationKey = key,
                connectedDismissNow = null,
                pendingQueue = queue,
                requestRebind = { rebindCalls++ },
            ),
        )
        assertEquals(1, rebindCalls)
        assertEquals(1, queue.size())

        // Still valid before TTL expires.
        now = 30_999L
        assertTrue(queue.consumeIfPending(key))
        assertFalse(queue.consumeIfPending(key))

        // Expired after 30s TTL: must NOT kill a later notification reusing the key.
        now = 40_000L
        assertTrue(queue.enqueue(key))
        now = 70_000L
        assertFalse(queue.consumeIfPending(key))

        // Capacity cap evicts oldest entries.
        now = 100_000L
        queue.enqueue("0|pkg|1|null|1")
        queue.enqueue("0|pkg|2|null|1")
        queue.enqueue("0|pkg|3|null|1")
        queue.enqueue("0|pkg|4|null|1")
        assertEquals(3, queue.size())
        assertFalse(queue.consumeIfPending("0|pkg|1|null|1"))
        assertTrue(queue.consumeIfPending("0|pkg|2|null|1"))

        // drainForActiveKeys cancels only active unexpired keys and clears absent ones.
        queue.clear()
        queue.enqueue("0|pkg|active|null|1")
        queue.enqueue("0|pkg|gone|null|1")
        val toCancel = queue.drainForActiveKeys(setOf("0|pkg|active|null|1"))
        assertEquals(listOf("0|pkg|active|null|1"), toCancel)
        assertEquals(0, queue.size())
        assertFalse(queue.consumeIfPending("0|pkg|gone|null|1"))
    }

    @Test
    fun removedDownloadMorphsToCompleteOnlyOnAppCancelAtOrAboveNinetyPercent() {
        assertTrue(
            CapsuleNotificationListenerService.shouldMorphRemovedDownloadToComplete(
                lastFraction = 0.90f,
                removalReason = NotificationListenerService.REASON_APP_CANCEL,
            ),
        )
        assertTrue(
            CapsuleNotificationListenerService.shouldMorphRemovedDownloadToComplete(
                lastFraction = 0.98f,
                removalReason = NotificationListenerService.REASON_APP_CANCEL_ALL,
            ),
        )
        // Manual swipe/dismiss or Clear All must NOT morph a cancelled download to green Done ✓.
        assertFalse(
            CapsuleNotificationListenerService.shouldMorphRemovedDownloadToComplete(
                lastFraction = 0.95f,
                removalReason = NotificationListenerService.REASON_CANCEL,
            ),
        )
        assertFalse(
            CapsuleNotificationListenerService.shouldMorphRemovedDownloadToComplete(
                lastFraction = 0.99f,
                removalReason = NotificationListenerService.REASON_CANCEL_ALL,
            ),
        )
        assertFalse(
            CapsuleNotificationListenerService.shouldMorphRemovedDownloadToComplete(
                lastFraction = 0.95f,
                removalReason = NotificationListenerService.REASON_LISTENER_CANCEL,
            ),
        )
        assertFalse(
            CapsuleNotificationListenerService.shouldMorphRemovedDownloadToComplete(
                lastFraction = 0.95f,
                removalReason = null,
            ),
        )
        assertFalse(
            CapsuleNotificationListenerService.shouldMorphRemovedDownloadToComplete(
                lastFraction = 0.89f,
                removalReason = NotificationListenerService.REASON_APP_CANCEL,
            ),
        )
    }

    @Test
    fun parsesEmailSubjectAndSplitTitleBodyOtpsAndVerificationWithoutShortcodeAmbiguity() {
        // Email subject contains the OTP, body only has expiry note.
        val subjectOtp = CapsuleNotificationListenerService.parseOtpForNotification(
            title = "Your verification code is 482913",
            primaryText = "This code expires in 5 minutes.",
        )
        assertTrue(subjectOtp is OtpParseResult.Success)
        subjectOtp as OtpParseResult.Success
        assertEquals("482913", subjectOtp.code)
        assertEquals(5, subjectOtp.validForMinutes)

        // Split Chinese title ("验证码") + numeric body ("849201").
        val splitOtp = CapsuleNotificationListenerService.parseOtpForNotification(
            title = "验证码",
            primaryText = "849201",
        )
        assertEquals("849201", (splitOtp as OtpParseResult.Success).code)

        // Split brand title + generic "Code:" body.
        val splitBrand = CapsuleNotificationListenerService.parseOtpForNotification(
            title = "Telegram",
            primaryText = "Code: 516204",
        )
        assertEquals("516204", (splitBrand as OtpParseResult.Success).code)

        // Numeric SMS shortcode sender title must NOT cause false Ambiguous with body OTP.
        val shortcodeSms = CapsuleNotificationListenerService.parseOtpForNotification(
            title = "106900",
            primaryText = "验证码是 482913，5分钟内有效",
        )
        assertEquals("482913", (shortcodeSms as OtpParseResult.Success).code)

        // Split verification request: phrase in subject, URL in body.
        val splitLink = CapsuleNotificationListenerService.parseVerificationForNotification(
            title = "Verify your email address",
            primaryText = "Open https://auth.example.test/verify?token=abc",
        )
        assertEquals("https://auth.example.test/verify?token=abc", splitLink?.url)
    }

    @Test
    fun downloadAppRuleExcludesNoisyDownloadNotificationsByKeyword() {
        val noisyModelDownload = NormalizedNotification(
            packageName = "com.noisy.app",
            notificationKey = "0|com.noisy.app|1|null|10001",
            title = "Downloading voice model pack",
            primaryText = "35 MB / 100 MB",
            messageTexts = emptyList(),
            combinedText = "Downloading voice model pack\n35 MB / 100 MB",
            postedAtMillis = 1_000L,
            contentIntent = null,
            smallIcon = null,
            largeIcon = null,
            senderIcon = null,
            actions = emptyList(),
            isGroupSummary = false,
            isOngoing = true,
            channelId = "downloads",
            accentColor = Notification.COLOR_DEFAULT,
            subText = "background-sync",
            progress = 35,
            progressMax = 100,
            hasProgress = true,
        )

        val defaultRule = AppRule()
        assertTrue(CapsuleNotificationListenerService.evaluateDownloadAppRule(defaultRule, noisyModelDownload).matches)

        val excludeRule = AppRule(excludeKeywords = "voice model, cache")
        assertFalse(CapsuleNotificationListenerService.evaluateDownloadAppRule(excludeRule, noisyModelDownload).matches)

        val excludeSubTextRule = AppRule(excludeKeywords = "background-sync")
        assertFalse(CapsuleNotificationListenerService.evaluateDownloadAppRule(excludeSubTextRule, noisyModelDownload).matches)
    }

    @Test
    fun historyRecordNonWhitelistedGatesNonWhitelistedAppsByDefaultWhilePreservingWhitelistAndDefaultSms() {
        // Default privacy posture (recordNonWhitelisted = false): non-whitelisted banking/2FA app is NOT recorded.
        assertFalse(
            CapsuleNotificationListenerService.shouldRecordHistoryForNotification(
                recordHistory = true,
                historyEnabled = true,
                appRuleRecordHistory = true,
                isWhitelisted = false,
                isDefaultSms = false,
                recordNonWhitelisted = false,
            ),
        )
        // Whitelisted app IS recorded even when recordNonWhitelisted = false.
        assertTrue(
            CapsuleNotificationListenerService.shouldRecordHistoryForNotification(
                recordHistory = true,
                historyEnabled = true,
                appRuleRecordHistory = true,
                isWhitelisted = true,
                isDefaultSms = false,
                recordNonWhitelisted = false,
            ),
        )
        // Default SMS app IS recorded even when recordNonWhitelisted = false.
        assertTrue(
            CapsuleNotificationListenerService.shouldRecordHistoryForNotification(
                recordHistory = true,
                historyEnabled = true,
                appRuleRecordHistory = true,
                isWhitelisted = false,
                isDefaultSms = true,
                recordNonWhitelisted = false,
            ),
        )
        // Explicit user opt-in records non-whitelisted apps too.
        assertTrue(
            CapsuleNotificationListenerService.shouldRecordHistoryForNotification(
                recordHistory = true,
                historyEnabled = true,
                appRuleRecordHistory = true,
                isWhitelisted = false,
                isDefaultSms = false,
                recordNonWhitelisted = true,
            ),
        )
        // Global history disabled, per-app rule disabled, or ranking-only pass always blocks recording.
        assertFalse(
            CapsuleNotificationListenerService.shouldRecordHistoryForNotification(
                recordHistory = true,
                historyEnabled = false,
                appRuleRecordHistory = true,
                isWhitelisted = true,
                isDefaultSms = true,
                recordNonWhitelisted = true,
            ),
        )
        assertFalse(
            CapsuleNotificationListenerService.shouldRecordHistoryForNotification(
                recordHistory = true,
                historyEnabled = true,
                appRuleRecordHistory = false,
                isWhitelisted = true,
                isDefaultSms = true,
                recordNonWhitelisted = true,
            ),
        )
        assertFalse(
            CapsuleNotificationListenerService.shouldRecordHistoryForNotification(
                recordHistory = false,
                historyEnabled = true,
                appRuleRecordHistory = true,
                isWhitelisted = true,
                isDefaultSms = true,
                recordNonWhitelisted = true,
            ),
        )
    }
}
