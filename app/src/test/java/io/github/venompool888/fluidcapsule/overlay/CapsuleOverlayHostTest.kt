package io.github.venompool888.fluidcapsule.overlay

import android.content.Intent
import android.view.Display
import io.github.venompool888.fluidcapsule.core.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class CapsuleOverlayHostTest {
    @Test
    fun otpCopyConfirmDefersDownloadAndPromotesCleanlyAfterMorphExits() {
        val sm = OverlayHostStateMachine()

        val showOtp = sm.onShowOtp("otp-1", isIsland = true)
        assertFalse(showOtp.mustRemoveExistingWindowImmediately)
        assertEquals(OverlayHostState.ACTIVE, sm.state)
        assertTrue(sm.isActiveForEvent(OverlayKind.OTP, "otp-1"))

        // User taps OTP -> enters 850ms copy confirmation MORPHING
        assertTrue(sm.onOtpCopyConfirmStart())
        assertEquals(OverlayHostState.MORPHING, sm.state)
        assertTrue(sm.isConfirmingCopy)
        assertFalse(sm.isActiveForEvent(OverlayKind.OTP, "otp-1"))

        // Coordinator consume() posts dismiss(otp-1): MUST be ignored during copy confirmation
        assertEquals(
            DismissDecision.Ignore,
            sm.onDismissRequested(OverlayKind.OTP, "otp-1", OverlayExitReason.DISMISS),
        )
        assertEquals(OverlayHostState.MORPHING, sm.state)

        // Queued Download arrives during the 850ms copy confirmation:
        // MUST defer instead of adding a colliding second window!
        val dlDecision = sm.onShowOrUpdateDownload(
            eventId = "dl-1",
            isIsland = true,
            skinChanged = false,
            geometryChanged = false,
            isTerminalStatus = false,
        )
        assertEquals(ShowDownloadDecision.DeferUntilIdle, dlDecision)
        assertEquals("dl-1", sm.pendingDownloadEventId)

        // Subsequent download progress tick coalesces cleanly into the same pending slot
        val dlUpdate = sm.onShowOrUpdateDownload(
            eventId = "dl-2",
            isIsland = true,
            skinChanged = false,
            geometryChanged = false,
            isTerminalStatus = false,
        )
        assertEquals(ShowDownloadDecision.DeferUntilIdle, dlUpdate)
        assertEquals("dl-2", sm.pendingDownloadEventId)

        // After 850ms, morph finishes -> transitions to EXITING
        val morphExit = sm.onDismissRequested(OverlayKind.OTP, null, OverlayExitReason.MORPH_FINISHED)
        assertTrue(morphExit is DismissDecision.StartExit)
        val exitToken = (morphExit as DismissDecision.StartExit).slotToken
        assertEquals(OverlayHostState.EXITING, sm.state)

        // Exit animation settles -> window removed, returns IDLE, promotes pending download!
        val settled = sm.onExitAnimationSettled(exitToken)
        assertTrue(settled.shouldRemoveWindow)
        assertTrue(settled.promotePendingDownload)
        assertEquals(OverlayHostState.IDLE, sm.state)
        assertNull(sm.pendingDownloadEventId)
    }

    @Test
    fun dismissingParkedDownloadClearsPendingPromotion() {
        val sm = OverlayHostStateMachine()
        sm.onShowOtp("otp-1", isIsland = true)
        sm.onOtpCopyConfirmStart()
        assertEquals(
            ShowDownloadDecision.DeferUntilIdle,
            sm.onShowOrUpdateDownload("dl-1", isIsland = true, skinChanged = false, geometryChanged = false, isTerminalStatus = false),
        )

        // Download finishes/cancelled while parked
        assertEquals(
            DismissDecision.Ignore,
            sm.onDismissRequested(OverlayKind.DOWNLOAD, "dl-1", OverlayExitReason.DISMISS),
        )
        assertNull(sm.pendingDownloadEventId)

        val exit = sm.onDismissRequested(OverlayKind.OTP, null, OverlayExitReason.MORPH_FINISHED) as DismissDecision.StartExit
        val settled = sm.onExitAnimationSettled(exit.slotToken)
        assertTrue(settled.shouldRemoveWindow)
        assertFalse(settled.promotePendingDownload)
    }

    @Test
    fun switchingBetweenOtpAndDownloadForcesImmediatePriorRemovalWithoutOverlap() {
        val sm = OverlayHostStateMachine()

        // Download is active, coordinator calls dismiss(null) then showOtp("otp-1")
        val dlAttach = sm.onShowOrUpdateDownload("dl-1", isIsland = true, skinChanged = false, geometryChanged = false, isTerminalStatus = false)
        assertTrue(dlAttach is ShowDownloadDecision.AttachNew)
        assertFalse((dlAttach as ShowDownloadDecision.AttachNew).mustRemoveExistingWindowImmediately)

        val dlExit = sm.onDismissRequested(OverlayKind.DOWNLOAD, null, OverlayExitReason.DISMISS)
        assertTrue(dlExit is DismissDecision.StartExit)
        assertEquals(OverlayHostState.EXITING, sm.state)

        // OTP arrives while Download is still EXITING (300ms window): MUST synchronously remove Download first!
        val otpShow = sm.onShowOtp("otp-1", isIsland = true)
        assertTrue(otpShow.mustRemoveExistingWindowImmediately)
        assertEquals(OverlayHostState.ACTIVE, sm.state)
        assertEquals(OverlayKind.OTP, sm.activeKind)

        // Stale exit callback from the preempted Download slot MUST be ignored
        val staleSettled = sm.onExitAnimationSettled((dlExit as DismissDecision.StartExit).slotToken)
        assertFalse(staleSettled.shouldRemoveWindow)
        assertEquals(OverlayHostState.ACTIVE, sm.state)

        // Reverse: OTP starts DISMISS exit, Download immediately arrives -> synchronously removes exiting OTP!
        val otpExit = sm.onDismissRequested(OverlayKind.OTP, null, OverlayExitReason.DISMISS)
        assertTrue(otpExit is DismissDecision.StartExit)
        val dlPreempt = sm.onShowOrUpdateDownload("dl-2", isIsland = true, skinChanged = false, geometryChanged = false, isTerminalStatus = false)
        assertTrue(dlPreempt is ShowDownloadDecision.AttachNew)
        assertTrue((dlPreempt as ShowDownloadDecision.AttachNew).mustRemoveExistingWindowImmediately)
    }

    @Test
    fun swipeFlingExitIsNeverOverwrittenByAsyncCoordinatorDismiss() {
        val sm = OverlayHostStateMachine()
        sm.onShowOtp("otp-1", isIsland = true)

        // User swipes up: host enters EXITING(SWIPE_FLING) BEFORE calling CapsuleCoordinator.consume()
        val flingExit = sm.onDismissRequested(OverlayKind.OTP, "otp-1", OverlayExitReason.SWIPE_FLING)
        assertTrue(flingExit is DismissDecision.StartExit)
        val flingStart = flingExit as DismissDecision.StartExit
        assertEquals(OverlayExitReason.SWIPE_FLING, flingStart.reason)
        assertEquals(OverlayHostState.EXITING, sm.state)
        assertEquals(OverlayExitReason.SWIPE_FLING, sm.exitReason)

        // Async dismiss posted by CapsuleCoordinator.consume() arrives 1ms later -> MUST be ignored!
        assertEquals(
            DismissDecision.Ignore,
            sm.onDismissRequested(OverlayKind.OTP, "otp-1", OverlayExitReason.DISMISS),
        )
        assertEquals(OverlayHostState.EXITING, sm.state)
        assertEquals(OverlayExitReason.SWIPE_FLING, sm.exitReason)

        // Queued Download promoted by consume() defers until swipe fling settles cleanly
        assertEquals(
            ShowDownloadDecision.DeferUntilIdle,
            sm.onShowOrUpdateDownload("dl-1", isIsland = true, skinChanged = false, geometryChanged = false, isTerminalStatus = false),
        )

        val settled = sm.onExitAnimationSettled(flingStart.slotToken)
        assertTrue(settled.shouldRemoveWindow)
        assertTrue(settled.promotePendingDownload)
        assertEquals(OverlayHostState.IDLE, sm.state)
    }

    @Test
    fun swappingActiveDownloadEventIdUpdatesInPlaceWithoutWindowTeardown() {
        val sm = OverlayHostStateMachine()

        val first = sm.onShowOrUpdateDownload(
            eventId = "dl-A",
            isIsland = true,
            skinChanged = false,
            geometryChanged = false,
            isTerminalStatus = false,
        )
        assertTrue(first is ShowDownloadDecision.AttachNew)
        assertTrue(sm.isActiveForEvent(OverlayKind.DOWNLOAD, "dl-A"))

        // Same event update -> UpdateInPlace(isEventSwap = false)
        val sameTick = sm.onShowOrUpdateDownload(
            eventId = "dl-A",
            isIsland = true,
            skinChanged = false,
            geometryChanged = false,
            isTerminalStatus = false,
        )
        assertEquals(ShowDownloadDecision.UpdateInPlace(isEventSwap = false), sameTick)

        // Different download eventId under same surface/skin/geometry -> UpdateInPlace(isEventSwap = true)!
        val swapToB = sm.onShowOrUpdateDownload(
            eventId = "dl-B",
            isIsland = true,
            skinChanged = false,
            geometryChanged = false,
            isTerminalStatus = false,
        )
        assertEquals(ShowDownloadDecision.UpdateInPlace(isEventSwap = true), swapToB)
        assertFalse(sm.isActiveForEvent(OverlayKind.DOWNLOAD, "dl-A"))
        assertTrue(sm.isActiveForEvent(OverlayKind.DOWNLOAD, "dl-B"))

        // Surface mode or skin or geometry change still rebuilds cleanly with immediate teardown
        val skinChanged = sm.onShowOrUpdateDownload(
            eventId = "dl-B",
            isIsland = true,
            skinChanged = true,
            geometryChanged = false,
            isTerminalStatus = false,
        )
        assertTrue(skinChanged is ShowDownloadDecision.AttachNew)
        assertTrue((skinChanged as ShowDownloadDecision.AttachNew).mustRemoveExistingWindowImmediately)
    }

    @Test
    fun screenOffSynchronouslyTearsDownOtpIncludingCopyConfirmAndReportsUnconsumedFallback() {
        val sm = OverlayHostStateMachine()

        // Case 1: Active plaintext OTP -> screen turns off -> immediate teardown + fallback notification
        sm.onShowOtp("otp-secret", isIsland = true)
        val screenOffActive = sm.onImmediateTeardown(ImmediateTeardownReason.SCREEN_OFF)
        assertTrue(screenOffActive.shouldRemoveWindow)
        assertEquals(OverlayKind.OTP, screenOffActive.activeKind)
        assertEquals("otp-secret", screenOffActive.activeFallbackEventId)
        assertEquals(OverlayHostState.IDLE, sm.state)

        // Case 2: Copy-confirming OTP + parked download -> screen turns off ->
        // STILL tears down immediately, does NOT re-notify already-copied OTP, DOES fail over parked download!
        sm.onShowOtp("otp-copied", isIsland = true)
        sm.onOtpCopyConfirmStart()
        sm.onShowOrUpdateDownload("dl-parked", isIsland = true, skinChanged = false, geometryChanged = false, isTerminalStatus = false)

        val screenOffMorph = sm.onImmediateTeardown(ImmediateTeardownReason.SCREEN_OFF)
        assertTrue(screenOffMorph.shouldRemoveWindow)
        assertNull(screenOffMorph.activeFallbackEventId)
        assertEquals("dl-parked", screenOffMorph.pendingDownloadFallbackEventId)
        assertEquals(OverlayHostState.IDLE, sm.state)
        assertFalse(sm.isConfirmingCopy)
    }

    @Test
    fun lifecycleBroadcastGuardTearsDownOnScreenOffDreamBackgroundAndLockedScreenOn() {
        // Screen off, Dream/AOD start, and user background ALWAYS tear down regardless of lock state
        assertTrue(
            OverlayLifecycleGuard.shouldTeardownForLifecycleBroadcast(
                action = Intent.ACTION_SCREEN_OFF,
                isKeyguardLocked = false,
                isInteractive = true,
            ),
        )
        assertTrue(
            OverlayLifecycleGuard.shouldTeardownForLifecycleBroadcast(
                action = Intent.ACTION_DREAMING_STARTED,
                isKeyguardLocked = false,
                isInteractive = true,
            ),
        )
        assertTrue(
            OverlayLifecycleGuard.shouldTeardownForLifecycleBroadcast(
                action = Intent.ACTION_DREAMING_STARTED,
                isKeyguardLocked = true,
                isInteractive = false,
            ),
        )
        assertTrue(
            OverlayLifecycleGuard.shouldTeardownForLifecycleBroadcast(
                action = Intent.ACTION_USER_BACKGROUND,
                isKeyguardLocked = false,
                isInteractive = true,
            ),
        )

        // ACTION_SCREEN_ON tears down when keyguard is locked or device is non-interactive
        assertTrue(
            OverlayLifecycleGuard.shouldTeardownForLifecycleBroadcast(
                action = Intent.ACTION_SCREEN_ON,
                isKeyguardLocked = true,
                isInteractive = true,
            ),
        )
        assertTrue(
            OverlayLifecycleGuard.shouldTeardownForLifecycleBroadcast(
                action = Intent.ACTION_SCREEN_ON,
                isKeyguardLocked = false,
                isInteractive = false,
            ),
        )
        assertFalse(
            OverlayLifecycleGuard.shouldTeardownForLifecycleBroadcast(
                action = Intent.ACTION_SCREEN_ON,
                isKeyguardLocked = false,
                isInteractive = true,
            ),
        )

        // Unrelated or null actions do not trigger teardown
        assertFalse(
            OverlayLifecycleGuard.shouldTeardownForLifecycleBroadcast(
                action = Intent.ACTION_DREAMING_STOPPED,
                isKeyguardLocked = true,
                isInteractive = true,
            ),
        )
        assertFalse(
            OverlayLifecycleGuard.shouldTeardownForLifecycleBroadcast(
                action = null,
                isKeyguardLocked = true,
                isInteractive = false,
            ),
        )
    }

    @Test
    fun displayStateGuardIsFailClosedForDozeOffNonInteractiveAndLockedKeyguard() {
        // Non-ON display states ALWAYS tear down (even if interactive=true and unlocked)
        for (nonOnState in listOf(
            Display.STATE_DOZE,
            Display.STATE_DOZE_SUSPEND,
            Display.STATE_OFF,
            Display.STATE_ON_SUSPEND,
            Display.STATE_UNKNOWN,
        )) {
            assertTrue(
                "Expected teardown for displayState=$nonOnState",
                OverlayLifecycleGuard.shouldTeardownForDisplayState(
                    displayState = nonOnState,
                    isInteractive = true,
                    isKeyguardLocked = false,
                ),
            )
        }

        // Boolean overload mirrors displayStateOn == false -> teardown
        assertTrue(
            OverlayLifecycleGuard.shouldTeardownForDisplayState(
                displayStateOn = false,
                isInteractive = true,
                isKeyguardLocked = false,
            ),
        )

        // Display ON but non-interactive -> teardown
        assertTrue(
            OverlayLifecycleGuard.shouldTeardownForDisplayState(
                displayState = Display.STATE_ON,
                isInteractive = false,
                isKeyguardLocked = false,
            ),
        )

        // Display ON and interactive, but keyguard is locked -> teardown
        assertTrue(
            OverlayLifecycleGuard.shouldTeardownForDisplayState(
                displayState = Display.STATE_ON,
                isInteractive = true,
                isKeyguardLocked = true,
            ),
        )

        // Only Display ON + interactive + unlocked keeps the overlay attached
        assertFalse(
            OverlayLifecycleGuard.shouldTeardownForDisplayState(
                displayState = Display.STATE_ON,
                isInteractive = true,
                isKeyguardLocked = false,
            ),
        )
        assertFalse(
            OverlayLifecycleGuard.shouldTeardownForDisplayState(
                displayStateOn = true,
                isInteractive = true,
                isKeyguardLocked = false,
            ),
        )
    }

    @Test
    fun dreamAndKeyguardTeardownClearsActiveMorphingAndExitingStatesWithFallbackContract() {
        val sm = OverlayHostStateMachine()

        // Pixel charging AOD/Dream repro: active OTP -> DREAMING_STARTED triggers SCREEN_OFF teardown
        assertTrue(
            OverlayLifecycleGuard.shouldTeardownForLifecycleBroadcast(
                action = Intent.ACTION_DREAMING_STARTED,
                isKeyguardLocked = true,
                isInteractive = false,
            ),
        )
        sm.onShowOtp("otp-pixel-aod", isIsland = true)
        val dreamTeardown = sm.onImmediateTeardown(ImmediateTeardownReason.SCREEN_OFF)
        assertTrue(dreamTeardown.shouldRemoveWindow)
        assertEquals(OverlayKind.OTP, dreamTeardown.activeKind)
        assertEquals("otp-pixel-aod", dreamTeardown.activeFallbackEventId)
        assertNull(dreamTeardown.pendingDownloadFallbackEventId)
        assertEquals(OverlayHostState.IDLE, sm.state)

        // Active download -> Display transitions to STATE_DOZE -> SCREEN_OFF teardown + fallback
        assertTrue(
            OverlayLifecycleGuard.shouldTeardownForDisplayState(
                displayState = Display.STATE_DOZE,
                isInteractive = false,
                isKeyguardLocked = true,
            ),
        )
        sm.onShowOrUpdateDownload(
            eventId = "dl-doze",
            isIsland = true,
            skinChanged = false,
            geometryChanged = false,
            isTerminalStatus = false,
        )
        val dozeTeardown = sm.onImmediateTeardown(ImmediateTeardownReason.SCREEN_OFF)
        assertTrue(dozeTeardown.shouldRemoveWindow)
        assertEquals(OverlayKind.DOWNLOAD, dozeTeardown.activeKind)
        assertEquals("dl-doze", dozeTeardown.activeFallbackEventId)
        assertEquals(OverlayHostState.IDLE, sm.state)

        // Exiting OTP (swipe fling) with parked download -> lockscreen/doze teardown removes window,
        // fails over parked download, and invalidates stale exit callback
        sm.onShowOtp("otp-exiting", isIsland = true)
        val exitStart = sm.onDismissRequested(
            kindFilter = OverlayKind.OTP,
            eventId = "otp-exiting",
            reason = OverlayExitReason.SWIPE_FLING,
        ) as DismissDecision.StartExit
        assertEquals(
            ShowDownloadDecision.DeferUntilIdle,
            sm.onShowOrUpdateDownload(
                eventId = "dl-parked-exit",
                isIsland = true,
                skinChanged = false,
                geometryChanged = false,
                isTerminalStatus = false,
            ),
        )
        val exitingTeardown = sm.onImmediateTeardown(ImmediateTeardownReason.SCREEN_OFF)
        assertTrue(exitingTeardown.shouldRemoveWindow)
        assertNull(exitingTeardown.activeFallbackEventId)
        assertEquals("dl-parked-exit", exitingTeardown.pendingDownloadFallbackEventId)
        assertEquals(OverlayHostState.IDLE, sm.state)

        // Stale exit animation completion after teardown must be a no-op
        val staleSettled = sm.onExitAnimationSettled(exitStart.slotToken)
        assertFalse(staleSettled.shouldRemoveWindow)
        assertFalse(staleSettled.promotePendingDownload)
    }

    @Test
    fun accessibilityOverlayLostTearsDownSynchronouslyEvenDuringCopyConfirmAndIsIdempotent() {
        val sm = OverlayHostStateMachine()

        // Active download lost when AccessibilityService unbinds -> immediate teardown + fallback
        sm.onShowOrUpdateDownload("dl-active", isIsland = true, skinChanged = false, geometryChanged = false, isTerminalStatus = false)
        val lostActive = sm.onImmediateTeardown(ImmediateTeardownReason.ACCESSIBILITY_LOST)
        assertTrue(lostActive.shouldRemoveWindow)
        assertEquals(OverlayKind.DOWNLOAD, lostActive.activeKind)
        assertEquals("dl-active", lostActive.activeFallbackEventId)
        assertEquals(OverlayHostState.IDLE, sm.state)

        // Subsequent onDestroy() after onUnbind() is an idempotent no-op
        val lostAgain = sm.onImmediateTeardown(ImmediateTeardownReason.ACCESSIBILITY_LOST)
        assertFalse(lostAgain.shouldRemoveWindow)
        assertNull(lostAgain.activeFallbackEventId)
        assertNull(lostAgain.pendingDownloadFallbackEventId)

        // Copy-confirming OTP lost on unbind -> STILL removed synchronously (never leaks dead token)
        sm.onShowOtp("otp-2", isIsland = true)
        sm.onOtpCopyConfirmStart()
        val lostConfirming = sm.onImmediateTeardown(ImmediateTeardownReason.ACCESSIBILITY_LOST)
        assertTrue(lostConfirming.shouldRemoveWindow)
        assertNull(lostConfirming.activeFallbackEventId)
        assertEquals(OverlayHostState.IDLE, sm.state)
    }

    @Test
    fun otpPreemptingCompletedDownloadMorphReportsPreemptedDownloadId() {
        val sm = OverlayHostStateMachine()
        sm.onShowOrUpdateDownload("dl-done", isIsland = true, skinChanged = false, geometryChanged = false, isTerminalStatus = false)
        assertTrue(sm.onDownloadCompletionMorphStart("dl-done"))
        assertFalse(sm.onDownloadCompletionMorphStart("dl-done")) // idempotent guard

        val otpDecision = sm.onShowOtp("otp-urgent", isIsland = true)
        assertTrue(otpDecision.mustRemoveExistingWindowImmediately)
        assertEquals("dl-done", otpDecision.preemptedCompletedDownloadId)
        assertEquals(OverlayKind.OTP, sm.activeKind)
    }

    @Test
    fun accessibilityFormatterRespectsOtpPrivacyAndFormatsDownloadCleanly() {
        val visibleOtp = OtpOverlayPresentation(
            eventId = "otp-1",
            otp = "482913",
            sourceLabel = "Bank",
            accentColor = 0xFF1A73E8.toInt(),
            showCodeDirectly = true,
            maskClipboardPreview = false,
            displayDurationMs = 12_000L,
        )
        assertEquals(
            "Bank, 482913, Copy",
            OverlayAccessibilityFormatter.formatOtpActive("Bank", visibleOtp, "Copy", "Tap to copy code"),
        )

        val hiddenOtp = visibleOtp.copy(showCodeDirectly = false)
        val hiddenLabel = OverlayAccessibilityFormatter.formatOtpActive(
            "Bank",
            hiddenOtp,
            "Copy",
            "Tap to copy code",
        )
        assertEquals("Bank, Tap to copy code", hiddenLabel)
        assertFalse("Hidden OTP accessibility label must never leak raw code", hiddenLabel.contains("482913"))

        assertEquals(
            "Copied 482913",
            OverlayAccessibilityFormatter.formatOtpCopied(visibleOtp, Locale.ENGLISH),
        )
        assertEquals(
            "Code copied",
            OverlayAccessibilityFormatter.formatOtpCopied(visibleOtp.copy(maskClipboardPreview = true), Locale.ENGLISH),
        )

        val downloadPres = DownloadOverlayPresentation(
            eventId = "dl-1",
            sourcePackage = "com.android.chrome",
            sourceLabel = "Chrome",
            title = "archive.zip",
            etaLabel = "15s left",
            ringCenterLabel = "62%",
            secondarySizeLabel = "62 MB / 100 MB",
            compactSizeLabel = "62M/100M",
            fraction = 0.62f,
            indeterminate = false,
            accentColor = 0xFF1A73E8.toInt(),
            status = DownloadStatus.ACTIVE,
            canToggleRingMode = true,
            openIntent = null,
        )
        assertEquals(
            "Chrome, archive.zip, 62%, 15s left, 62 MB / 100 MB",
            OverlayAccessibilityFormatter.formatDownload("Chrome", downloadPres),
        )
    }
}
