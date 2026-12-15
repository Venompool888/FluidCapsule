package io.github.venompool888.fluidcapsule.overlay

import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.graphics.drawable.RippleDrawable
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Display
import android.view.DisplayCutout
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.action.OpenOriginalActivity
import io.github.venompool888.fluidcapsule.action.OtpClipboardHelper
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.DownloadStatus
import io.github.venompool888.fluidcapsule.keepalive.KeepAliveAccessibilityService
import io.github.venompool888.fluidcapsule.publisher.CapsuleCoordinator
import io.github.venompool888.fluidcapsule.settings.DownloadRingMode
import io.github.venompool888.fluidcapsule.settings.ResolvedCapsuleSkin
import io.github.venompool888.fluidcapsule.settings.UserSettings
import io.github.venompool888.fluidcapsule.settings.activeLocale
import io.github.venompool888.fluidcapsule.ui.motion.Motion
import io.github.venompool888.fluidcapsule.ui.motion.ViewSpringProperty
import io.github.venompool888.fluidcapsule.ui.motion.ViewSpringTarget
import io.github.venompool888.fluidcapsule.ui.motion.animateColorArgb
import io.github.venompool888.fluidcapsule.ui.motion.animateSprings
import io.github.venompool888.fluidcapsule.ui.motion.applyOverlayAdaptiveRefreshRate
import io.github.venompool888.fluidcapsule.ui.motion.cancelSprings
import io.github.venompool888.fluidcapsule.ui.motion.performTickHaptic
import java.lang.ref.WeakReference
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class OverlayHostState {
    IDLE,
    ACTIVE,
    MORPHING,
    EXITING,
}

internal enum class OverlayKind {
    OTP,
    DOWNLOAD,
}

internal enum class OverlayExitReason {
    DISMISS,
    TIMEOUT,
    SWIPE_FLING,
    MORPH_FINISHED,
}

internal enum class ImmediateTeardownReason {
    SCREEN_OFF,
    ACCESSIBILITY_LOST,
    LANDSCAPE_FULLSCREEN,
    EXPLICIT,
}

internal data class ShowOtpDecision(
    val mustRemoveExistingWindowImmediately: Boolean,
    val preemptedCompletedDownloadId: String?,
    val slotToken: Long,
)

internal sealed interface ShowDownloadDecision {
    data object DeferUntilIdle : ShowDownloadDecision
    data class UpdateInPlace(val isEventSwap: Boolean) : ShowDownloadDecision
    data class AttachNew(
        val mustRemoveExistingWindowImmediately: Boolean,
        val slotToken: Long,
    ) : ShowDownloadDecision
}

internal sealed interface DismissDecision {
    data object Ignore : DismissDecision
    data class StartExit(
        val slotToken: Long,
        val reason: OverlayExitReason,
        val isIsland: Boolean,
    ) : DismissDecision
}

internal data class ExitSettledDecision(
    val shouldRemoveWindow: Boolean,
    val promotePendingDownload: Boolean,
)

internal data class ImmediateTeardownDecision(
    val shouldRemoveWindow: Boolean,
    val activeKind: OverlayKind?,
    val activeFallbackEventId: String?,
    val pendingDownloadFallbackEventId: String?,
)

/**
 * Pure, JVM-testable single-slot state machine governing the unified Dynamic Island /
 * floating overlay host.
 *
 * Invariants:
 * 1. Single WindowManager slot: at most one overlay window is attached at any instant.
 * 2. During OTP copy-confirmation [OverlayHostState.MORPHING] or an in-flight
 *    [OverlayExitReason.SWIPE_FLING], incoming Download overlays park in a single coalesced
 *    pending slot instead of opening a colliding second window or cutting off the fling.
 * 3. While [OverlayHostState.EXITING], subsequent animated [onDismissRequested] calls are
 *    ignored so async coordinator dismisses cannot overwrite a velocity-driven swipe fling.
 * 4. Swapping active download eventIds under matching surface/skin/geometry updates the
 *    existing window in place without teardown or re-attachment.
 * 5. [onImmediateTeardown] synchronously tears down ANY state (including copy-confirmation
 *    [OverlayHostState.MORPHING]) and reports unconsumed eventIds for notification fallback.
 */
internal class OverlayHostStateMachine {
    var state: OverlayHostState = OverlayHostState.IDLE
        private set

    var activeKind: OverlayKind? = null
        private set

    var activeEventId: String? = null
        private set

    var activeIsIsland: Boolean = false
        private set

    var isConfirmingCopy: Boolean = false
        private set

    var exitReason: OverlayExitReason? = null
        private set

    var pendingDownloadEventId: String? = null
        private set

    var generation: Long = 0L
        private set

    @Synchronized
    fun isActiveForEvent(kind: OverlayKind, eventId: String): Boolean {
        if (activeKind != kind || activeEventId != eventId) return false
        return when (kind) {
            OverlayKind.OTP -> state == OverlayHostState.ACTIVE && !isConfirmingCopy
            OverlayKind.DOWNLOAD -> state == OverlayHostState.ACTIVE || state == OverlayHostState.MORPHING
        }
    }

    @Synchronized
    fun onShowOtp(eventId: String, isIsland: Boolean): ShowOtpDecision {
        val mustRemove = state != OverlayHostState.IDLE
        val preemptedCompletedDownloadId = if (state == OverlayHostState.MORPHING && activeKind == OverlayKind.DOWNLOAD) {
            activeEventId
        } else {
            null
        }
        pendingDownloadEventId = null
        generation += 1L
        state = OverlayHostState.ACTIVE
        activeKind = OverlayKind.OTP
        activeEventId = eventId
        activeIsIsland = isIsland
        isConfirmingCopy = false
        exitReason = null
        return ShowOtpDecision(
            mustRemoveExistingWindowImmediately = mustRemove,
            preemptedCompletedDownloadId = preemptedCompletedDownloadId,
            slotToken = generation,
        )
    }

    @Synchronized
    fun onShowOrUpdateDownload(
        eventId: String,
        isIsland: Boolean,
        skinChanged: Boolean,
        geometryChanged: Boolean,
        isTerminalStatus: Boolean,
    ): ShowDownloadDecision {
        if (state == OverlayHostState.MORPHING && activeKind == OverlayKind.OTP && isConfirmingCopy) {
            pendingDownloadEventId = eventId
            return ShowDownloadDecision.DeferUntilIdle
        }
        if (state == OverlayHostState.EXITING && exitReason == OverlayExitReason.SWIPE_FLING) {
            pendingDownloadEventId = eventId
            return ShowDownloadDecision.DeferUntilIdle
        }
        if ((state == OverlayHostState.ACTIVE || state == OverlayHostState.MORPHING) &&
            activeKind == OverlayKind.DOWNLOAD &&
            activeIsIsland == isIsland &&
            !skinChanged &&
            !geometryChanged
        ) {
            val isSwap = activeEventId != eventId
            activeEventId = eventId
            state = if (isTerminalStatus) OverlayHostState.MORPHING else OverlayHostState.ACTIVE
            pendingDownloadEventId = null
            return ShowDownloadDecision.UpdateInPlace(isEventSwap = isSwap)
        }

        val mustRemove = state != OverlayHostState.IDLE
        pendingDownloadEventId = null
        generation += 1L
        state = if (isTerminalStatus) OverlayHostState.MORPHING else OverlayHostState.ACTIVE
        activeKind = OverlayKind.DOWNLOAD
        activeEventId = eventId
        activeIsIsland = isIsland
        isConfirmingCopy = false
        exitReason = null
        return ShowDownloadDecision.AttachNew(
            mustRemoveExistingWindowImmediately = mustRemove,
            slotToken = generation,
        )
    }

    @Synchronized
    fun onAttachFailed(slotToken: Long) {
        if (slotToken != generation) return
        clearActiveSlot()
    }

    @Synchronized
    fun onOtpCopyConfirmStart(): Boolean {
        if (state != OverlayHostState.ACTIVE || activeKind != OverlayKind.OTP || isConfirmingCopy) {
            return false
        }
        state = OverlayHostState.MORPHING
        isConfirmingCopy = true
        return true
    }

    @Synchronized
    fun onDownloadCompletionMorphStart(eventId: String): Boolean {
        if (state != OverlayHostState.ACTIVE ||
            activeKind != OverlayKind.DOWNLOAD ||
            activeEventId != eventId
        ) {
            return false
        }
        state = OverlayHostState.MORPHING
        return true
    }

    @Synchronized
    fun onDismissRequested(
        kindFilter: OverlayKind?,
        eventId: String?,
        reason: OverlayExitReason,
    ): DismissDecision {
        if (pendingDownloadEventId != null &&
            (kindFilter == null || kindFilter == OverlayKind.DOWNLOAD) &&
            (eventId == null || eventId == pendingDownloadEventId)
        ) {
            pendingDownloadEventId = null
        }

        if (state == OverlayHostState.IDLE) return DismissDecision.Ignore
        if (state == OverlayHostState.EXITING) return DismissDecision.Ignore
        if (kindFilter != null && activeKind != kindFilter) return DismissDecision.Ignore
        if (state == OverlayHostState.MORPHING &&
            activeKind == OverlayKind.OTP &&
            isConfirmingCopy &&
            reason != OverlayExitReason.MORPH_FINISHED
        ) {
            return DismissDecision.Ignore
        }
        if (eventId != null && eventId != activeEventId) return DismissDecision.Ignore

        state = OverlayHostState.EXITING
        exitReason = reason
        return DismissDecision.StartExit(
            slotToken = generation,
            reason = reason,
            isIsland = activeIsIsland,
        )
    }

    @Synchronized
    fun onExitAnimationSettled(slotToken: Long): ExitSettledDecision {
        if (slotToken != generation || state == OverlayHostState.IDLE) {
            return ExitSettledDecision(shouldRemoveWindow = false, promotePendingDownload = false)
        }
        val shouldPromote = pendingDownloadEventId != null
        pendingDownloadEventId = null
        clearActiveSlot()
        return ExitSettledDecision(
            shouldRemoveWindow = true,
            promotePendingDownload = shouldPromote,
        )
    }

    @Synchronized
    fun onImmediateTeardown(reason: ImmediateTeardownReason): ImmediateTeardownDecision {
        val hadWindow = state != OverlayHostState.IDLE
        val previousKind = activeKind
        val activeFallback = when {
            reason == ImmediateTeardownReason.EXPLICIT -> null
            state == OverlayHostState.ACTIVE && !isConfirmingCopy -> activeEventId
            else -> null
        }
        val pendingFallback = if (reason == ImmediateTeardownReason.EXPLICIT) {
            null
        } else {
            pendingDownloadEventId
        }
        pendingDownloadEventId = null
        if (hadWindow) {
            generation += 1L
        }
        clearActiveSlot()
        return ImmediateTeardownDecision(
            shouldRemoveWindow = hadWindow,
            activeKind = previousKind,
            activeFallbackEventId = activeFallback,
            pendingDownloadFallbackEventId = pendingFallback,
        )
    }

    private fun clearActiveSlot() {
        state = OverlayHostState.IDLE
        activeKind = null
        activeEventId = null
        activeIsIsland = false
        isConfirmingCopy = false
        exitReason = null
    }
}

internal data class OverlayDisplaySnapshot(
    val widthPx: Int,
    val heightPx: Int,
    val density: Float,
    val fontScale: Float,
    val statusBarTopPx: Int,
    val statusBarVisible: Boolean,
    val cutoutRect: CutoutRectPx?,
    val isNight: Boolean,
) {
    val isLandscapeFullscreen: Boolean
        get() = DynamicIslandGeometry.isLandscapeFullscreen(
            screenWidthPx = widthPx,
            screenHeightPx = heightPx,
            statusBarVisible = statusBarVisible,
        )
}

internal object OverlayLifecycleGuard {
    fun shouldTeardownForLifecycleBroadcast(
        action: String?,
        isKeyguardLocked: Boolean,
        isInteractive: Boolean = true,
    ): Boolean = when (action) {
        Intent.ACTION_SCREEN_OFF,
        Intent.ACTION_DREAMING_STARTED,
        Intent.ACTION_USER_BACKGROUND -> true
        Intent.ACTION_SCREEN_ON -> isKeyguardLocked || !isInteractive
        else -> false
    }

    fun shouldTeardownForDisplayState(
        displayStateOn: Boolean,
        isInteractive: Boolean,
        isKeyguardLocked: Boolean,
    ): Boolean = !displayStateOn || !isInteractive || isKeyguardLocked

    fun shouldTeardownForDisplayState(
        displayState: Int,
        isInteractive: Boolean,
        isKeyguardLocked: Boolean,
    ): Boolean = shouldTeardownForDisplayState(
        displayStateOn = displayState == Display.STATE_ON,
        isInteractive = isInteractive,
        isKeyguardLocked = isKeyguardLocked,
    )
}

internal object OverlayAccessibilityFormatter {
    fun formatOtpActive(
        sourceLabel: String,
        presentation: OtpOverlayPresentation,
        copyActionLabel: String,
        tapCopyHiddenLabel: String,
    ): String {
        val parts = if (presentation.showCodeDirectly) {
            listOf(sourceLabel, presentation.otp, copyActionLabel)
        } else {
            listOf(sourceLabel, tapCopyHiddenLabel)
        }
        return parts.map(String::trim).filter(String::isNotEmpty).joinToString(", ")
    }

    fun formatOtpCopied(
        presentation: OtpOverlayPresentation,
        locale: Locale,
    ): String = presentation.copiedLabel(locale)

    fun formatDownload(
        appTitle: String,
        presentation: DownloadOverlayPresentation,
    ): String {
        val parts = linkedSetOf<String>()
        appTitle.trim().takeIf(String::isNotEmpty)?.let(parts::add)
        presentation.title.trim().takeIf(String::isNotEmpty)?.let(parts::add)
        presentation.ringCenterLabel.trim().takeIf(String::isNotEmpty)?.let(parts::add)
        presentation.etaLabel.trim().takeIf(String::isNotEmpty)?.let(parts::add)
        presentation.secondarySizeLabel?.trim()?.takeIf(String::isNotEmpty)?.let(parts::add)
        return parts.joinToString(", ")
    }
}

internal object CapsuleOverlayHost {
    private const val COPY_CONFIRM_HOLD_MS = 850L
    private const val COMPLETED_HOLD_MS = 1_800L
    private const val FAILED_HOLD_MS = 2_200L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateMachine = OverlayHostStateMachine()
    private val mutedDownloadEventIds = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var onAccessibilityOverlayLostListener: ((String?) -> Unit)? = null

    private var activeRootRef: WeakReference<OverlayRootLayout>? = null
    private var activeWindowManager: WindowManager? = null
    private var activeLayoutParams: WindowManager.LayoutParams? = null
    private var activeDisplaySnapshot: OverlayDisplaySnapshot? = null
    private var activeSkin: ResolvedCapsuleSkin? = null
    private var activeHostContextRef: WeakReference<Context>? = null

    private var activeOtpPresentation: OtpOverlayPresentation? = null
    private var activeOtpIcon: Icon? = null
    private var otpAutoDismissCallback: ((String) -> Unit)? = null
    private var otpShowFailedCallback: ((String) -> Unit)? = null

    private var activeDownloadEvent: CapsuleEvent? = null
    private var activeDownloadPresentation: DownloadOverlayPresentation? = null
    private var downloadCurrentBadgeColor: Int = 0
    private var downloadCurrentStrokeColor: Int = 0
    private var downloadUserDismissedCallback: ((String) -> Unit)? = null
    private var downloadTerminalFinishedCallback: ((String) -> Unit)? = null
    private var downloadShowFailedCallback: ((String) -> Unit)? = null

    private var pendingDownloadRequest: PendingDownloadRequest? = null

    private var autoDismissRunnable: Runnable? = null
    private var morphRemoveRunnable: Runnable? = null
    private var terminalDismissRunnable: Runnable? = null
    private var badgeColorAnimator: ValueAnimator? = null
    private var strokeColorAnimator: ValueAnimator? = null

    private var screenOffReceiver: BroadcastReceiver? = null
    private var screenOffAppContextRef: WeakReference<Context>? = null
    private var displayManager: DisplayManager? = null
    private var displayListener: DisplayManager.DisplayListener? = null

    fun setOnAccessibilityOverlayLost(listener: ((String?) -> Unit)?) {
        onAccessibilityOverlayLostListener = listener
    }

    fun isActiveForEvent(kind: OverlayKind, eventId: String): Boolean =
        stateMachine.isActiveForEvent(kind, eventId)

    fun isDownloadMuted(eventId: String, sessionId: Long): Boolean =
        muteKey(eventId, sessionId) in mutedDownloadEventIds

    fun clearDownloadMuted(eventId: String) {
        mutedDownloadEventIds.removeIf { it == eventId || it.startsWith("$eventId#") }
    }

    private fun muteKey(eventId: String, sessionId: Long): String = "$eventId#$sessionId"

    fun isLandscapeFullscreen(context: Context): Boolean {
        val wm = resolveWindowManager(context) ?: return false
        return captureDisplaySnapshot(context, wm).isLandscapeFullscreen
    }

    fun showOtp(
        context: Context,
        presentation: OtpOverlayPresentation,
        sourceSmallIcon: Icon?,
        onAutoDismissTimeout: (String) -> Unit = {},
        onShowFailed: (String) -> Unit = {},
    ) {
        val appContext = context.applicationContext
        mainHandler.post {
            showOtpOnMainThread(
                appContext = appContext,
                presentation = presentation,
                sourceSmallIcon = sourceSmallIcon,
                onAutoDismissTimeout = onAutoDismissTimeout,
                onShowFailed = onShowFailed,
            )
        }
    }

    fun showOrUpdateDownload(
        context: Context,
        event: CapsuleEvent,
        presentation: DownloadOverlayPresentation,
        onUserDismissed: (String) -> Unit = {},
        onTerminalFinished: (String) -> Unit = {},
        onShowFailed: (String) -> Unit = {},
    ) {
        val appContext = context.applicationContext
        mainHandler.post {
            showOrUpdateDownloadOnMainThread(
                appContext = appContext,
                event = event,
                presentation = presentation,
                onUserDismissed = onUserDismissed,
                onTerminalFinished = onTerminalFinished,
                onShowFailed = onShowFailed,
            )
        }
    }

    fun triggerDownloadCompletionMorph(
        context: Context,
        eventId: String,
        onTerminalFinished: (String) -> Unit = {},
    ) {
        val appContext = context.applicationContext
        mainHandler.post {
            val root = activeRootRef?.get() ?: return@post
            val refs = root.downloadRefs ?: return@post
            if (root !== refs.root) return@post
            if (!stateMachine.onDownloadCompletionMorphStart(eventId)) return@post
            val current = activeDownloadPresentation ?: return@post
            val updated = current.copy(
                status = DownloadStatus.COMPLETED,
                etaLabel = appContext.getString(R.string.overlay_dl_done_eta),
                ringCenterLabel = "✓",
                fraction = 1f,
                indeterminate = false,
                canToggleRingMode = false,
            )
            downloadTerminalFinishedCallback = onTerminalFinished
            applyDownloadPresentationToViews(appContext, refs, updated, animate = true)
            scheduleDownloadTerminalDismiss(root, eventId, COMPLETED_HOLD_MS)
        }
    }

    fun dismiss(kindFilter: OverlayKind? = null, eventId: String? = null) {
        mainHandler.post {
            dismissOnMainThread(kindFilter, eventId, OverlayExitReason.DISMISS)
        }
    }

    fun dismissStaleOtp(incomingEventId: String) {
        mainHandler.post {
            if (stateMachine.activeKind == OverlayKind.OTP &&
                !stateMachine.isConfirmingCopy &&
                stateMachine.activeEventId != null &&
                stateMachine.activeEventId != incomingEventId
            ) {
                dismissOnMainThread(OverlayKind.OTP, null, OverlayExitReason.DISMISS)
            }
        }
    }

    /**
     * Synchronously tears down any active overlay window immediately (including during OTP
     * copy-confirmation morph or in-flight exit animation).
     */
    fun removeOverlayImmediate() {
        runOnMainSyncOrFront {
            performImmediateTeardownOnMainThread(ImmediateTeardownReason.EXPLICIT)
        }
    }

    /**
     * Called synchronously from [KeepAliveAccessibilityService.onUnbind] / [onDestroy].
     * Removes any attached overlay window immediately (even during copy confirmation) and
     * invokes fallback notification callbacks so deferred notifications are never lost.
     */
    fun onAccessibilityOverlayLost() {
        runOnMainSyncOrFront {
            val fallbackEventId = performImmediateTeardownOnMainThread(
                ImmediateTeardownReason.ACCESSIBILITY_LOST,
            )
            onAccessibilityOverlayLostListener?.invoke(fallbackEventId)
        }
    }

    private fun runOnMainSyncOrFront(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.postAtFrontOfQueue(block)
        }
    }

    private fun showOtpOnMainThread(
        appContext: Context,
        presentation: OtpOverlayPresentation,
        sourceSmallIcon: Icon?,
        onAutoDismissTimeout: (String) -> Unit,
        onShowFailed: (String) -> Unit,
    ) {
        if (isDeviceBlockedForOverlay(appContext)) {
            onShowFailed(presentation.eventId)
            return
        }
        val service = if (presentation.surfaceMode == OtpOverlaySurfaceMode.ACCESSIBILITY_ISLAND) {
            KeepAliveAccessibilityService.activeInstance()
        } else {
            null
        }
        val resolvedMode = when {
            service != null -> OtpOverlaySurfaceMode.ACCESSIBILITY_ISLAND
            Settings.canDrawOverlays(appContext) -> OtpOverlaySurfaceMode.APP_OVERLAY_FALLBACK
            else -> {
                onShowFailed(presentation.eventId)
                return
            }
        }
        val hostContext: Context = service ?: appContext
        val windowManager = hostContext.getSystemService(WindowManager::class.java)
        if (windowManager == null) {
            onShowFailed(presentation.eventId)
            return
        }
        val snapshot = captureDisplaySnapshot(hostContext, windowManager)
        if (isDeviceBlockedForOverlay(appContext, hostContext) || snapshot.isLandscapeFullscreen) {
            onShowFailed(presentation.eventId)
            return
        }

        val effectivePresentation = if (resolvedMode == presentation.surfaceMode) {
            presentation
        } else {
            presentation.copy(surfaceMode = resolvedMode)
        }
        val targetIsIsland = resolvedMode == OtpOverlaySurfaceMode.ACCESSIBILITY_ISLAND
        val previousTerminalCb = downloadTerminalFinishedCallback

        val decision = stateMachine.onShowOtp(effectivePresentation.eventId, targetIsIsland)
        pendingDownloadRequest = null
        if (decision.mustRemoveExistingWindowImmediately) {
            detachWindowAndTimersOnly()
        }

        OverlayReducedMotion.refresh(appContext)
        val skin = UserSettings.resolvedCapsuleSkin(appContext)
        val (refs, params) = buildOtpViewsAndParams(
            appContext = appContext,
            hostContext = hostContext,
            windowManager = windowManager,
            snapshot = snapshot,
            presentation = effectivePresentation,
            sourceSmallIcon = sourceSmallIcon,
            skin = skin,
            isIsland = targetIsIsland,
        )

        if (isDeviceBlockedForOverlay(appContext, hostContext)) {
            stateMachine.onAttachFailed(decision.slotToken)
            onShowFailed(effectivePresentation.eventId)
            return
        }

        val added = runCatching {
            windowManager.addView(refs.root, params)
            true
        }.getOrDefault(false)
        if (!added) {
            stateMachine.onAttachFailed(decision.slotToken)
            onShowFailed(effectivePresentation.eventId)
            return
        }

        refs.root.otpRefs = refs
        refs.root.downloadRefs = null
        activeRootRef = WeakReference(refs.root)
        activeWindowManager = windowManager
        activeLayoutParams = params
        activeDisplaySnapshot = snapshot
        activeSkin = skin
        activeHostContextRef = WeakReference(hostContext)
        activeOtpPresentation = effectivePresentation
        activeOtpIcon = sourceSmallIcon
        otpAutoDismissCallback = onAutoDismissTimeout
        otpShowFailedCallback = onShowFailed

        registerLifecycleGuards(appContext, hostContext)
        if (isDeviceBlockedForOverlay(appContext, hostContext)) {
            performImmediateTeardownOnMainThread(ImmediateTeardownReason.SCREEN_OFF)
            return
        }
        bindOtpInteractions(appContext, refs, effectivePresentation)
        animatePillEntrance(appContext, refs.root, refs.pill, refs.isIsland, decision.slotToken)

        val autoDismiss = Runnable {
            val dismissDecision = stateMachine.onDismissRequested(
                kindFilter = OverlayKind.OTP,
                eventId = effectivePresentation.eventId,
                reason = OverlayExitReason.TIMEOUT,
            )
            if (dismissDecision is DismissDecision.StartExit) {
                startExitAnimation(
                    appContext = appContext,
                    root = refs.root,
                    pill = refs.pill,
                    decision = dismissDecision,
                    initialVelocityY = 0f,
                )
                onAutoDismissTimeout(effectivePresentation.eventId)
            }
        }
        autoDismissRunnable = autoDismiss
        mainHandler.postDelayed(autoDismiss, effectivePresentation.displayDurationMs)

        // If this OTP preempted an already-completed download morph, complete its consumer callback
        // after the OTP slot is live so the completed download does not resurrect later.
        decision.preemptedCompletedDownloadId?.let { completedId ->
            previousTerminalCb?.invoke(completedId)
        }
    }

    private fun showOrUpdateDownloadOnMainThread(
        appContext: Context,
        event: CapsuleEvent,
        presentation: DownloadOverlayPresentation,
        onUserDismissed: (String) -> Unit,
        onTerminalFinished: (String) -> Unit,
        onShowFailed: (String) -> Unit,
    ) {
        if (isDeviceBlockedForOverlay(appContext)) {
            onShowFailed(presentation.eventId)
            return
        }
        val service = if (presentation.surfaceMode == DownloadOverlaySurfaceMode.ACCESSIBILITY_ISLAND) {
            KeepAliveAccessibilityService.activeInstance()
        } else {
            null
        }
        val resolvedMode = when {
            service != null -> DownloadOverlaySurfaceMode.ACCESSIBILITY_ISLAND
            Settings.canDrawOverlays(appContext) -> DownloadOverlaySurfaceMode.APP_OVERLAY_FALLBACK
            else -> {
                onShowFailed(presentation.eventId)
                return
            }
        }
        val hostContext: Context = service ?: appContext
        val windowManager = hostContext.getSystemService(WindowManager::class.java)
        if (windowManager == null) {
            onShowFailed(presentation.eventId)
            return
        }
        val snapshot = captureDisplaySnapshot(hostContext, windowManager)
        if (isDeviceBlockedForOverlay(appContext, hostContext) || snapshot.isLandscapeFullscreen) {
            onShowFailed(presentation.eventId)
            return
        }

        val effectivePresentation = if (resolvedMode == presentation.surfaceMode) {
            presentation
        } else {
            presentation.copy(surfaceMode = resolvedMode)
        }
        val targetIsIsland = resolvedMode == DownloadOverlaySurfaceMode.ACCESSIBILITY_ISLAND
        val targetSkin = UserSettings.resolvedCapsuleSkin(appContext)
        val skinChanged = activeSkin != targetSkin
        val geometryChanged = activeDisplaySnapshot != snapshot
        val isTerminal = effectivePresentation.status != DownloadStatus.ACTIVE

        when (
            val decision = stateMachine.onShowOrUpdateDownload(
                eventId = effectivePresentation.eventId,
                isIsland = targetIsIsland,
                skinChanged = skinChanged,
                geometryChanged = geometryChanged,
                isTerminalStatus = isTerminal,
            )
        ) {
            ShowDownloadDecision.DeferUntilIdle -> {
                pendingDownloadRequest = PendingDownloadRequest(
                    appContextRef = WeakReference(appContext),
                    event = event,
                    presentation = effectivePresentation,
                    onUserDismissed = onUserDismissed,
                    onTerminalFinished = onTerminalFinished,
                    onShowFailed = onShowFailed,
                )
                return
            }

            is ShowDownloadDecision.UpdateInPlace -> {
                val existingRoot = activeRootRef?.get()
                val existingRefs = existingRoot?.downloadRefs
                if (existingRoot != null && existingRefs != null && existingRoot === existingRefs.root) {
                    activeDownloadEvent = event
                    downloadUserDismissedCallback = onUserDismissed
                    downloadTerminalFinishedCallback = onTerminalFinished
                    downloadShowFailedCallback = onShowFailed
                    applyDownloadPresentationToViews(
                        appContext = appContext,
                        refs = existingRefs,
                        presentation = effectivePresentation,
                        animate = !decision.isEventSwap,
                    )
                    handleDownloadTerminalScheduling(existingRoot, effectivePresentation)
                    return
                }
                // Fallback if view ref was unexpectedly gone: tear down and re-attach cleanly.
                stateMachine.onImmediateTeardown(ImmediateTeardownReason.EXPLICIT)
                detachWindowAndTimersOnly()
                val reattach = stateMachine.onShowOrUpdateDownload(
                    eventId = effectivePresentation.eventId,
                    isIsland = targetIsIsland,
                    skinChanged = true,
                    geometryChanged = true,
                    isTerminalStatus = isTerminal,
                ) as? ShowDownloadDecision.AttachNew ?: return
                attachNewDownloadWindow(
                    appContext = appContext,
                    hostContext = hostContext,
                    windowManager = windowManager,
                    snapshot = snapshot,
                    event = event,
                    presentation = effectivePresentation,
                    skin = targetSkin,
                    isIsland = targetIsIsland,
                    slotToken = reattach.slotToken,
                    onUserDismissed = onUserDismissed,
                    onTerminalFinished = onTerminalFinished,
                    onShowFailed = onShowFailed,
                )
            }

            is ShowDownloadDecision.AttachNew -> {
                pendingDownloadRequest = null
                if (decision.mustRemoveExistingWindowImmediately) {
                    detachWindowAndTimersOnly()
                }
                attachNewDownloadWindow(
                    appContext = appContext,
                    hostContext = hostContext,
                    windowManager = windowManager,
                    snapshot = snapshot,
                    event = event,
                    presentation = effectivePresentation,
                    skin = targetSkin,
                    isIsland = targetIsIsland,
                    slotToken = decision.slotToken,
                    onUserDismissed = onUserDismissed,
                    onTerminalFinished = onTerminalFinished,
                    onShowFailed = onShowFailed,
                )
            }
        }
    }

    private fun attachNewDownloadWindow(
        appContext: Context,
        hostContext: Context,
        windowManager: WindowManager,
        snapshot: OverlayDisplaySnapshot,
        event: CapsuleEvent,
        presentation: DownloadOverlayPresentation,
        skin: ResolvedCapsuleSkin,
        isIsland: Boolean,
        slotToken: Long,
        onUserDismissed: (String) -> Unit,
        onTerminalFinished: (String) -> Unit,
        onShowFailed: (String) -> Unit,
    ) {
        OverlayReducedMotion.refresh(appContext)
        val (refs, params) = buildDownloadViewsAndParams(
            appContext = appContext,
            hostContext = hostContext,
            windowManager = windowManager,
            snapshot = snapshot,
            presentation = presentation,
            sourceSmallIcon = event.sourceSmallIcon,
            skin = skin,
            isIsland = isIsland,
        )

        if (isDeviceBlockedForOverlay(appContext, hostContext)) {
            stateMachine.onAttachFailed(slotToken)
            onShowFailed(presentation.eventId)
            return
        }

        val added = runCatching {
            windowManager.addView(refs.root, params)
            true
        }.getOrDefault(false)
        if (!added) {
            stateMachine.onAttachFailed(slotToken)
            onShowFailed(presentation.eventId)
            return
        }

        refs.root.downloadRefs = refs
        refs.root.otpRefs = null
        activeRootRef = WeakReference(refs.root)
        activeWindowManager = windowManager
        activeLayoutParams = params
        activeDisplaySnapshot = snapshot
        activeSkin = skin
        activeHostContextRef = WeakReference(hostContext)
        activeDownloadEvent = event
        activeDownloadPresentation = presentation
        downloadCurrentBadgeColor = 0
        downloadCurrentStrokeColor = 0
        downloadUserDismissedCallback = onUserDismissed
        downloadTerminalFinishedCallback = onTerminalFinished
        downloadShowFailedCallback = onShowFailed

        registerLifecycleGuards(appContext, hostContext)
        if (isDeviceBlockedForOverlay(appContext, hostContext)) {
            performImmediateTeardownOnMainThread(ImmediateTeardownReason.SCREEN_OFF)
            return
        }
        applyDownloadPresentationToViews(appContext, refs, presentation, animate = false)
        bindDownloadInteractions(appContext, refs)
        animatePillEntrance(appContext, refs.root, refs.pill, refs.isIsland, slotToken)
        handleDownloadTerminalScheduling(refs.root, presentation)
    }

    private fun dismissOnMainThread(
        kindFilter: OverlayKind?,
        eventId: String?,
        reason: OverlayExitReason,
    ) {
        if (pendingDownloadRequest != null &&
            (kindFilter == null || kindFilter == OverlayKind.DOWNLOAD) &&
            (eventId == null || eventId == pendingDownloadRequest?.presentation?.eventId)
        ) {
            pendingDownloadRequest = null
        }

        val decision = stateMachine.onDismissRequested(kindFilter, eventId, reason)
        if (decision !is DismissDecision.StartExit) return
        val root = activeRootRef?.get() ?: run {
            stateMachine.onExitAnimationSettled(decision.slotToken)
            detachWindowAndTimersOnly()
            return
        }
        val pill = root.getChildAt(0) ?: root
        startExitAnimation(
            appContext = root.context.applicationContext,
            root = root,
            pill = pill,
            decision = decision,
            initialVelocityY = 0f,
        )
    }

    private fun performImmediateTeardownOnMainThread(reason: ImmediateTeardownReason): String? {
        val otpAutoCb = otpAutoDismissCallback
        val otpFailCb = otpShowFailedCallback
        val dlDismissCb = downloadUserDismissedCallback
        val dlFailCb = downloadShowFailedCallback
        val parkedDownload = pendingDownloadRequest
        pendingDownloadRequest = null

        val decision = stateMachine.onImmediateTeardown(reason)
        if (decision.shouldRemoveWindow) {
            detachWindowAndTimersOnly()
        } else {
            cancelTimersAndAnimators()
            unregisterLifecycleGuards()
        }

        decision.activeFallbackEventId?.let { fallbackId ->
            when (decision.activeKind) {
                OverlayKind.OTP -> {
                    if (reason == ImmediateTeardownReason.SCREEN_OFF) {
                        otpAutoCb?.invoke(fallbackId)
                    } else {
                        otpFailCb?.invoke(fallbackId)
                    }
                }
                OverlayKind.DOWNLOAD -> {
                    if (reason == ImmediateTeardownReason.SCREEN_OFF) {
                        dlDismissCb?.invoke(fallbackId)
                    } else {
                        dlFailCb?.invoke(fallbackId)
                    }
                }
                null -> Unit
            }
        }
        decision.pendingDownloadFallbackEventId?.let { pendingId ->
            parkedDownload?.onShowFailed?.invoke(pendingId)
        }
        return decision.activeFallbackEventId ?: decision.pendingDownloadFallbackEventId
    }

    private fun detachWindowAndTimersOnly() {
        cancelTimersAndAnimators()
        unregisterLifecycleGuards()

        val root = activeRootRef?.get()
        val wm = activeWindowManager ?: root?.context?.getSystemService(WindowManager::class.java)

        activeRootRef = null
        activeWindowManager = null
        activeLayoutParams = null
        activeDisplaySnapshot = null
        activeSkin = null
        activeHostContextRef = null

        activeOtpPresentation = null
        activeOtpIcon = null
        otpAutoDismissCallback = null
        otpShowFailedCallback = null

        activeDownloadEvent = null
        activeDownloadPresentation = null
        downloadCurrentBadgeColor = 0
        downloadCurrentStrokeColor = 0
        downloadUserDismissedCallback = null
        downloadTerminalFinishedCallback = null
        downloadShowFailedCallback = null

        if (root != null) {
            root.otpRefs = null
            root.downloadRefs = null
            (root.getChildAt(0) ?: root).cancelSprings()
            if (wm != null) {
                runCatching { wm.removeViewImmediate(root) }
            }
        }
    }

    private fun cancelTimersAndAnimators() {
        autoDismissRunnable?.let(mainHandler::removeCallbacks)
        autoDismissRunnable = null
        morphRemoveRunnable?.let(mainHandler::removeCallbacks)
        morphRemoveRunnable = null
        terminalDismissRunnable?.let(mainHandler::removeCallbacks)
        terminalDismissRunnable = null
        badgeColorAnimator?.cancel()
        badgeColorAnimator = null
        strokeColorAnimator?.cancel()
        strokeColorAnimator = null
    }

    private fun registerLifecycleGuards(appContext: Context, hostContext: Context) {
        if (screenOffReceiver == null) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    val keyguardLocked = appContext
                        .getSystemService(KeyguardManager::class.java)
                        ?.isKeyguardLocked
                        ?: true
                    val isInteractive = appContext
                        .getSystemService(PowerManager::class.java)
                        ?.isInteractive
                        ?: false
                    if (
                        OverlayLifecycleGuard.shouldTeardownForLifecycleBroadcast(
                            action = intent.action,
                            isKeyguardLocked = keyguardLocked,
                            isInteractive = isInteractive,
                        )
                    ) {
                        performImmediateTeardownOnMainThread(ImmediateTeardownReason.SCREEN_OFF)
                    }
                }
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_DREAMING_STARTED)
                addAction(Intent.ACTION_USER_BACKGROUND)
                addAction(Intent.ACTION_SCREEN_ON)
            }
            val registered = runCatching {
                appContext.registerReceiver(
                    receiver,
                    filter,
                    Context.RECEIVER_NOT_EXPORTED,
                )
                true
            }.getOrDefault(false)
            if (registered) {
                screenOffReceiver = receiver
                screenOffAppContextRef = WeakReference(appContext)
            }
        }

        if (displayListener == null) {
            val dm = hostContext.getSystemService(DisplayManager::class.java)
                ?: appContext.getSystemService(DisplayManager::class.java)
            if (dm != null) {
                val listener = object : DisplayManager.DisplayListener {
                    override fun onDisplayAdded(displayId: Int) = Unit
                    override fun onDisplayRemoved(displayId: Int) = Unit
                    override fun onDisplayChanged(displayId: Int) {
                        handleDisplayOrConfigChange()
                    }
                }
                runCatching {
                    dm.registerDisplayListener(listener, mainHandler)
                    displayManager = dm
                    displayListener = listener
                }
            }
        }
    }

    private fun unregisterLifecycleGuards() {
        screenOffReceiver?.let { receiver ->
            val ctx = screenOffAppContextRef?.get()
            screenOffReceiver = null
            screenOffAppContextRef = null
            if (ctx != null) {
                runCatching { ctx.unregisterReceiver(receiver) }
            }
        }
        displayListener?.let { listener ->
            val dm = displayManager
            displayListener = null
            displayManager = null
            if (dm != null) {
                runCatching { dm.unregisterDisplayListener(listener) }
            }
        }
    }

    private fun handleDisplayOrConfigChange() {
        if (stateMachine.state == OverlayHostState.IDLE) {
            return
        }
        val root = activeRootRef?.get()
        val hostContext = activeHostContextRef?.get() ?: root?.context
        val appContext = hostContext?.applicationContext ?: screenOffAppContextRef?.get()
        if (appContext != null && isDeviceBlockedForOverlay(appContext, hostContext)) {
            performImmediateTeardownOnMainThread(ImmediateTeardownReason.SCREEN_OFF)
            return
        }
        if (stateMachine.state == OverlayHostState.EXITING) {
            return
        }
        if (root == null || hostContext == null || appContext == null) return
        val wm = activeWindowManager ?: hostContext.getSystemService(WindowManager::class.java) ?: return

        OverlayReducedMotion.refresh(appContext)
        val nextSnapshot = captureDisplaySnapshot(hostContext, wm)
        if (nextSnapshot.isLandscapeFullscreen) {
            performImmediateTeardownOnMainThread(ImmediateTeardownReason.LANDSCAPE_FULLSCREEN)
            return
        }
        if (nextSnapshot == activeDisplaySnapshot) return
        activeDisplaySnapshot = nextSnapshot

        val isIsland = stateMachine.activeIsIsland
        val skin = activeSkin ?: UserSettings.resolvedCapsuleSkin(appContext)
        when (stateMachine.activeKind) {
            OverlayKind.OTP -> {
                val presentation = activeOtpPresentation ?: return
                val (newRefs, newParams) = buildOtpViewsAndParams(
                    appContext = appContext,
                    hostContext = hostContext,
                    windowManager = wm,
                    snapshot = nextSnapshot,
                    presentation = presentation,
                    sourceSmallIcon = activeOtpIcon,
                    skin = skin,
                    isIsland = isIsland,
                    reuseRoot = root,
                )
                root.otpRefs = newRefs
                activeLayoutParams = newParams
                if (stateMachine.isConfirmingCopy) {
                    applyOtpCopiedVisuals(appContext, newRefs, presentation, animate = false)
                } else {
                    bindOtpInteractions(appContext, newRefs, presentation)
                }
                runCatching { wm.updateViewLayout(root, newParams) }
            }

            OverlayKind.DOWNLOAD -> {
                val presentation = activeDownloadPresentation ?: return
                val event = activeDownloadEvent
                val (newRefs, newParams) = buildDownloadViewsAndParams(
                    appContext = appContext,
                    hostContext = hostContext,
                    windowManager = wm,
                    snapshot = nextSnapshot,
                    presentation = presentation,
                    sourceSmallIcon = event?.sourceSmallIcon,
                    skin = skin,
                    isIsland = isIsland,
                    reuseRoot = root,
                )
                root.downloadRefs = newRefs
                activeLayoutParams = newParams
                downloadCurrentBadgeColor = 0
                downloadCurrentStrokeColor = 0
                applyDownloadPresentationToViews(appContext, newRefs, presentation, animate = false)
                bindDownloadInteractions(appContext, newRefs)
                runCatching { wm.updateViewLayout(root, newParams) }
            }

            null -> Unit
        }
    }

    private fun animatePillEntrance(
        appContext: Context,
        root: OverlayRootLayout,
        pill: View,
        isIsland: Boolean,
        slotToken: Long,
    ) {
        if (OverlayReducedMotion.isReducedMotion(appContext)) {
            pill.visibility = View.VISIBLE
            pill.alpha = 1f
            pill.scaleX = 1f
            pill.scaleY = 1f
            pill.translationY = 0f
            return
        }
        pill.visibility = View.INVISIBLE
        pill.post {
            if (activeRootRef?.get() !== root || stateMachine.generation != slotToken) return@post
            pill.pivotX = pill.width / 2f
            pill.pivotY = pill.height / 2f
            pill.alpha = 0f
            pill.scaleX = 0.9f
            pill.scaleY = 0.9f
            if (isIsland) {
                pill.visibility = View.VISIBLE
                pill.animateSprings(
                    ViewSpringTarget(ViewSpringProperty.ALPHA, 1f, Motion.SmoothConfig),
                    ViewSpringTarget(ViewSpringProperty.SCALE_X, 1f, Motion.BouncyConfig),
                    ViewSpringTarget(ViewSpringProperty.SCALE_Y, 1f, Motion.BouncyConfig),
                )
            } else {
                pill.translationY = -dp(appContext, 12f).toFloat()
                pill.visibility = View.VISIBLE
                pill.animateSprings(
                    ViewSpringTarget(ViewSpringProperty.TRANSLATION_Y, 0f, Motion.SmoothConfig),
                    ViewSpringTarget(ViewSpringProperty.ALPHA, 1f, Motion.SmoothConfig),
                    ViewSpringTarget(ViewSpringProperty.SCALE_X, 1f, Motion.BouncyConfig),
                    ViewSpringTarget(ViewSpringProperty.SCALE_Y, 1f, Motion.BouncyConfig),
                )
            }
        }
    }

    private fun startExitAnimation(
        appContext: Context,
        root: OverlayRootLayout,
        pill: View,
        decision: DismissDecision.StartExit,
        initialVelocityY: Float,
        onAfterRemoved: (() -> Unit)? = null,
    ) {
        cancelTimersAndAnimators()

        // Make window non-touchable immediately while exiting so touches pass through underneath.
        val params = activeLayoutParams
        val wm = activeWindowManager
        if (params != null && wm != null) {
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            runCatching { wm.updateViewLayout(root, params) }
        }

        val finishExit = {
            val settled = stateMachine.onExitAnimationSettled(decision.slotToken)
            if (settled.shouldRemoveWindow) {
                val parked = pendingDownloadRequest
                pendingDownloadRequest = null
                detachWindowAndTimersOnly()
                onAfterRemoved?.invoke()
                if (settled.promotePendingDownload && parked != null) {
                    val parkedAppContext = parked.appContextRef.get()
                    if (parkedAppContext != null) {
                        showOrUpdateDownloadOnMainThread(
                            appContext = parkedAppContext,
                            event = parked.event,
                            presentation = parked.presentation,
                            onUserDismissed = parked.onUserDismissed,
                            onTerminalFinished = parked.onTerminalFinished,
                            onShowFailed = parked.onShowFailed,
                        )
                    } else {
                        parked.onShowFailed(parked.presentation.eventId)
                    }
                }
            }
        }

        if (OverlayReducedMotion.isReducedMotion(appContext)) {
            finishExit()
            return
        }

        when {
            decision.reason == OverlayExitReason.SWIPE_FLING -> {
                pill.animateSprings(
                    ViewSpringTarget(
                        property = ViewSpringProperty.TRANSLATION_Y,
                        targetValue = -dp(appContext, 40f).toFloat(),
                        config = Motion.SmoothConfig,
                        initialVelocity = initialVelocityY.coerceAtMost(0f),
                    ),
                    ViewSpringTarget(ViewSpringProperty.ALPHA, 0f, Motion.SnappyConfig),
                    onEnd = finishExit,
                )
            }
            decision.isIsland -> {
                pill.pivotX = pill.width / 2f
                pill.pivotY = pill.height / 2f
                pill.animateSprings(
                    ViewSpringTarget(ViewSpringProperty.ALPHA, 0f, Motion.SnappyConfig),
                    ViewSpringTarget(ViewSpringProperty.SCALE_X, 0.86f, Motion.SmoothConfig),
                    ViewSpringTarget(ViewSpringProperty.SCALE_Y, 0.94f, Motion.SmoothConfig),
                    onEnd = finishExit,
                )
            }
            else -> {
                pill.pivotX = pill.width / 2f
                pill.pivotY = pill.height / 2f
                pill.animateSprings(
                    ViewSpringTarget(
                        property = ViewSpringProperty.TRANSLATION_Y,
                        targetValue = -dp(appContext, 12f).toFloat(),
                        config = Motion.SmoothConfig,
                    ),
                    ViewSpringTarget(ViewSpringProperty.ALPHA, 0f, Motion.SnappyConfig),
                    ViewSpringTarget(ViewSpringProperty.SCALE_X, 0.92f, Motion.SmoothConfig),
                    ViewSpringTarget(ViewSpringProperty.SCALE_Y, 0.92f, Motion.SmoothConfig),
                    onEnd = finishExit,
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Shared swipe-up / press-scale touch gesture driver
    // -------------------------------------------------------------------------

    private fun attachPillTouchHandler(
        appContext: Context,
        pill: OverlayPillLayout,
        canAcceptTouch: () -> Boolean,
        onTapHandled: (rawX: Float, rawY: Float) -> Boolean,
        onSwipeDismiss: (velocityY: Float) -> Unit,
    ) {
        val touchSlop = ViewConfiguration.get(appContext).scaledTouchSlop.toFloat()
        val swipeThresholdPx = dp(appContext, 24f).toFloat()
        val dismissFlingVelocityPx = dp(appContext, 420f).toFloat()
        var downRawY = 0f
        var downRawX = 0f
        var dragging = false
        var velocityTracker: VelocityTracker? = null

        fun recordRawMovement(event: MotionEvent) {
            val tracker = velocityTracker ?: return
            val rawCopy = MotionEvent.obtain(event)
            rawCopy.setLocation(event.rawX, event.rawY)
            tracker.addMovement(rawCopy)
            rawCopy.recycle()
        }

        fun restoreSpring(view: View, velocityY: Float) {
            if (OverlayReducedMotion.isReducedMotion(appContext)) {
                view.translationY = 0f
                view.alpha = 1f
                view.scaleX = 1f
                view.scaleY = 1f
                return
            }
            view.animateSprings(
                ViewSpringTarget(
                    property = ViewSpringProperty.TRANSLATION_Y,
                    targetValue = 0f,
                    config = Motion.SmoothConfig,
                    initialVelocity = velocityY,
                ),
                ViewSpringTarget(ViewSpringProperty.ALPHA, 1f, Motion.SmoothConfig),
                ViewSpringTarget(ViewSpringProperty.SCALE_X, 1f, Motion.SnappyConfig),
                ViewSpringTarget(ViewSpringProperty.SCALE_Y, 1f, Motion.SnappyConfig),
            )
        }

        pill.setOnTouchListener { view, event ->
            if (!canAcceptTouch()) return@setOnTouchListener false
            val reducedMotion = OverlayReducedMotion.isReducedMotion(appContext)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (event.x < 0f || event.y < 0f || event.x > view.width || event.y > view.height) {
                        return@setOnTouchListener false
                    }
                    downRawX = event.rawX
                    downRawY = event.rawY
                    dragging = false
                    velocityTracker?.recycle()
                    velocityTracker = VelocityTracker.obtain()
                    recordRawMovement(event)
                    view.isPressed = true
                    if (!reducedMotion) {
                        view.pivotX = view.width / 2f
                        view.pivotY = view.height / 2f
                        view.animateSprings(
                            ViewSpringTarget(ViewSpringProperty.SCALE_X, Motion.PRESSED_SCALE, Motion.SnappyConfig),
                            ViewSpringTarget(ViewSpringProperty.SCALE_Y, Motion.PRESSED_SCALE, Motion.SnappyConfig),
                        )
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    recordRawMovement(event)
                    val deltaY = event.rawY - downRawY
                    val deltaX = event.rawX - downRawX
                    if (!dragging && (abs(deltaY) > touchSlop || abs(deltaX) > touchSlop)) {
                        dragging = true
                        view.isPressed = false
                        view.cancelSprings()
                        if (!reducedMotion) {
                            view.animateSprings(
                                ViewSpringTarget(ViewSpringProperty.SCALE_X, 1f, Motion.SnappyConfig),
                                ViewSpringTarget(ViewSpringProperty.SCALE_Y, 1f, Motion.SnappyConfig),
                            )
                        } else {
                            view.scaleX = 1f
                            view.scaleY = 1f
                        }
                    }
                    if (dragging) {
                        view.translationY = deltaY.coerceAtMost(0f)
                        view.alpha = 1f - (abs(view.translationY) / (swipeThresholdPx * 2.5f)).coerceIn(0f, 0.45f)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    recordRawMovement(event)
                    velocityTracker?.computeCurrentVelocity(1000)
                    val velocityY = velocityTracker?.yVelocity ?: 0f
                    velocityTracker?.recycle()
                    velocityTracker = null
                    view.isPressed = false
                    if (!dragging) {
                        if (!onTapHandled(event.rawX, event.rawY)) {
                            view.performClick()
                        }
                    } else if (view.translationY < -swipeThresholdPx || velocityY < -dismissFlingVelocityPx) {
                        onSwipeDismiss(velocityY)
                    } else {
                        restoreSpring(view, velocityY)
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    velocityTracker?.computeCurrentVelocity(1000)
                    val velocityY = velocityTracker?.yVelocity ?: 0f
                    velocityTracker?.recycle()
                    velocityTracker = null
                    view.isPressed = false
                    restoreSpring(view, velocityY)
                    true
                }
                else -> false
            }
        }
    }

    // -------------------------------------------------------------------------
    // OTP interactions & copy-confirmation morph
    // -------------------------------------------------------------------------

    private fun bindOtpInteractions(
        appContext: Context,
        refs: OtpPillRefs,
        presentation: OtpOverlayPresentation,
    ) {
        refs.pill.setOnClickListener {
            handleOtpTapCopy(appContext, refs, presentation)
        }
        attachPillTouchHandler(
            appContext = appContext,
            pill = refs.pill,
            canAcceptTouch = {
                stateMachine.state == OverlayHostState.ACTIVE &&
                    stateMachine.activeKind == OverlayKind.OTP &&
                    !stateMachine.isConfirmingCopy
            },
            onTapHandled = { _, _ -> false },
            onSwipeDismiss = { velocityY ->
                // Transition to EXITING(SWIPE_FLING) BEFORE calling CapsuleCoordinator.consume()
                // so the coordinator's async dismiss(eventId) cannot overwrite the fling spring.
                val decision = stateMachine.onDismissRequested(
                    kindFilter = OverlayKind.OTP,
                    eventId = presentation.eventId,
                    reason = OverlayExitReason.SWIPE_FLING,
                )
                if (decision is DismissDecision.StartExit) {
                    startExitAnimation(
                        appContext = appContext,
                        root = refs.root,
                        pill = refs.pill,
                        decision = decision,
                        initialVelocityY = velocityY,
                    )
                    CapsuleCoordinator.consume(appContext, presentation.eventId)
                }
            },
        )
    }

    private fun handleOtpTapCopy(
        appContext: Context,
        refs: OtpPillRefs,
        presentation: OtpOverlayPresentation,
    ) {
        if (!stateMachine.onOtpCopyConfirmStart()) return
        autoDismissRunnable?.let(mainHandler::removeCallbacks)
        autoDismissRunnable = null

        refs.pill.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        OtpClipboardHelper.copyOtp(appContext, presentation.otp)
        CapsuleCoordinator.consume(appContext, presentation.eventId)

        applyOtpCopiedVisuals(appContext, refs, presentation, animate = true)

        val finishMorph = Runnable {
            val decision = stateMachine.onDismissRequested(
                kindFilter = OverlayKind.OTP,
                eventId = null,
                reason = OverlayExitReason.MORPH_FINISHED,
            )
            if (decision is DismissDecision.StartExit) {
                startExitAnimation(
                    appContext = appContext,
                    root = refs.root,
                    pill = refs.pill,
                    decision = decision,
                    initialVelocityY = 0f,
                )
            }
        }
        morphRemoveRunnable = finishMorph
        mainHandler.postDelayed(finishMorph, COPY_CONFIRM_HOLD_MS)
    }

    private fun applyOtpCopiedVisuals(
        appContext: Context,
        refs: OtpPillRefs,
        presentation: OtpOverlayPresentation,
        animate: Boolean,
    ) {
        val tokens = refs.tokens
        if (animate) {
            badgeColorAnimator = animateColorArgb(
                context = appContext,
                fromColor = tokens.badgeColor,
                toColor = tokens.copiedBadgeColor,
                previous = badgeColorAnimator,
            ) { color ->
                refs.badgeBackground.setColor(color)
            }
        } else {
            refs.badgeBackground.setColor(tokens.copiedBadgeColor)
        }
        val checkDrawable = appContext.getDrawable(R.drawable.ic_check)?.mutate()?.apply {
            setTint(tokens.copiedBadgeGlyphTint)
        }
        refs.badgeIcon.setImageDrawable(checkDrawable)
        refs.copyContainer.visibility = View.GONE

        if (refs.isIsland) {
            refs.sourceView.visibility = View.VISIBLE
            refs.sourceView.text = appContext.getString(R.string.overlay_otp_copied_short)
            refs.sourceView.setTextColor(tokens.copiedTextColor)
            refs.otpView.text = if (presentation.showCodeDirectly && !presentation.maskClipboardPreview) {
                presentation.otp
            } else {
                appContext.getString(R.string.overlay_otp_copied_label)
            }
            refs.otpView.setTextColor(tokens.copiedTextColor)
            remeasureOtpIslandWings(refs)
        } else {
            refs.sourceView.visibility = View.GONE
            refs.otpView.text = presentation.copiedLabel(appContext.activeLocale())
            refs.otpView.setTextColor(tokens.copiedTextColor)
            refs.otpView.setTextSize(
                TypedValue.COMPLEX_UNIT_DIP,
                14f * DynamicIslandGeometry.clampOverlayFontScale(appContext.resources.configuration.fontScale),
            )
            refs.otpView.letterSpacing = 0.02f
        }

        refs.pill.contentDescription = OverlayAccessibilityFormatter.formatOtpCopied(
            presentation = presentation,
            locale = appContext.activeLocale(),
        )

        if (animate && !OverlayReducedMotion.isReducedMotion(appContext)) {
            refs.pill.pivotX = refs.pill.width / 2f
            refs.pill.pivotY = refs.pill.height / 2f
            refs.pill.animateSprings(
                ViewSpringTarget(
                    property = ViewSpringProperty.SCALE_X,
                    targetValue = 1f,
                    config = Motion.BouncyConfig,
                    initialVelocity = 0.3f,
                ),
                ViewSpringTarget(
                    property = ViewSpringProperty.SCALE_Y,
                    targetValue = 1f,
                    config = Motion.BouncyConfig,
                    initialVelocity = 0.3f,
                ),
            )
        } else {
            refs.pill.scaleX = 1f
            refs.pill.scaleY = 1f
        }
    }

    private fun remeasureOtpIslandWings(refs: OtpPillRefs) {
        val spec = refs.spec ?: return
        if (!spec.hasCenteredHole) return
        val leftWing = refs.leftWing ?: return
        val rightWing = refs.rightWing ?: return

        (leftWing.layoutParams as? LinearLayout.LayoutParams)?.width = LinearLayout.LayoutParams.WRAP_CONTENT
        (rightWing.layoutParams as? LinearLayout.LayoutParams)?.width = LinearLayout.LayoutParams.WRAP_CONTENT
        val widthSpec = View.MeasureSpec.makeMeasureSpec(spec.maxWingWidthPx, View.MeasureSpec.AT_MOST)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(spec.islandHeightPx, View.MeasureSpec.AT_MOST)
        leftWing.measure(widthSpec, heightSpec)
        rightWing.measure(widthSpec, heightSpec)
        val newWingWidth = DynamicIslandGeometry.computeSymmetricWingWidth(
            leftMeasuredPx = leftWing.measuredWidth,
            rightMeasuredPx = rightWing.measuredWidth,
            maxWingWidthPx = spec.maxWingWidthPx,
        )
        (leftWing.layoutParams as? LinearLayout.LayoutParams)?.width = newWingWidth
        (rightWing.layoutParams as? LinearLayout.LayoutParams)?.width = newWingWidth
        refs.pill.requestLayout()
        refs.root.requestLayout()
    }

    // -------------------------------------------------------------------------
    // Download interactions, terminal scheduling & view binding
    // -------------------------------------------------------------------------

    private fun handleDownloadTerminalScheduling(
        root: OverlayRootLayout,
        presentation: DownloadOverlayPresentation,
    ) {
        when (presentation.status) {
            DownloadStatus.ACTIVE -> {
                terminalDismissRunnable?.let(mainHandler::removeCallbacks)
                terminalDismissRunnable = null
            }
            DownloadStatus.COMPLETED -> scheduleDownloadTerminalDismiss(root, presentation.eventId, COMPLETED_HOLD_MS)
            DownloadStatus.FAILED -> scheduleDownloadTerminalDismiss(root, presentation.eventId, FAILED_HOLD_MS)
        }
    }

    private fun scheduleDownloadTerminalDismiss(
        root: OverlayRootLayout,
        eventId: String,
        delayMs: Long,
    ) {
        terminalDismissRunnable?.let(mainHandler::removeCallbacks)
        val runnable = Runnable {
            if (activeRootRef?.get() === root &&
                stateMachine.activeKind == OverlayKind.DOWNLOAD &&
                stateMachine.activeEventId == eventId
            ) {
                val finishedCb = downloadTerminalFinishedCallback
                val decision = stateMachine.onDismissRequested(
                    kindFilter = OverlayKind.DOWNLOAD,
                    eventId = eventId,
                    reason = OverlayExitReason.MORPH_FINISHED,
                )
                if (decision is DismissDecision.StartExit) {
                    val pill = root.getChildAt(0) ?: root
                    startExitAnimation(
                        appContext = root.context.applicationContext,
                        root = root,
                        pill = pill,
                        decision = decision,
                        initialVelocityY = 0f,
                        onAfterRemoved = { finishedCb?.invoke(eventId) },
                    )
                }
            }
        }
        terminalDismissRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun bindDownloadInteractions(
        appContext: Context,
        refs: DownloadPillRefs,
    ) {
        val ringHitPaddingPx = dp(appContext, 8f)
        val ringRect = Rect()

        fun isInsideRing(rawX: Float, rawY: Float): Boolean {
            if (!refs.ringView.isShown) return false
            val loc = IntArray(2)
            refs.ringView.getLocationOnScreen(loc)
            ringRect.set(
                loc[0] - ringHitPaddingPx,
                loc[1] - ringHitPaddingPx,
                loc[0] + refs.ringView.width + ringHitPaddingPx,
                loc[1] + refs.ringView.height + ringHitPaddingPx,
            )
            return ringRect.contains(rawX.roundToInt(), rawY.roundToInt())
        }

        refs.pill.setOnClickListener {
            val currentPres = activeDownloadPresentation ?: return@setOnClickListener
            handleOpenSourceApp(appContext, currentPres)
        }

        attachPillTouchHandler(
            appContext = appContext,
            pill = refs.pill,
            canAcceptTouch = {
                (stateMachine.state == OverlayHostState.ACTIVE ||
                    stateMachine.state == OverlayHostState.MORPHING) &&
                    stateMachine.activeKind == OverlayKind.DOWNLOAD
            },
            onTapHandled = { rawX, rawY ->
                val currentPres = activeDownloadPresentation ?: return@attachPillTouchHandler true
                if (!OverlayReducedMotion.isReducedMotion(appContext)) {
                    refs.pill.animateSprings(
                        ViewSpringTarget(ViewSpringProperty.SCALE_X, 1f, Motion.SnappyConfig),
                        ViewSpringTarget(ViewSpringProperty.SCALE_Y, 1f, Motion.SnappyConfig),
                    )
                } else {
                    refs.pill.scaleX = 1f
                    refs.pill.scaleY = 1f
                }
                if (currentPres.canToggleRingMode && isInsideRing(rawX, rawY)) {
                    handleDownloadRingModeToggle(appContext, refs)
                    true
                } else {
                    false
                }
            },
            onSwipeDismiss = { velocityY ->
                val currentPres = activeDownloadPresentation
                val dismissedEventId = currentPres?.eventId
                val dismissedSessionId = currentPres?.sessionId ?: 0L
                val dismissedCb = downloadUserDismissedCallback
                if (dismissedEventId != null) {
                    mutedDownloadEventIds.add(muteKey(dismissedEventId, dismissedSessionId))
                }
                val decision = stateMachine.onDismissRequested(
                    kindFilter = OverlayKind.DOWNLOAD,
                    eventId = dismissedEventId,
                    reason = OverlayExitReason.SWIPE_FLING,
                )
                if (decision is DismissDecision.StartExit) {
                    startExitAnimation(
                        appContext = appContext,
                        root = refs.root,
                        pill = refs.pill,
                        decision = decision,
                        initialVelocityY = velocityY,
                    )
                    if (dismissedEventId != null) {
                        dismissedCb?.invoke(dismissedEventId)
                    }
                }
            },
        )
    }

    private fun handleDownloadRingModeToggle(appContext: Context, refs: DownloadPillRefs) {
        val currentMode = UserSettings.downloadRingMode(appContext)
        val nextMode = if (currentMode == DownloadRingMode.PERCENT) {
            DownloadRingMode.SIZE
        } else {
            DownloadRingMode.PERCENT
        }
        UserSettings.setDownloadRingMode(appContext, nextMode)
        refs.pill.performTickHaptic()
        val event = activeDownloadEvent ?: return
        val refreshed = DownloadOverlayPolicy.evaluate(
            event = event,
            downloadCapsuleEnabled = true,
            canDrawOverlays = true,
            hasAccessibilityOverlay = refs.isIsland,
            isKeyguardLocked = false,
            isInteractive = true,
            isMutedForEvent = false,
            ringMode = nextMode,
            locale = appContext.activeLocale(),
        ) ?: return
        applyDownloadPresentationToViews(appContext, refs, refreshed, animate = true)
    }

    private fun handleOpenSourceApp(
        appContext: Context,
        presentation: DownloadOverlayPresentation,
    ) {
        val openIntent = presentation.openIntent
        if (openIntent != null) {
            val trampoline = Intent(appContext, OpenOriginalActivity::class.java)
                .setAction(OpenOriginalActivity.ACTION_OPEN_ORIGINAL)
                .putExtra(OpenOriginalActivity.EXTRA_ORIGINAL_INTENT, openIntent)
                .putExtra(OpenOriginalActivity.EXTRA_SOURCE_PACKAGE, presentation.sourcePackage)
                .putExtra(OpenOriginalActivity.EXTRA_EVENT_ID, presentation.eventId)
                .putExtra(
                    OpenOriginalActivity.EXTRA_CONSUME_ON_OPEN,
                    presentation.status != DownloadStatus.ACTIVE,
                )
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { appContext.startActivity(trampoline) }
            return
        }
        val launch = appContext.packageManager.getLaunchIntentForPackage(presentation.sourcePackage)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (launch != null) {
            runCatching { appContext.startActivity(launch) }
        }
    }

    private fun applyDownloadPresentationToViews(
        appContext: Context,
        refs: DownloadPillRefs,
        presentation: DownloadOverlayPresentation,
        animate: Boolean,
    ) {
        activeDownloadPresentation = presentation
        val sourceEvent = activeDownloadEvent
        val skin = activeSkin ?: UserSettings.resolvedCapsuleSkin(appContext)
        val visualStyle = AppVisualStyleResolver.resolve(
            context = appContext,
            packageName = sourceEvent?.sourcePackage,
            fallbackSeedColor = presentation.accentColor,
        )
        val dynamicPalette = visualStyle.palette
        val hasFullColorIcon = visualStyle.appIconBitmap != null
        val tokens = OverlaySkinPalette.forDownload(
            context = appContext,
            skin = skin,
            isIsland = refs.isIsland,
            status = presentation.status,
            hasFullColorIcon = hasFullColorIcon,
            dynamicPalette = dynamicPalette,
            presentationAccentColor = presentation.accentColor,
        )

        bindDownloadIconToRefs(
            appContext = appContext,
            refs = refs,
            visualStyle = visualStyle,
            skin = skin,
            tokens = tokens,
            sourcePackage = sourceEvent?.sourcePackage,
            sourceSmallIcon = sourceEvent?.sourceSmallIcon,
            fallbackAccent = presentation.accentColor,
        )

        val usesStroke = tokens.badgeStrokeWidthDp > 0f
        val nextBadgeColor = if (usesStroke) tokens.badgeStrokeColor else tokens.badgeFillColor
        val badgeStrokePx = if (usesStroke) dp(appContext, tokens.badgeStrokeWidthDp) else 0

        if (downloadCurrentBadgeColor != nextBadgeColor) {
            badgeColorAnimator = animateColorArgb(
                context = appContext,
                fromColor = downloadCurrentBadgeColor.takeIf { it != 0 } ?: nextBadgeColor,
                toColor = nextBadgeColor,
                previous = badgeColorAnimator,
            ) { color ->
                if (usesStroke) {
                    refs.badgeBackground.setColor(tokens.badgeFillColor)
                    refs.badgeBackground.setStroke(badgeStrokePx, color)
                } else {
                    refs.badgeBackground.setStroke(0, Color.TRANSPARENT)
                    refs.badgeBackground.setColor(color)
                }
            }
            downloadCurrentBadgeColor = nextBadgeColor
        } else if (usesStroke) {
            refs.badgeBackground.setColor(tokens.badgeFillColor)
            refs.badgeBackground.setStroke(badgeStrokePx, nextBadgeColor)
        } else {
            refs.badgeBackground.setStroke(0, Color.TRANSPARENT)
            refs.badgeBackground.setColor(nextBadgeColor)
        }

        val nextStrokeColor = tokens.pillStrokeColor
        val pillStrokePx = dp(appContext, tokens.pillStrokeWidthDp)
        if (downloadCurrentStrokeColor != nextStrokeColor) {
            strokeColorAnimator = animateColorArgb(
                context = appContext,
                fromColor = downloadCurrentStrokeColor.takeIf { it != 0 } ?: nextStrokeColor,
                toColor = nextStrokeColor,
                previous = strokeColorAnimator,
            ) { color ->
                refs.pillShape.setStroke(pillStrokePx, color)
            }
            downloadCurrentStrokeColor = nextStrokeColor
        } else {
            refs.pillShape.setStroke(pillStrokePx, nextStrokeColor)
        }

        val appTitle = presentation.sourceLabel?.takeIf { it.isNotBlank() }
            ?: appContext.getString(R.string.overlay_dl_default_title)
        refs.ringView.setVisualStyle(tokens.ringStyle)
        refs.ringView.configurePalette(
            trackColor = tokens.ringTrackColor,
            primaryColor = tokens.ringPrimaryColor,
            secondaryColor = tokens.ringSecondaryColor,
            highlightColor = tokens.ringHighlightColor,
            labelColor = tokens.ringLabelColor,
            successColor = tokens.ringSuccessColor,
            failureColor = tokens.ringFailureColor,
        )
        if (refs.isIsland) {
            refs.appLabelView?.text = appTitle
            refs.appLabelView?.setTextColor(tokens.titleColor)
            refs.etaView.text = presentation.etaLabel
            refs.etaView.setTextColor(tokens.etaColor)

            val rightText = when (presentation.status) {
                DownloadStatus.COMPLETED -> appContext.getString(R.string.overlay_dl_saved)
                DownloadStatus.FAILED -> appContext.getString(R.string.overlay_dl_failed)
                DownloadStatus.ACTIVE -> presentation.compactSizeLabel
                    ?: appContext.getString(R.string.overlay_dl_active)
            }
            refs.secondaryView.text = rightText
            refs.secondaryView.setTextColor(tokens.secondaryColor)
        } else {
            val displayTitle = if (presentation.title.contains(appTitle)) {
                presentation.title
            } else {
                "$appTitle · ${presentation.title}"
            }
            refs.titleView?.text = displayTitle
            refs.titleView?.setTextColor(tokens.titleColor)
            val subText = listOfNotNull(
                presentation.etaLabel,
                presentation.secondarySizeLabel,
            ).joinToString(" · ")
            refs.etaView.text = subText
            refs.etaView.setTextColor(tokens.etaColor)
        }

        refs.pill.contentDescription = OverlayAccessibilityFormatter.formatDownload(
            appTitle = appTitle,
            presentation = presentation,
        )

        refs.ringView.setState(
            status = presentation.status,
            fraction = presentation.fraction,
            indeterminate = presentation.indeterminate,
            centerLabel = presentation.ringCenterLabel,
            animate = animate,
        )
    }

    private fun bindDownloadIconToRefs(
        appContext: Context,
        refs: DownloadPillRefs,
        visualStyle: AppVisualStyle,
        skin: ResolvedCapsuleSkin,
        tokens: DownloadOverlaySkinTokens,
        sourcePackage: String?,
        sourceSmallIcon: Icon?,
        fallbackAccent: Int,
    ) {
        val fullColorBitmap = visualStyle.appIconBitmap
        val tintKey = if (fullColorBitmap != null) 0 else tokens.badgeGlyphTint
        val baseKey = sourcePackage?.takeIf { it.isNotBlank() } ?: "fallback:$fallbackAccent"
        val iconKey = "$baseKey:${skin.storageValue}:$tintKey"
        if (refs.boundIconKey == iconKey) return
        refs.boundIconKey = iconKey

        if (fullColorBitmap != null) {
            val ringPad = if (tokens.useLuminousBadgeRing) dp(appContext, 1.5f) else 0
            refs.badgeContainer.setPadding(ringPad, ringPad, ringPad, ringPad)
            val targetSize = if (tokens.useLuminousBadgeRing) {
                dp(appContext, if (refs.isIsland) 13f else 17f)
            } else {
                FrameLayout.LayoutParams.MATCH_PARENT
            }
            refs.badgeIcon.layoutParams = FrameLayout.LayoutParams(targetSize, targetSize, Gravity.CENTER)
            refs.badgeIcon.clearColorFilter()
            refs.badgeIcon.scaleType = ImageView.ScaleType.CENTER_CROP
            refs.badgeIcon.setImageBitmap(fullColorBitmap)
        } else {
            val glyphPad = dp(appContext, if (refs.isIsland) 5f else 7f)
            refs.badgeContainer.setPadding(glyphPad, glyphPad, glyphPad, glyphPad)
            val iconSize = dp(appContext, if (refs.isIsland) 13f else 17f)
            refs.badgeIcon.layoutParams = FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER)
            val iconDrawable: Drawable? = sourceSmallIcon?.let {
                runCatching { it.loadDrawable(appContext) }.getOrNull()
            }?.mutate() ?: appContext.getDrawable(R.drawable.ic_download)?.mutate()
            iconDrawable?.setTint(tokens.badgeGlyphTint)
            refs.badgeIcon.scaleType = ImageView.ScaleType.FIT_CENTER
            refs.badgeIcon.setImageDrawable(iconDrawable)
        }
    }

    // -------------------------------------------------------------------------
    // Shared display geometry, cutout extraction & WindowManager params
    // -------------------------------------------------------------------------

    private fun resolveActiveDisplay(appContext: Context, hostContext: Context?): Display? {
        val hostDisplay = hostContext?.let { ctx ->
            runCatching { ctx.display }.getOrNull()
        }
        if (hostDisplay != null) return hostDisplay
        val dm = hostContext?.getSystemService(DisplayManager::class.java)
            ?: appContext.getSystemService(DisplayManager::class.java)
        return dm?.getDisplay(Display.DEFAULT_DISPLAY)
    }

    private fun isDeviceBlockedForOverlay(
        appContext: Context,
        hostContext: Context? = null,
    ): Boolean {
        val display = resolveActiveDisplay(appContext, hostContext)
        val displayStateOn = display?.state == Display.STATE_ON
        val isInteractive = appContext.getSystemService(PowerManager::class.java)?.isInteractive ?: false
        val isKeyguardLocked = appContext.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked ?: true
        return OverlayLifecycleGuard.shouldTeardownForDisplayState(
            displayStateOn = displayStateOn,
            isInteractive = isInteractive,
            isKeyguardLocked = isKeyguardLocked,
        )
    }

    private fun resolveWindowManager(context: Context): WindowManager? {
        return KeepAliveAccessibilityService.activeInstance()?.getSystemService(WindowManager::class.java)
            ?: context.getSystemService(WindowManager::class.java)
    }

    private fun captureDisplaySnapshot(
        context: Context,
        windowManager: WindowManager,
    ): OverlayDisplaySnapshot {
        val metrics = windowManager.currentWindowMetrics
        val bounds = metrics.bounds
        val insets = metrics.windowInsets
        val statusBarInsets = insets.getInsetsIgnoringVisibility(
            WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout(),
        )
        val statusBarVisible = insets.isVisible(WindowInsets.Type.statusBars())
        val config = context.resources.configuration
        val systemNight = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val effectiveNight = OverlaySkinPalette.resolveNightMode(
            UserSettings.themeMode(context.applicationContext),
            systemNight,
        )
        return OverlayDisplaySnapshot(
            widthPx = bounds.width(),
            heightPx = bounds.height(),
            density = context.resources.displayMetrics.density,
            fontScale = config.fontScale,
            statusBarTopPx = statusBarInsets.top,
            statusBarVisible = statusBarVisible,
            cutoutRect = extractCutoutRectPx(insets.displayCutout),
            isNight = effectiveNight,
        )
    }

    internal fun extractCutoutRectPx(displayCutout: DisplayCutout?): CutoutRectPx? {
        if (displayCutout == null) return null
        val topRect = displayCutout.boundingRectTop
        val topCutout = if (!topRect.isEmpty) {
            CutoutRectPx(
                left = topRect.left,
                top = topRect.top,
                right = topRect.right,
                bottom = topRect.bottom,
            )
        } else {
            null
        }
        val boundingRectCount = displayCutout.boundingRects.size
        val pathCutout = if (boundingRectCount == 1 && topCutout != null) {
            val cutoutPath = displayCutout.cutoutPath
            if (cutoutPath != null && !cutoutPath.isEmpty) {
                val pathBounds = RectF()
                cutoutPath.computeBounds(pathBounds, true)
                if (pathBounds.width() > 0f && pathBounds.height() > 0f) {
                    CutoutRectPx(
                        left = pathBounds.left.roundToInt(),
                        top = pathBounds.top.roundToInt(),
                        right = pathBounds.right.roundToInt(),
                        bottom = pathBounds.bottom.roundToInt(),
                    )
                } else {
                    null
                }
            } else {
                null
            }
        } else {
            null
        }
        return DynamicIslandGeometry.selectCutoutRect(
            boundingRectTop = topCutout,
            boundingRectCount = boundingRectCount,
            cutoutPathBounds = pathCutout,
        )
    }

    private fun computeDynamicIslandSpec(snapshot: OverlayDisplaySnapshot): DynamicIslandLayoutSpec =
        DynamicIslandGeometry.compute(
            screenWidthPx = snapshot.widthPx,
            screenHeightPx = snapshot.heightPx,
            density = snapshot.density,
            statusBarTopPx = snapshot.statusBarTopPx,
            holeRect = snapshot.cutoutRect,
            fontScale = snapshot.fontScale,
        )

    private fun buildAccessibilityIslandLayoutParams(
        spec: DynamicIslandLayoutSpec,
    ): WindowManager.LayoutParams = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        x = spec.offsetXPx
        y = spec.pillTopYPx
        fitInsetsTypes = 0
        layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        applyOverlayAdaptiveRefreshRate()
    }

    private fun buildFallbackLayoutParams(
        context: Context,
        windowManager: WindowManager,
    ): WindowManager.LayoutParams {
        val insets = windowManager.currentWindowMetrics.windowInsets.getInsets(
            WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout(),
        )
        val topY = if (insets.top > 0) insets.top + dp(context, 8f) else dp(context, 44f)
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = topY
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            applyOverlayAdaptiveRefreshRate()
        }
    }

    // -------------------------------------------------------------------------
    // View builders (zero transparent shadow padding + TalkBack + font-scale safe)
    // -------------------------------------------------------------------------

    private fun createOrPrepareRoot(
        context: Context,
        reuseRoot: OverlayRootLayout?,
    ): OverlayRootLayout {
        if (reuseRoot != null) {
            reuseRoot.removeAllViews()
            reuseRoot.setPadding(0, 0, 0, 0)
            return reuseRoot
        }
        return OverlayRootLayout(context) {
            handleDisplayOrConfigChange()
        }.apply {
            clipChildren = false
            clipToPadding = false
            setPadding(0, 0, 0, 0)
        }
    }

    private fun createPillBackground(
        context: Context,
        surfaceColor: Int,
        strokeColor: Int,
        strokeWidthDp: Float,
        rippleColor: Int,
    ): Pair<GradientDrawable, RippleDrawable> {
        val pillShape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, 999f).toFloat()
            setColor(surfaceColor)
            setStroke(dp(context, strokeWidthDp), strokeColor)
        }
        val ripple = RippleDrawable(
            ColorStateList.valueOf(rippleColor),
            pillShape,
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(context, 999f).toFloat()
                setColor(Color.WHITE)
            },
        )
        return pillShape to ripple
    }

    private fun buildOtpViewsAndParams(
        appContext: Context,
        hostContext: Context,
        windowManager: WindowManager,
        snapshot: OverlayDisplaySnapshot,
        presentation: OtpOverlayPresentation,
        sourceSmallIcon: Icon?,
        skin: ResolvedCapsuleSkin,
        isIsland: Boolean,
        reuseRoot: OverlayRootLayout? = null,
    ): Pair<OtpPillRefs, WindowManager.LayoutParams> {
        val tokens = OverlaySkinPalette.forOtp(
            context = appContext,
            skin = skin,
            isIsland = isIsland,
            accentColor = presentation.accentColor,
        )
        return if (isIsland) {
            val spec = computeDynamicIslandSpec(snapshot)
            buildOtpIslandView(hostContext, presentation, sourceSmallIcon, spec, tokens, snapshot.fontScale, reuseRoot) to
                buildAccessibilityIslandLayoutParams(spec)
        } else {
            buildOtpFallbackView(appContext, presentation, sourceSmallIcon, tokens, snapshot.fontScale, reuseRoot) to
                buildFallbackLayoutParams(appContext, windowManager)
        }
    }

    private fun buildOtpIslandView(
        context: Context,
        presentation: OtpOverlayPresentation,
        sourceSmallIcon: Icon?,
        spec: DynamicIslandLayoutSpec,
        tokens: OtpOverlaySkinTokens,
        rawFontScale: Float,
        reuseRoot: OverlayRootLayout?,
    ): OtpPillRefs {
        val fontScale = DynamicIslandGeometry.clampOverlayFontScale(rawFontScale)
        val root = createOrPrepareRoot(context, reuseRoot)
        val (_, rippleBackground) = createPillBackground(
            context = context,
            surfaceColor = tokens.pillSurfaceColor,
            strokeColor = tokens.pillStrokeColor,
            strokeWidthDp = tokens.pillStrokeWidthDp,
            rippleColor = tokens.pillRippleColor,
        )

        val pill = OverlayPillLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rippleBackground
            isClickable = true
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }

        val leftWing = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setPadding(dp(context, 8f), 0, dp(context, 6f), 0)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        val badgeBackground = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(tokens.badgeColor)
        }
        val badgeContainer = FrameLayout(context).apply {
            background = badgeBackground
        }
        val iconDrawable: Drawable? = sourceSmallIcon?.let {
            runCatching { it.loadDrawable(context) }.getOrNull()
        }?.mutate() ?: context.getDrawable(R.drawable.ic_capsule)?.mutate()
        iconDrawable?.setTint(tokens.badgeGlyphTint)
        val badgeIcon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageDrawable(iconDrawable)
        }
        val iconSize = dp(context, 13f)
        badgeContainer.addView(badgeIcon, FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER))
        val badgeSize = dp(context, 24f)
        leftWing.addView(badgeContainer, LinearLayout.LayoutParams(badgeSize, badgeSize))

        val sourceLabelText = presentation.sourceLabel ?: context.getString(R.string.overlay_otp_default_source)
        val maxSourceTextWidth = (spec.maxWingWidthPx - badgeSize - dp(context, 20f))
            .coerceAtLeast(dp(context, 68f))
        val sourceView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f * fontScale)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(tokens.sourceLabelColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = maxSourceTextWidth
            text = sourceLabelText
        }
        leftWing.addView(
            sourceView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = dp(context, 6f)
            },
        )

        val rightWing = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            setPadding(dp(context, 6f), 0, dp(context, 10f), 0)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        val otpView = TextView(context).apply {
            setTextColor(tokens.otpTextColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            if (presentation.showCodeDirectly) {
                text = presentation.otp
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f * fontScale)
                fontFeatureSettings = "tnum"
                letterSpacing = 0.06f
            } else {
                text = context.getString(R.string.overlay_otp_tap_copy_short)
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f * fontScale)
                letterSpacing = 0.01f
            }
        }
        rightWing.addView(otpView)

        val copyDrawable = context.getDrawable(R.drawable.ic_content_copy)?.mutate()?.apply {
            setTint(tokens.copyIconTint)
        }
        val copyIcon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageDrawable(copyDrawable)
        }
        val copyIconSize = dp(context, 14f)
        rightWing.addView(
            copyIcon,
            LinearLayout.LayoutParams(copyIconSize, copyIconSize).apply {
                marginStart = dp(context, 6f)
            },
        )

        val maxOtpTextWidth = (spec.maxWingWidthPx - copyIconSize - dp(context, 22f))
            .coerceAtLeast(dp(context, 64f))
        otpView.maxWidth = maxOtpTextWidth

        if (spec.hasCenteredHole) {
            val widthSpec = View.MeasureSpec.makeMeasureSpec(spec.maxWingWidthPx, View.MeasureSpec.AT_MOST)
            val heightSpec = View.MeasureSpec.makeMeasureSpec(spec.islandHeightPx, View.MeasureSpec.AT_MOST)
            leftWing.measure(widthSpec, heightSpec)
            rightWing.measure(widthSpec, heightSpec)
            val wingWidth = DynamicIslandGeometry.computeSymmetricWingWidth(
                leftMeasuredPx = leftWing.measuredWidth,
                rightMeasuredPx = rightWing.measuredWidth,
                maxWingWidthPx = spec.maxWingWidthPx,
            )
            pill.addView(leftWing, LinearLayout.LayoutParams(wingWidth, LinearLayout.LayoutParams.MATCH_PARENT))
            pill.addView(View(context), LinearLayout.LayoutParams(spec.holeDeadZoneWidthPx, 1))
            pill.addView(rightWing, LinearLayout.LayoutParams(wingWidth, LinearLayout.LayoutParams.MATCH_PARENT))
        } else {
            pill.addView(
                leftWing,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.MATCH_PARENT,
                ),
            )
            pill.addView(View(context), LinearLayout.LayoutParams(dp(context, 8f), 1))
            pill.addView(
                rightWing,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        }

        pill.contentDescription = OverlayAccessibilityFormatter.formatOtpActive(
            sourceLabel = sourceLabelText,
            presentation = presentation,
            copyActionLabel = context.getString(R.string.overlay_otp_copy_chip),
            tapCopyHiddenLabel = context.getString(R.string.overlay_otp_tap_copy_long),
        )

        root.addView(
            pill,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                spec.islandHeightPx,
            ),
        )

        return OtpPillRefs(
            isIsland = true,
            tokens = tokens,
            root = root,
            pill = pill,
            badgeBackground = badgeBackground,
            badgeIcon = badgeIcon,
            sourceView = sourceView,
            otpView = otpView,
            copyContainer = copyIcon,
            leftWing = leftWing,
            rightWing = rightWing,
            spec = spec,
        )
    }

    private fun buildOtpFallbackView(
        context: Context,
        presentation: OtpOverlayPresentation,
        sourceSmallIcon: Icon?,
        tokens: OtpOverlaySkinTokens,
        rawFontScale: Float,
        reuseRoot: OverlayRootLayout?,
    ): OtpPillRefs {
        val fontScale = DynamicIslandGeometry.clampOverlayFontScale(rawFontScale)
        val root = createOrPrepareRoot(context, reuseRoot)
        val (_, rippleBackground) = createPillBackground(
            context = context,
            surfaceColor = tokens.pillSurfaceColor,
            strokeColor = tokens.pillStrokeColor,
            strokeWidthDp = tokens.pillStrokeWidthDp,
            rippleColor = tokens.pillRippleColor,
        )

        val pill = OverlayPillLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rippleBackground
            setPadding(dp(context, 8f), dp(context, 7f), dp(context, 12f), dp(context, 7f))
            isClickable = true
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }

        val badgeBackground = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(tokens.badgeColor)
        }
        val badgeContainer = FrameLayout(context).apply {
            background = badgeBackground
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        val iconDrawable: Drawable? = sourceSmallIcon?.let {
            runCatching { it.loadDrawable(context) }.getOrNull()
        }?.mutate() ?: context.getDrawable(R.drawable.ic_capsule)?.mutate()
        iconDrawable?.setTint(tokens.badgeGlyphTint)
        val badgeIcon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageDrawable(iconDrawable)
        }
        val iconSize = dp(context, 17f)
        badgeContainer.addView(badgeIcon, FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER))
        val badgeSize = dp(context, 32f)
        pill.addView(badgeContainer, LinearLayout.LayoutParams(badgeSize, badgeSize))

        val textColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        val sourceView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10.5f * fontScale)
            setTextColor(tokens.sourceLabelColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dp(context, 116f * fontScale)
            if (presentation.sourceLabel != null) {
                text = presentation.sourceLabel
                visibility = View.VISIBLE
            } else {
                visibility = View.GONE
            }
        }
        val otpView = TextView(context).apply {
            setTextColor(tokens.otpTextColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            if (presentation.showCodeDirectly) {
                text = presentation.otp
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16.5f * fontScale)
                fontFeatureSettings = "tnum"
                letterSpacing = 0.08f
            } else {
                text = context.getString(R.string.overlay_otp_tap_copy_long)
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f * fontScale)
                letterSpacing = 0.01f
            }
        }
        textColumn.addView(sourceView)
        textColumn.addView(otpView)
        pill.addView(
            textColumn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = dp(context, 10f)
                marginEnd = dp(context, 10f)
            },
        )

        val copyChip = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(context, 999f).toFloat()
                setColor(tokens.copyChipColor)
            }
            setPadding(dp(context, 9f), dp(context, 5f), dp(context, 9f), dp(context, 5f))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        val copyDrawable = context.getDrawable(R.drawable.ic_content_copy)?.mutate()?.apply {
            setTint(tokens.copyIconTint)
        }
        val copyIcon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageDrawable(copyDrawable)
        }
        val copyIconSize = dp(context, 13f)
        copyChip.addView(
            copyIcon,
            LinearLayout.LayoutParams(copyIconSize, copyIconSize).apply {
                marginEnd = dp(context, 4f)
            },
        )
        val copyLabel = TextView(context).apply {
            text = context.getString(R.string.overlay_otp_copy_chip)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f * fontScale)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(tokens.copyIconTint)
            maxLines = 1
        }
        copyChip.addView(copyLabel)
        pill.addView(copyChip)

        val sourceLabelText = presentation.sourceLabel ?: context.getString(R.string.overlay_otp_default_source)
        pill.contentDescription = OverlayAccessibilityFormatter.formatOtpActive(
            sourceLabel = sourceLabelText,
            presentation = presentation,
            copyActionLabel = context.getString(R.string.overlay_otp_copy_chip),
            tapCopyHiddenLabel = context.getString(R.string.overlay_otp_tap_copy_long),
        )

        root.addView(
            pill,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        return OtpPillRefs(
            isIsland = false,
            tokens = tokens,
            root = root,
            pill = pill,
            badgeBackground = badgeBackground,
            badgeIcon = badgeIcon,
            sourceView = sourceView,
            otpView = otpView,
            copyContainer = copyChip,
            leftWing = null,
            rightWing = null,
            spec = null,
        )
    }

    private fun buildDownloadViewsAndParams(
        appContext: Context,
        hostContext: Context,
        windowManager: WindowManager,
        snapshot: OverlayDisplaySnapshot,
        presentation: DownloadOverlayPresentation,
        sourceSmallIcon: Icon?,
        skin: ResolvedCapsuleSkin,
        isIsland: Boolean,
        reuseRoot: OverlayRootLayout? = null,
    ): Pair<DownloadPillRefs, WindowManager.LayoutParams> {
        val initialTokens = OverlaySkinPalette.forDownload(
            context = appContext,
            skin = skin,
            isIsland = isIsland,
            status = presentation.status,
            hasFullColorIcon = false,
            dynamicPalette = AppVisualStyleResolver.extractVibrantPalette(
                IntArray(0),
                presentation.accentColor,
            ),
            presentationAccentColor = presentation.accentColor,
        )
        return if (isIsland) {
            val spec = computeDynamicIslandSpec(snapshot)
            buildDownloadIslandView(
                context = hostContext,
                presentation = presentation,
                sourceSmallIcon = sourceSmallIcon,
                spec = spec,
                initialTokens = initialTokens,
                rawFontScale = snapshot.fontScale,
                reuseRoot = reuseRoot,
            ) to buildAccessibilityIslandLayoutParams(spec)
        } else {
            buildDownloadFallbackView(
                context = appContext,
                presentation = presentation,
                sourceSmallIcon = sourceSmallIcon,
                tokens = initialTokens,
                rawFontScale = snapshot.fontScale,
                reuseRoot = reuseRoot,
            ) to buildFallbackLayoutParams(appContext, windowManager)
        }
    }

    private fun buildDownloadIslandView(
        context: Context,
        presentation: DownloadOverlayPresentation,
        sourceSmallIcon: Icon?,
        spec: DynamicIslandLayoutSpec,
        initialTokens: DownloadOverlaySkinTokens,
        rawFontScale: Float,
        reuseRoot: OverlayRootLayout?,
    ): DownloadPillRefs {
        val fontScale = DynamicIslandGeometry.clampOverlayFontScale(rawFontScale)
        val root = createOrPrepareRoot(context, reuseRoot)
        val (islandShape, rippleBackground) = createPillBackground(
            context = context,
            surfaceColor = initialTokens.pillSurfaceColor,
            strokeColor = initialTokens.pillStrokeColor,
            strokeWidthDp = initialTokens.pillStrokeWidthDp,
            rippleColor = initialTokens.pillRippleColor,
        )

        val pill = OverlayPillLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rippleBackground
            isClickable = true
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }

        val badgeSize = dp(context, 24f)
        val leftConcentricPad = ((spec.islandHeightPx - badgeSize) / 2).coerceAtLeast(dp(context, 6f))
        val leftWing = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setPadding(leftConcentricPad, 0, dp(context, 4f), 0)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        val badgeBackground = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(presentation.accentColor)
        }
        val badgeContainer = FrameLayout(context).apply {
            background = badgeBackground
            outlineProvider = ViewOutlineProvider.BACKGROUND
            clipToOutline = true
        }
        val iconDrawable: Drawable? = sourceSmallIcon?.let {
            runCatching { it.loadDrawable(context) }.getOrNull()
        }?.mutate() ?: context.getDrawable(R.drawable.ic_download)?.mutate()
        iconDrawable?.setTint(Color.WHITE)
        val badgeIcon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageDrawable(iconDrawable)
        }
        val iconSize = dp(context, 13f)
        badgeContainer.addView(badgeIcon, FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER))
        leftWing.addView(badgeContainer, LinearLayout.LayoutParams(badgeSize, badgeSize))

        val leftTextMaxWidth = (spec.maxWingWidthPx - leftConcentricPad - badgeSize - dp(context, 10f))
            .coerceAtLeast(dp(context, 64f))
        val leftTextColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val appLabelView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10f * fontScale)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            includeFontPadding = false
            setTextColor(initialTokens.titleColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = leftTextMaxWidth
            text = presentation.sourceLabel?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.overlay_dl_default_title)
        }
        val etaView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10f * fontScale)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            fontFeatureSettings = "tnum"
            includeFontPadding = false
            setTextColor(initialTokens.etaColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = leftTextMaxWidth
            text = presentation.etaLabel
        }
        leftTextColumn.addView(appLabelView)
        leftTextColumn.addView(etaView)
        leftWing.addView(
            leftTextColumn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = dp(context, 6f)
            },
        )

        val ringSize = (spec.islandHeightPx - dp(context, 8f)).coerceIn(dp(context, 26f), dp(context, 34f))
        val rightConcentricPad = ((spec.islandHeightPx - ringSize) / 2).coerceAtLeast(dp(context, 4f))
        val rightWing = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            setPadding(dp(context, 4f), 0, rightConcentricPad, 0)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        val rightTextMaxWidth = (spec.maxWingWidthPx - rightConcentricPad - ringSize - dp(context, 10f))
            .coerceAtLeast(dp(context, 56f))
        val secondaryView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10.5f * fontScale)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            fontFeatureSettings = "tnum"
            setTextColor(initialTokens.secondaryColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = rightTextMaxWidth
            text = presentation.compactSizeLabel
                ?: presentation.sourceLabel?.takeIf { it.length <= 8 }
                ?: context.getString(R.string.overlay_dl_active)
        }
        rightWing.addView(
            secondaryView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginEnd = dp(context, 6f)
            },
        )

        val ringView = CircularProgressRingView(context)
        rightWing.addView(ringView, LinearLayout.LayoutParams(ringSize, ringSize))

        if (spec.hasCenteredHole) {
            val widthSpec = View.MeasureSpec.makeMeasureSpec(spec.maxWingWidthPx, View.MeasureSpec.AT_MOST)
            val heightSpec = View.MeasureSpec.makeMeasureSpec(spec.islandHeightPx, View.MeasureSpec.AT_MOST)
            leftWing.measure(widthSpec, heightSpec)
            rightWing.measure(widthSpec, heightSpec)
            val preferredMinWing = dp(context, 106f * fontScale).coerceAtMost(spec.maxWingWidthPx)
            val wingWidth = DynamicIslandGeometry.computeSymmetricWingWidth(
                leftMeasuredPx = leftWing.measuredWidth,
                rightMeasuredPx = rightWing.measuredWidth,
                minWingWidthPx = preferredMinWing,
                maxWingWidthPx = spec.maxWingWidthPx,
            )
            pill.addView(leftWing, LinearLayout.LayoutParams(wingWidth, LinearLayout.LayoutParams.MATCH_PARENT))
            pill.addView(View(context), LinearLayout.LayoutParams(spec.holeDeadZoneWidthPx, 1))
            pill.addView(rightWing, LinearLayout.LayoutParams(wingWidth, LinearLayout.LayoutParams.MATCH_PARENT))
        } else {
            pill.addView(
                leftWing,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.MATCH_PARENT,
                ),
            )
            pill.addView(View(context), LinearLayout.LayoutParams(dp(context, 8f), 1))
            pill.addView(
                rightWing,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        }

        root.addView(
            pill,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                spec.islandHeightPx,
            ),
        )

        return DownloadPillRefs(
            isIsland = true,
            root = root,
            pill = pill,
            pillShape = islandShape,
            badgeContainer = badgeContainer,
            badgeBackground = badgeBackground,
            badgeIcon = badgeIcon,
            appLabelView = appLabelView,
            titleView = null,
            etaView = etaView,
            secondaryView = secondaryView,
            ringView = ringView,
        )
    }

    private fun buildDownloadFallbackView(
        context: Context,
        presentation: DownloadOverlayPresentation,
        sourceSmallIcon: Icon?,
        tokens: DownloadOverlaySkinTokens,
        rawFontScale: Float,
        reuseRoot: OverlayRootLayout?,
    ): DownloadPillRefs {
        val fontScale = DynamicIslandGeometry.clampOverlayFontScale(rawFontScale)
        val root = createOrPrepareRoot(context, reuseRoot)
        val (pillShape, rippleBackground) = createPillBackground(
            context = context,
            surfaceColor = tokens.pillSurfaceColor,
            strokeColor = tokens.pillStrokeColor,
            strokeWidthDp = tokens.pillStrokeWidthDp,
            rippleColor = tokens.pillRippleColor,
        )

        val pill = OverlayPillLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rippleBackground
            setPadding(dp(context, 8f), dp(context, 7f), dp(context, 10f), dp(context, 7f))
            isClickable = true
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }

        val badgeBackground = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(tokens.badgeFillColor)
        }
        val badgeContainer = FrameLayout(context).apply {
            background = badgeBackground
            outlineProvider = ViewOutlineProvider.BACKGROUND
            clipToOutline = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        val iconDrawable: Drawable? = sourceSmallIcon?.let {
            runCatching { it.loadDrawable(context) }.getOrNull()
        }?.mutate() ?: context.getDrawable(R.drawable.ic_download)?.mutate()
        iconDrawable?.setTint(tokens.badgeGlyphTint)
        val badgeIcon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageDrawable(iconDrawable)
        }
        val iconSize = dp(context, 17f)
        badgeContainer.addView(badgeIcon, FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER))
        val badgeSize = dp(context, 32f)
        pill.addView(badgeContainer, LinearLayout.LayoutParams(badgeSize, badgeSize))

        val textColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        val titleView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f * fontScale)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(tokens.titleColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dp(context, 150f * fontScale)
            text = presentation.title
        }
        val etaView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f * fontScale)
            fontFeatureSettings = "tnum"
            setTextColor(tokens.etaColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dp(context, 150f * fontScale)
            text = presentation.etaLabel
        }
        textColumn.addView(titleView)
        textColumn.addView(etaView)
        pill.addView(
            textColumn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = dp(context, 10f)
                marginEnd = dp(context, 10f)
            },
        )

        val ringSize = dp(context, 34f)
        val ringView = CircularProgressRingView(context).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        pill.addView(ringView, LinearLayout.LayoutParams(ringSize, ringSize))

        val secondaryView = TextView(context).apply {
            visibility = View.GONE
        }

        root.addView(
            pill,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        return DownloadPillRefs(
            isIsland = false,
            root = root,
            pill = pill,
            pillShape = pillShape,
            badgeContainer = badgeContainer,
            badgeBackground = badgeBackground,
            badgeIcon = badgeIcon,
            appLabelView = null,
            titleView = titleView,
            etaView = etaView,
            secondaryView = secondaryView,
            ringView = ringView,
        )
    }

    private fun dp(context: Context, value: Float): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            context.resources.displayMetrics,
        ).toInt().coerceAtLeast(1)

    private class OverlayRootLayout(
        context: Context,
        private val onConfigChanged: () -> Unit,
    ) : FrameLayout(context) {
        var otpRefs: OtpPillRefs? = null
        var downloadRefs: DownloadPillRefs? = null

        override fun onConfigurationChanged(newConfig: Configuration?) {
            super.onConfigurationChanged(newConfig)
            onConfigChanged()
        }
    }

    private class OverlayPillLayout(context: Context) : LinearLayout(context) {
        override fun performClick(): Boolean {
            super.performClick()
            return true
        }
    }

    private data class PendingDownloadRequest(
        val appContextRef: WeakReference<Context>,
        val event: CapsuleEvent,
        val presentation: DownloadOverlayPresentation,
        val onUserDismissed: (String) -> Unit,
        val onTerminalFinished: (String) -> Unit,
        val onShowFailed: (String) -> Unit,
    )

    private data class OtpPillRefs(
        val isIsland: Boolean,
        val tokens: OtpOverlaySkinTokens,
        val root: OverlayRootLayout,
        val pill: OverlayPillLayout,
        val badgeBackground: GradientDrawable,
        val badgeIcon: ImageView,
        val sourceView: TextView,
        val otpView: TextView,
        val copyContainer: View,
        val leftWing: LinearLayout?,
        val rightWing: LinearLayout?,
        val spec: DynamicIslandLayoutSpec?,
    )

    private data class DownloadPillRefs(
        val isIsland: Boolean,
        val root: OverlayRootLayout,
        val pill: OverlayPillLayout,
        val pillShape: GradientDrawable,
        val badgeContainer: FrameLayout,
        val badgeBackground: GradientDrawable,
        val badgeIcon: ImageView,
        val appLabelView: TextView?,
        val titleView: TextView?,
        val etaView: TextView,
        val secondaryView: TextView,
        val ringView: CircularProgressRingView,
        var boundIconKey: String? = null,
    )
}
