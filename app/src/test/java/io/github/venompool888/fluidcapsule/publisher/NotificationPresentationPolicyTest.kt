package io.github.venompool888.fluidcapsule.publisher

import android.app.Notification
import android.app.PendingIntent
import io.github.venompool888.fluidcapsule.core.CapsuleAction
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.core.CapsulePrivacy
import io.github.venompool888.fluidcapsule.notification.NotificationNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPresentationPolicyTest {
    @Test
    fun normalizerAndFactoryResolveSourceOrDefaultAccentColorAndForceOpaqueAlpha() {
        val sourceColor = 0xFF1A73E8.toInt()
        val rgbOnlyBlue = 0x001A73E8
        val translucentBlue = 0x801A73E8.toInt()

        assertEquals(sourceColor, NotificationNormalizer.extractAccentColor(sourceColor))
        assertEquals(sourceColor, NotificationNormalizer.extractAccentColor(rgbOnlyBlue))
        assertEquals(sourceColor, NotificationNormalizer.extractAccentColor(translucentBlue))
        assertEquals(Notification.COLOR_DEFAULT, NotificationNormalizer.extractAccentColor(0))

        assertEquals(sourceColor, NotificationFactory.resolveAccentColor(sourceColor))
        assertEquals(sourceColor, NotificationFactory.resolveAccentColor(rgbOnlyBlue))
        assertEquals(sourceColor, NotificationFactory.resolveAccentColor(translucentBlue))
        assertEquals(
            NotificationFactory.DEFAULT_ACCENT_COLOR,
            NotificationFactory.resolveAccentColor(Notification.COLOR_DEFAULT),
        )
        assertEquals(
            NotificationFactory.DEFAULT_ACCENT_COLOR,
            NotificationFactory.resolveAccentColor(0),
        )
    }

    @Test
    fun resolveWhenMillisFallsBackFromNonPositiveTimestamps() {
        val valid = baseEvent(kind = CapsuleKind.NOTIFICATION)
            .copy(sourcePostedAtMillis = 5_000L, createdAtMillis = 2_000L)
        assertEquals(5_000L, NotificationFactory.resolveWhenMillis(valid, nowMillis = 9_000L))

        val zeroSourcePostTime = valid.copy(sourcePostedAtMillis = 0L, createdAtMillis = 2_000L)
        assertEquals(2_000L, NotificationFactory.resolveWhenMillis(zeroSourcePostTime, nowMillis = 9_000L))

        val negativeSourceAndCreated = valid.copy(sourcePostedAtMillis = -1L, createdAtMillis = 0L)
        assertEquals(9_000L, NotificationFactory.resolveWhenMillis(negativeSourceAndCreated, nowMillis = 9_000L))
    }

    @Test
    fun otpSubTextUsesSourceLabelWithoutDuplicatingCopyHint() {
        val withoutLabel = baseEvent(
            kind = CapsuleKind.OTP,
            sourceLabel = null,
            action = CapsuleAction.CopySensitiveText("482913"),
        )
        val withLabel = withoutLabel.copy(sourceLabel = "流体胶囊")

        assertNull(NotificationFactory.resolveSubText(withoutLabel))
        assertEquals("流体胶囊", NotificationFactory.resolveSubText(withLabel))
    }

    @Test
    fun otpAndVerificationDropFakeProgressBarOutsideOppo() {
        val otp = baseEvent(
            kind = CapsuleKind.OTP,
            body = "5 分钟内有效 · 点击复制",
            action = CapsuleAction.CopySensitiveText("482913"),
        )
        val verification = baseEvent(
            kind = CapsuleKind.VERIFICATION,
            body = "点击打开验证链接",
            action = CapsuleAction.OpenVerificationLink("https://example.test/verify"),
        )

        assertEquals(
            LiveUpdateStyleSpec.LegacyAlertProgress,
            AospLiveUpdatePublisher.selectStyle(otp, NotificationDeviceProfile.OPPO),
        )
        assertEquals(
            LiveUpdateStyleSpec.LegacyAlertProgress,
            AospLiveUpdatePublisher.selectStyle(verification, NotificationDeviceProfile.OPPO),
        )

        listOf(
            NotificationDeviceProfile.PIXEL,
            NotificationDeviceProfile.SAMSUNG,
            NotificationDeviceProfile.DEFAULT,
        ).forEach { profile ->
            assertEquals(
                LiveUpdateStyleSpec.Standard,
                AospLiveUpdatePublisher.selectStyle(otp, profile),
            )
            assertEquals(
                LiveUpdateStyleSpec.Standard,
                AospLiveUpdatePublisher.selectStyle(verification, profile),
            )
        }
    }

    @Test
    fun notificationsUseBigTextOnlyForMultilineOrLongBody() {
        val shortMsg = baseEvent(kind = CapsuleKind.NOTIFICATION, body = "晚上见")
        assertEquals(
            LiveUpdateStyleSpec.Standard,
            AospLiveUpdatePublisher.selectStyle(shortMsg, NotificationDeviceProfile.PIXEL),
        )

        val multiLine = shortMsg.copy(
            body = "第一条 · 第二条",
            expandedBody = "第一条\n第二条",
        )
        assertEquals(
            LiveUpdateStyleSpec.BigText("第一条\n第二条"),
            AospLiveUpdatePublisher.selectStyle(multiLine, NotificationDeviceProfile.SAMSUNG),
        )

        val longBody = "这是一段超过四十八个字符的长通知正文内容，用来验证展开视图会自动切换为原生 BigTextStyle 而不会截断。"
        val longMsg = shortMsg.copy(body = longBody)
        assertEquals(
            LiveUpdateStyleSpec.BigText(longBody),
            AospLiveUpdatePublisher.selectStyle(longMsg, NotificationDeviceProfile.PIXEL),
        )
    }

    @Test
    fun realProgressUsesDeterminateOrIndeterminateProgressStyle() {
        val sourceColor = 0xFFFFB000.toInt()
        val determinate = baseEvent(
            kind = CapsuleKind.CUSTOM,
            progress = 72,
            progressMax = 100,
            accentColor = sourceColor,
        )
        assertEquals(
            LiveUpdateStyleSpec.DeterminateProgress(
                current = 72,
                maximum = 100,
                accentColor = sourceColor,
            ),
            AospLiveUpdatePublisher.selectStyle(determinate, NotificationDeviceProfile.PIXEL),
        )

        val indeterminate = baseEvent(
            kind = CapsuleKind.CUSTOM,
            progress = null,
            progressIndeterminate = true,
        )
        assertEquals(
            LiveUpdateStyleSpec.IndeterminateProgress(NotificationFactory.DEFAULT_ACCENT_COLOR),
            AospLiveUpdatePublisher.selectStyle(indeterminate, NotificationDeviceProfile.SAMSUNG),
        )

        val clampedMaxAndOverflow = baseEvent(
            kind = CapsuleKind.CUSTOM,
            progress = 250,
            progressMax = 0,
            accentColor = 0x00FFB000,
        )
        assertEquals(
            LiveUpdateStyleSpec.DeterminateProgress(
                current = 1,
                maximum = 1,
                accentColor = 0xFFFFB000.toInt(),
            ),
            AospLiveUpdatePublisher.selectStyle(clampedMaxAndOverflow, NotificationDeviceProfile.PIXEL),
        )

        val clampedNegative = baseEvent(
            kind = CapsuleKind.CUSTOM,
            progress = -15,
            progressMax = 50,
            accentColor = sourceColor,
        )
        assertEquals(
            LiveUpdateStyleSpec.DeterminateProgress(
                current = 0,
                maximum = 50,
                accentColor = sourceColor,
            ),
            AospLiveUpdatePublisher.selectStyle(clampedNegative, NotificationDeviceProfile.PIXEL),
        )
    }

    @Test
    fun alertTrackerSilencesOnlyUpdatesForSameEventId() {
        val tracker = CapsuleAlertTracker()

        assertFalse(tracker.nextOnlyAlertOnce("event-a"))
        assertTrue(tracker.nextOnlyAlertOnce("event-a"))
        assertFalse(tracker.nextOnlyAlertOnce("event-b"))
        assertTrue(tracker.nextOnlyAlertOnce("event-b"))
        assertFalse(tracker.nextOnlyAlertOnce("event-a"))

        tracker.reset()
        assertNull(tracker.lastPublishedEventId)
        assertFalse(tracker.nextOnlyAlertOnce("event-a"))
    }

    @Test
    fun resolveCapsuleChannelIdSelectsQuietChannelWhenSuppressingHeadsUp() {
        assertEquals(
            NotificationFactory.CAPSULE_CHANNEL_ID,
            NotificationFactory.resolveCapsuleChannelId(suppressHeadsUp = false),
        )
        assertEquals(
            NotificationFactory.CAPSULE_QUIET_CHANNEL_ID,
            NotificationFactory.resolveCapsuleChannelId(suppressHeadsUp = true),
        )
    }

    @Test
    fun queueReducerContainsEventReportsMembershipAccurately() {
        val reducer = CapsuleQueueReducer()
        assertFalse(reducer.containsEvent("ev-1"))

        reducer.submit(
            baseEvent(kind = CapsuleKind.OTP).copy(eventId = "ev-1", dedupeKey = "k-1"),
            now = 1_000L,
        )
        assertTrue(reducer.containsEvent("ev-1"))
        assertFalse(reducer.containsEvent("unrelated-system-notif"))

        reducer.removeEvent("ev-1", now = 2_000L)
        assertFalse(reducer.containsEvent("ev-1"))
    }

    @Test
    fun subTextRetainsSourceLabelWhenActionIsNone() {
        val noActionEvent = baseEvent(
            kind = CapsuleKind.NOTIFICATION,
            sourceLabel = "Speedtest",
            action = CapsuleAction.None,
        )
        assertEquals("Speedtest", NotificationFactory.resolveSubText(noActionEvent))
        assertNull(NotificationFactory.resolveSubText(noActionEvent.copy(sourceLabel = "   ")))
    }

    @Test
    fun forwardActionRoutingAndMutabilityFlagsRespectBalAndRemoteInputs() {
        assertEquals(
            ForwardActionTarget.OPEN_ORIGINAL_ACTIVITY,
            NotificationFactory.resolveForwardActionTarget(isActivityAction = true),
        )
        assertEquals(
            ForwardActionTarget.BROADCAST_RECEIVER,
            NotificationFactory.resolveForwardActionTarget(isActivityAction = false),
        )

        val immutableFlags = NotificationFactory.resolveForwardActionFlags(hasRemoteInputs = false)
        assertTrue(immutableFlags and PendingIntent.FLAG_IMMUTABLE != 0)
        assertEquals(0, immutableFlags and PendingIntent.FLAG_MUTABLE)

        val mutableFlags = NotificationFactory.resolveForwardActionFlags(hasRemoteInputs = true)
        assertTrue(mutableFlags and PendingIntent.FLAG_MUTABLE != 0)
        assertEquals(0, mutableFlags and PendingIntent.FLAG_IMMUTABLE)
    }

    @Test
    fun channelLocaleCacheSkipsSameLocaleAndInvalidatesOnLocaleChange() {
        val cache = ChannelLocaleCache()
        assertTrue(cache.shouldCreate("en-US"))
        cache.markCreated("en-US")
        assertFalse(cache.shouldCreate("en-US"))
        assertTrue(cache.shouldCreate("zh-CN"))
        cache.markCreated("zh-CN")
        assertFalse(cache.shouldCreate("zh-CN"))
        cache.reset()
        assertTrue(cache.shouldCreate("zh-CN"))
    }

    @Test
    fun notifyWithFallbackIconFallsBackCleanlyWhenForeignIconThrows() {
        var fallbackCalled = false
        assertEquals(
            NotifyOutcome.PRIMARY_POSTED,
            NotificationFactory.notifyWithFallbackIcon(
                notifyPrimary = {},
                notifyFallback = { fallbackCalled = true },
            ),
        )
        assertFalse(fallbackCalled)

        assertEquals(
            NotifyOutcome.FALLBACK_ICON_POSTED,
            NotificationFactory.notifyWithFallbackIcon(
                notifyPrimary = { throw IllegalArgumentException("Bad foreign icon") },
                notifyFallback = { fallbackCalled = true },
            ),
        )
        assertTrue(fallbackCalled)

        assertEquals(
            NotifyOutcome.FAILED,
            NotificationFactory.notifyWithFallbackIcon(
                notifyPrimary = { throw SecurityException("Permission denied") },
                notifyFallback = { throw SecurityException("Permission denied") },
            ),
        )
    }

    @Test
    fun shortCriticalTextTruncatesCleanlyToSevenCharsWithoutBreakingSurrogates() {
        val longOtp = baseEvent(kind = CapsuleKind.OTP).copy(shortText = "90779837")
        assertEquals("9077983", AospLiveUpdatePublisher.resolveShortCriticalText(longOtp, "OTP"))

        val hiddenOtp = longOtp.copy(privacy = CapsulePrivacy.HIDE_SENSITIVE)
        assertEquals("OTP", AospLiveUpdatePublisher.resolveShortCriticalText(hiddenOtp, "OTP"))

        val emojiEvent = baseEvent(kind = CapsuleKind.NOTIFICATION).copy(shortText = "abcdef\uD83D\uDE00")
        assertEquals("abcdef", AospLiveUpdatePublisher.resolveShortCriticalText(emojiEvent, "OTP"))
    }

    private fun baseEvent(
        kind: CapsuleKind,
        sourceLabel: String? = "Source",
        body: String = "Body",
        action: CapsuleAction = CapsuleAction.None,
        progress: Int? = null,
        progressMax: Int = 100,
        progressIndeterminate: Boolean = false,
        accentColor: Int = Notification.COLOR_DEFAULT,
    ) = CapsuleEvent(
        sourcePackage = "test.pkg",
        sourceLabel = sourceLabel,
        eventId = "ev-1",
        kind = kind,
        title = "Title",
        shortText = "482913",
        body = body,
        action = action,
        privacy = CapsulePrivacy.SHOW_FULL,
        createdAtMillis = 1_000L,
        expiresAtMillis = 61_000L,
        dedupeKey = "ev-1",
        progress = progress,
        progressMax = progressMax,
        progressIndeterminate = progressIndeterminate,
        accentColor = accentColor,
    )
}
