package io.github.venompool888.fluidcapsule.ui.state

import io.github.venompool888.fluidcapsule.MainActivity
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.diagnostics.DiagnosticsSnapshot
import io.github.venompool888.fluidcapsule.settings.AppRule
import io.github.venompool888.fluidcapsule.ui.screens.ParsedOutcomeCategory
import io.github.venompool888.fluidcapsule.ui.screens.PublishDetailCategory
import io.github.venompool888.fluidcapsule.ui.screens.classifyParseOutcome
import io.github.venompool888.fluidcapsule.ui.screens.classifyPublishDetail
import io.github.venompool888.fluidcapsule.ui.screens.formatRecentSourceLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiStateModelsTest {
    @Test
    fun systemHealthStateTracksCoreAndAccessibilityChannelsSeparately() {
        val base = SystemHealthState(
            notificationListenerEnabled = true,
            listenerConnected = false,
            postNotificationsGranted = true,
            sensitiveNotificationsGranted = true,
            promotedNotificationsAllowed = false,
            batteryOptimizationIgnored = true,
            accessibilityKeepAliveEnabled = true,
            accessibilityConnected = true,
            keepAliveRequested = true,
            diagnostics = DiagnosticsSnapshot(
                listenerConnected = false,
                listenerChangedAt = 0L,
                lastNotificationPackage = null,
                lastNotificationAt = 0L,
                lastParseOutcome = null,
                lastParseAt = 0L,
                lastPublisher = null,
                lastPublishDetail = null,
                lastPublishAt = 0L,
                accessibilityConnected = true,
                accessibilityChangedAt = 1_000L,
            ),
        )
        assertFalse(base.listenerReady)
        assertTrue(base.accessibilityReady)
        assertEquals(3, base.coreReadyCount)
        assertFalse(base.isAllCoreReady)

        val ready = base.copy(listenerConnected = true, promotedNotificationsAllowed = true)
        assertTrue(ready.listenerReady)
        assertEquals(SystemHealthState.CORE_CHECK_COUNT, ready.coreReadyCount)
        assertTrue(ready.isAllCoreReady)
        assertFalse(ready.overlayPermissionGranted)
        assertEquals(SystemHealthState.CORE_CHECK_COUNT, ready.copy(overlayPermissionGranted = true).coreReadyCount)
    }

    @Test
    fun appsUiStateFiltersByCategoryAndSearchQuery() {
        val wechat = AppEntryUi(
            packageName = "com.tencent.mm",
            label = "微信",
            isEmailApp = false,
            isDefaultSms = false,
            isEnabled = true,
            otpOnly = false,
            rule = AppRule(),
            capabilityTagResIds = listOf(R.string.apps_cap_tencent),
            supportsProgressOrReply = true,
        )
        val gmail = AppEntryUi(
            packageName = "com.google.android.gm",
            label = "Gmail",
            isEmailApp = true,
            isDefaultSms = false,
            isEnabled = false,
            otpOnly = true,
            rule = AppRule(),
            capabilityTagResIds = listOf(R.string.apps_cap_email),
            supportsProgressOrReply = false,
        )
        val bank = AppEntryUi(
            packageName = "com.example.bank",
            label = "掌上银行",
            isEmailApp = false,
            isDefaultSms = false,
            isEnabled = true,
            otpOnly = false,
            rule = AppRule(ttlMinutes = 10),
            capabilityTagResIds = emptyList(),
            supportsProgressOrReply = false,
        )
        val state = AppsUiState(entries = listOf(wechat, gmail, bank))

        assertTrue(gmail.hasCustomRule)
        assertTrue(bank.hasCustomRule)
        assertFalse(wechat.hasCustomRule)

        assertEquals(listOf(wechat, gmail, bank), state.visibleEntries)
        assertEquals(listOf(wechat, bank), state.copy(filter = AppFilter.ENABLED).visibleEntries)
        assertEquals(listOf(gmail, bank), state.copy(filter = AppFilter.CUSTOM_RULE).visibleEntries)
        assertEquals(listOf(wechat), state.copy(filter = AppFilter.PROGRESS_OR_REPLY).visibleEntries)
        assertEquals(listOf(gmail), state.copy(filter = AppFilter.EMAIL).visibleEntries)
        assertEquals(listOf(gmail), state.copy(searchQuery = "android.gm").visibleEntries)
        assertEquals(
            listOf(bank),
            state.copy(filter = AppFilter.ENABLED, searchQuery = "银行").visibleEntries,
        )
    }

    @Test
    fun historySortModeAndRuleSubscriptionBusyWorkCleanly() {
        assertEquals(HistorySortMode.TIME, HistorySortMode.fromStorageValue("time"))
        assertEquals(HistorySortMode.APP_COUNT, HistorySortMode.fromStorageValue("app_count"))
        assertEquals(HistorySortMode.TIME, HistorySortMode.fromStorageValue("unknown"))

        assertFalse(RuleSubscriptionUiState().isBusy)
        assertTrue(RuleSubscriptionUiState(checkInFlight = true).isBusy)
        assertTrue(RuleSubscriptionUiState(installInFlight = true).isBusy)
        assertTrue(RuleSubscriptionUiState(restoreInFlight = true).isBusy)
    }

    @Test
    fun canEnableOtpOverlayDirectlyAllowsAccessibilityOnlyOrOverlayOnlyUsers() {
        assertTrue(MainActivity.canEnableOtpOverlayDirectly(accessibilityActive = true, canDrawOverlays = false))
        assertTrue(MainActivity.canEnableOtpOverlayDirectly(accessibilityActive = false, canDrawOverlays = true))
        assertTrue(MainActivity.canEnableOtpOverlayDirectly(accessibilityActive = true, canDrawOverlays = true))
        assertFalse(MainActivity.canEnableOtpOverlayDirectly(accessibilityActive = false, canDrawOverlays = false))
    }

    @Test
    fun resolveDeviceOemHintCoversSamsungPixelColorOsAndGeneric() {
        assertEquals(DeviceOemHint.SAMSUNG, SystemHealthChecker.resolveDeviceOemHint("samsung", "samsung"))
        assertEquals(DeviceOemHint.PIXEL, SystemHealthChecker.resolveDeviceOemHint("Google", "google"))
        assertEquals(DeviceOemHint.COLOROS, SystemHealthChecker.resolveDeviceOemHint("OPPO", "OPPO"))
        assertEquals(DeviceOemHint.COLOROS, SystemHealthChecker.resolveDeviceOemHint("OnePlus", "OnePlus"))
        assertEquals(DeviceOemHint.COLOROS, SystemHealthChecker.resolveDeviceOemHint("realme", "realme"))
        assertEquals(DeviceOemHint.GENERIC, SystemHealthChecker.resolveDeviceOemHint("Xiaomi", "Redmi"))
    }

    @Test
    fun overviewDiagnosticsClassifiersStripRawTelemetryTokens() {
        val otpSuccess = classifyParseOutcome("OTP_SUCCESS_95")
        assertEquals(ParsedOutcomeCategory.OTP_SUCCESS, otpSuccess.category)
        assertEquals(95, otpSuccess.metricValue)

        val otpAmbiguous = classifyParseOutcome("OTP_AMBIGUOUS_3")
        assertEquals(ParsedOutcomeCategory.OTP_AMBIGUOUS, otpAmbiguous.category)
        assertEquals(3, otpAmbiguous.metricValue)

        val unknownOutcome = classifyParseOutcome("INTERNAL_DEBUG_TOKEN_42")
        assertEquals(ParsedOutcomeCategory.OTHER, unknownOutcome.category)
        assertNull(unknownOutcome.metricValue)

        assertEquals(
            PublishDetailCategory.CUTOUT_ISLAND,
            classifyPublishDetail("mode=ACCESSIBILITY_ISLAND, deferredLiveUpdate=true"),
        )
        assertEquals(
            PublishDetailCategory.OVERLAY_FALLBACK,
            classifyPublishDetail("mode=OVERLAY_FALLBACK, deferredLiveUpdate=true"),
        )
        assertEquals(
            PublishDetailCategory.DOWNLOAD_COMPLETED,
            classifyPublishDetail("mode=ACCESSIBILITY_ISLAND, status=COMPLETED"),
        )
        assertEquals(
            PublishDetailCategory.DOWNLOAD_FAILED,
            classifyPublishDetail("mode=OVERLAY_FALLBACK, status=FAILED"),
        )
        assertEquals(
            PublishDetailCategory.LIVE_UPDATE_PROMOTED,
            classifyPublishDetail("promotable=true, allowed=true, quiet=false"),
        )
        assertEquals(
            PublishDetailCategory.LIVE_UPDATE_QUIET,
            classifyPublishDetail("promotable=true, allowed=true, quiet=true"),
        )
        assertEquals(
            PublishDetailCategory.NONE,
            classifyPublishDetail("posted"),
        )
        assertEquals(
            PublishDetailCategory.NONE,
            classifyPublishDetail("true"),
        )

        assertEquals("Gmail (com.google.android.gm)", formatRecentSourceLabel("com.google.android.gm", "Gmail", "None"))
        assertEquals("com.google.android.gm", formatRecentSourceLabel("com.google.android.gm", "com.google.android.gm", "None"))
        assertEquals("None", formatRecentSourceLabel(null, null, "None"))
    }

    @Test
    fun emptyHealthAndDefaultHistoryUiStateHaveSafeInitialValues() {
        assertEquals(0, SystemHealthState.EMPTY.coreReadyCount)
        assertFalse(SystemHealthState.EMPTY.isAllCoreReady)
        assertNull(SystemHealthState.EMPTY.lastNotificationAppLabel)

        val history = HistoryUiState()
        assertFalse(history.timelineHasMore)
        assertFalse(history.timelineReachedHardCap)
        assertFalse(history.isLoadingMore)
        assertTrue(history.loadingGroupPackages.isEmpty())
        assertTrue(history.groupHasMore.isEmpty())
    }
}
