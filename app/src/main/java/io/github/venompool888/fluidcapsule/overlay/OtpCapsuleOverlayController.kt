package io.github.venompool888.fluidcapsule.overlay

import io.github.venompool888.fluidcapsule.ui.motion.applyNativeRefreshRate

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.graphics.drawable.RippleDrawable
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.DisplayCutout
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.action.OtpClipboardHelper
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.keepalive.KeepAliveAccessibilityService
import io.github.venompool888.fluidcapsule.publisher.CapsuleCoordinator
import io.github.venompool888.fluidcapsule.settings.UserSettings
import io.github.venompool888.fluidcapsule.settings.activeLocale
import io.github.venompool888.fluidcapsule.ui.motion.Motion
import io.github.venompool888.fluidcapsule.ui.motion.ViewSpringProperty
import io.github.venompool888.fluidcapsule.ui.motion.ViewSpringTarget
import io.github.venompool888.fluidcapsule.ui.motion.animateColorArgb
import io.github.venompool888.fluidcapsule.ui.motion.animateSprings
import io.github.venompool888.fluidcapsule.ui.motion.cancelSprings
import io.github.venompool888.fluidcapsule.ui.motion.isReducedMotion
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.roundToInt

internal object OtpCapsuleOverlayController {
    private const val COPY_CONFIRM_HOLD_MS = 850L
    private const val EMERALD_SUCCESS_COLOR = 0xFF0F7E6A.toInt()
    private const val ISLAND_COPY_MINT = 0xFF2AD4B8.toInt()
    private const val PITCH_BLACK = 0xFF000000.toInt()
    private const val ISLAND_STROKE_COLOR = 0x29FFFFFF
    private const val ISLAND_RIPPLE_COLOR = 0x26FFFFFF
    private const val ISLAND_LABEL_COLOR = 0xD9FFFFFF.toInt()

    private val mainHandler = Handler(Looper.getMainLooper())

    private var activeViewRef: WeakReference<View>? = null
    @Volatile
    private var activeEventId: String? = null
    private var activeIsIsland: Boolean = false
    private var isConfirmingCopy: Boolean = false

    private var autoDismissRunnable: Runnable? = null
    private var morphRemoveRunnable: Runnable? = null
    private var badgeColorAnimator: ValueAnimator? = null

    fun isActiveForEvent(eventId: String): Boolean = activeEventId == eventId

    fun evaluatePresentation(
        context: Context,
        event: CapsuleEvent,
        onlyAlertOnce: Boolean,
    ): OtpOverlayPresentation? {
        val appContext = context.applicationContext
        val keyguardLocked = appContext.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked ?: false
        val isInteractive = appContext.getSystemService(PowerManager::class.java)?.isInteractive ?: true
        return OtpOverlayPolicy.evaluate(
            event = event,
            overlayEnabled = UserSettings.otpOverlayEnabled(appContext),
            canDrawOverlays = Settings.canDrawOverlays(appContext),
            isKeyguardLocked = keyguardLocked,
            isInteractive = isInteractive,
            onlyAlertOnce = onlyAlertOnce,
            maskClipboardPreview = UserSettings.maskOtpClipboardPreview(appContext),
            hasAccessibilityOverlay = KeepAliveAccessibilityService.activeInstance() != null,
        )
    }

    fun show(
        context: Context,
        presentation: OtpOverlayPresentation,
        sourceSmallIcon: Icon?,
        onAutoDismissTimeout: (String) -> Unit = {},
        onShowFailed: (String) -> Unit = {},
    ) {
        val appContext = context.applicationContext
        mainHandler.post {
            showOnMainThread(
                appContext = appContext,
                presentation = presentation,
                sourceSmallIcon = sourceSmallIcon,
                onAutoDismissTimeout = onAutoDismissTimeout,
                onShowFailed = onShowFailed,
            )
        }
    }

    fun dismissStaleNonOtp(event: CapsuleEvent) {
        if (event.kind == CapsuleKind.OTP) return
        mainHandler.post {
            if (!isConfirmingCopy && activeEventId != null && activeEventId != event.eventId) {
                dismissInternal(null)
            }
        }
    }

    fun maybeShow(context: Context, event: CapsuleEvent, onlyAlertOnce: Boolean) {
        val presentation = evaluatePresentation(context, event, onlyAlertOnce)
        if (presentation == null) {
            dismissStaleNonOtp(event)
            return
        }
        show(context, presentation, event.sourceSmallIcon)
    }

    fun dismiss(eventId: String? = null) {
        mainHandler.post {
            dismissInternal(eventId)
        }
    }

    private fun dismissInternal(eventId: String?) {
        val view = activeViewRef?.get() ?: return
        if (isConfirmingCopy) return
        if (eventId != null && eventId != activeEventId) return
        animateOutAndRemove(view, isIsland = activeIsIsland)
    }

    private fun showOnMainThread(
        appContext: Context,
        presentation: OtpOverlayPresentation,
        sourceSmallIcon: Icon?,
        onAutoDismissTimeout: (String) -> Unit,
        onShowFailed: (String) -> Unit,
    ) {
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
        val effectivePresentation = if (resolvedMode == presentation.surfaceMode) {
            presentation
        } else {
            presentation.copy(surfaceMode = resolvedMode)
        }
        removeOverlayImmediate()

        val (refs, params) = if (effectivePresentation.surfaceMode == OtpOverlaySurfaceMode.ACCESSIBILITY_ISLAND) {
            val spec = computeDynamicIslandSpec(hostContext, windowManager)
            buildDynamicIslandView(hostContext, effectivePresentation, sourceSmallIcon, spec) to
                buildAccessibilityIslandLayoutParams(hostContext, spec)
        } else {
            val palette = resolvePalette(appContext, effectivePresentation.accentColor)
            buildFallbackPillView(appContext, effectivePresentation, sourceSmallIcon, palette) to
                buildFallbackLayoutParams(appContext, windowManager)
        }

        val added = runCatching {
            windowManager.addView(refs.root, params)
            true
        }.getOrDefault(false)
        if (!added) {
            onShowFailed(effectivePresentation.eventId)
            return
        }

        activeViewRef = WeakReference(refs.root)
        activeEventId = effectivePresentation.eventId
        activeIsIsland = refs.isIsland
        isConfirmingCopy = false

        bindTouchInteractions(appContext, refs, effectivePresentation)

        val reducedMotion = isReducedMotion(appContext)
        if (reducedMotion) {
            refs.pill.visibility = View.VISIBLE
            refs.pill.alpha = 1f
            refs.pill.scaleX = 1f
            refs.pill.scaleY = 1f
            refs.pill.translationY = 0f
        } else if (refs.isIsland) {
            refs.pill.visibility = View.INVISIBLE
            refs.pill.post {
                if (activeViewRef?.get() !== refs.root) return@post
                refs.pill.pivotX = refs.pill.width / 2f
                refs.pill.pivotY = refs.pill.height / 2f
                refs.pill.alpha = 0f
                refs.pill.scaleX = 0.9f
                refs.pill.scaleY = 0.9f
                refs.pill.visibility = View.VISIBLE
                refs.pill.animateSprings(
                    ViewSpringTarget(ViewSpringProperty.ALPHA, 1f, Motion.SmoothConfig),
                    ViewSpringTarget(ViewSpringProperty.SCALE_X, 1f, Motion.BouncyConfig),
                    ViewSpringTarget(ViewSpringProperty.SCALE_Y, 1f, Motion.BouncyConfig),
                )
            }
        } else {
            refs.pill.visibility = View.INVISIBLE
            refs.pill.post {
                if (activeViewRef?.get() !== refs.root) return@post
                refs.pill.pivotX = refs.pill.width / 2f
                refs.pill.pivotY = refs.pill.height / 2f
                refs.pill.alpha = 0f
                refs.pill.scaleX = 0.9f
                refs.pill.scaleY = 0.9f
                refs.pill.translationY = -dp(appContext, 12f).toFloat()
                refs.pill.visibility = View.VISIBLE
                refs.pill.animateSprings(
                    ViewSpringTarget(ViewSpringProperty.TRANSLATION_Y, 0f, Motion.SmoothConfig),
                    ViewSpringTarget(ViewSpringProperty.ALPHA, 1f, Motion.SmoothConfig),
                    ViewSpringTarget(ViewSpringProperty.SCALE_X, 1f, Motion.BouncyConfig),
                    ViewSpringTarget(ViewSpringProperty.SCALE_Y, 1f, Motion.BouncyConfig),
                )
            }
        }

        val autoDismiss = Runnable {
            if (activeViewRef?.get() === refs.root && !isConfirmingCopy) {
                animateOutAndRemove(refs.root, isIsland = refs.isIsland)
                onAutoDismissTimeout(effectivePresentation.eventId)
            }
        }
        autoDismissRunnable = autoDismiss
        mainHandler.postDelayed(autoDismiss, effectivePresentation.displayDurationMs)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun bindTouchInteractions(
        appContext: Context,
        refs: PillViewRefs,
        presentation: OtpOverlayPresentation,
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

        refs.pill.setOnTouchListener { view, event ->
            if (isConfirmingCopy) return@setOnTouchListener true
            val reducedMotion = isReducedMotion(appContext)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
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
                        handleTapCopy(appContext, refs, presentation)
                    } else if (view.translationY < -swipeThresholdPx || velocityY < -dismissFlingVelocityPx) {
                        CapsuleCoordinator.consume(appContext, presentation.eventId)
                        animateOutAndRemove(
                            targetRoot = refs.root,
                            isSwipeDismiss = true,
                            isIsland = refs.isIsland,
                            initialVelocityY = velocityY,
                        )
                    } else {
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
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    velocityTracker?.computeCurrentVelocity(1000)
                    val velocityY = velocityTracker?.yVelocity ?: 0f
                    velocityTracker?.recycle()
                    velocityTracker = null
                    view.isPressed = false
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
                    true
                }
                else -> false
            }
        }
    }

    private fun handleTapCopy(
        appContext: Context,
        refs: PillViewRefs,
        presentation: OtpOverlayPresentation,
    ) {
        if (isConfirmingCopy) return
        isConfirmingCopy = true
        autoDismissRunnable?.let(mainHandler::removeCallbacks)
        autoDismissRunnable = null

        val reducedMotion = isReducedMotion(appContext)
        refs.pill.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        OtpClipboardHelper.copyOtp(appContext, presentation.otp)
        activeEventId = null
        CapsuleCoordinator.consume(appContext, presentation.eventId)

        badgeColorAnimator = animateColorArgb(
            context = appContext,
            fromColor = presentation.accentColor,
            toColor = EMERALD_SUCCESS_COLOR,
            previous = badgeColorAnimator,
        ) { color ->
            refs.badgeBackground.setColor(color)
        }
        val checkDrawable = appContext.getDrawable(R.drawable.ic_check)?.mutate()?.apply {
            setTint(Color.WHITE)
        }
        refs.badgeIcon.setImageDrawable(checkDrawable)
        refs.copyContainer.visibility = View.GONE

        if (refs.isIsland) {
            refs.sourceView.visibility = View.VISIBLE
            refs.sourceView.text = appContext.getString(R.string.overlay_otp_copied_short)
            refs.sourceView.setTextColor(ISLAND_COPY_MINT)
            refs.otpView.text = if (presentation.showCodeDirectly && !presentation.maskClipboardPreview) {
                presentation.otp
            } else {
                appContext.getString(R.string.overlay_otp_copied_label)
            }
            refs.otpView.setTextColor(ISLAND_COPY_MINT)
        } else {
            refs.sourceView.visibility = View.GONE
            refs.otpView.text = presentation.copiedLabel(appContext.activeLocale())
            refs.otpView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            refs.otpView.letterSpacing = 0.02f
        }

        if (!reducedMotion) {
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

        val finishMorph = Runnable {
            if (activeViewRef?.get() === refs.root) {
                animateOutAndRemove(refs.root, isIsland = refs.isIsland)
            }
        }
        morphRemoveRunnable = finishMorph
        mainHandler.postDelayed(finishMorph, COPY_CONFIRM_HOLD_MS)
    }

    private fun animateOutAndRemove(
        targetRoot: View,
        isSwipeDismiss: Boolean = false,
        isIsland: Boolean = false,
        initialVelocityY: Float = 0f,
    ) {
        autoDismissRunnable?.let(mainHandler::removeCallbacks)
        autoDismissRunnable = null
        morphRemoveRunnable?.let(mainHandler::removeCallbacks)
        morphRemoveRunnable = null
        badgeColorAnimator?.cancel()
        badgeColorAnimator = null
        if (activeViewRef?.get() !== targetRoot) return

        if (isReducedMotion(targetRoot.context)) {
            removeOverlayImmediate()
            return
        }

        val pill = (targetRoot as? FrameLayout)?.getChildAt(0) ?: targetRoot
        val onSettled = {
            if (activeViewRef?.get() === targetRoot) {
                removeOverlayImmediate()
            }
        }
        when {
            isSwipeDismiss -> {
                pill.animateSprings(
                    ViewSpringTarget(
                        property = ViewSpringProperty.TRANSLATION_Y,
                        targetValue = -dp(targetRoot.context, 40f).toFloat(),
                        config = Motion.SmoothConfig,
                        initialVelocity = initialVelocityY.coerceAtMost(0f),
                    ),
                    ViewSpringTarget(ViewSpringProperty.ALPHA, 0f, Motion.SnappyConfig),
                    onEnd = onSettled,
                )
            }
            isIsland -> {
                pill.pivotX = pill.width / 2f
                pill.pivotY = pill.height / 2f
                pill.animateSprings(
                    ViewSpringTarget(ViewSpringProperty.ALPHA, 0f, Motion.SnappyConfig),
                    ViewSpringTarget(ViewSpringProperty.SCALE_X, 0.86f, Motion.SmoothConfig),
                    ViewSpringTarget(ViewSpringProperty.SCALE_Y, 0.94f, Motion.SmoothConfig),
                    onEnd = onSettled,
                )
            }
            else -> {
                pill.pivotX = pill.width / 2f
                pill.pivotY = pill.height / 2f
                pill.animateSprings(
                    ViewSpringTarget(
                        property = ViewSpringProperty.TRANSLATION_Y,
                        targetValue = -dp(targetRoot.context, 12f).toFloat(),
                        config = Motion.SmoothConfig,
                    ),
                    ViewSpringTarget(ViewSpringProperty.ALPHA, 0f, Motion.SnappyConfig),
                    ViewSpringTarget(ViewSpringProperty.SCALE_X, 0.92f, Motion.SmoothConfig),
                    ViewSpringTarget(ViewSpringProperty.SCALE_Y, 0.92f, Motion.SmoothConfig),
                    onEnd = onSettled,
                )
            }
        }
    }

    private fun removeOverlayImmediate() {
        autoDismissRunnable?.let(mainHandler::removeCallbacks)
        autoDismissRunnable = null
        morphRemoveRunnable?.let(mainHandler::removeCallbacks)
        morphRemoveRunnable = null
        badgeColorAnimator?.cancel()
        badgeColorAnimator = null

        val view = activeViewRef?.get()
        activeViewRef = null
        activeEventId = null
        activeIsIsland = false
        isConfirmingCopy = false

        if (view != null) {
            ((view as? FrameLayout)?.getChildAt(0) ?: view).cancelSprings()
            val wm = view.context.getSystemService(WindowManager::class.java)
            if (wm != null) {
                runCatching { wm.removeViewImmediate(view) }
            }
        }
    }

    private fun computeDynamicIslandSpec(
        context: Context,
        windowManager: WindowManager,
    ): DynamicIslandLayoutSpec {
        val metrics = windowManager.currentWindowMetrics
        val bounds = metrics.bounds
        val statusBarInsets = metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout(),
        )
        val holeRect = extractCutoutRectPx(metrics.windowInsets.displayCutout)
        return DynamicIslandGeometry.compute(
            screenWidthPx = bounds.width(),
            screenHeightPx = bounds.height(),
            density = context.resources.displayMetrics.density,
            statusBarTopPx = statusBarInsets.top,
            holeRect = holeRect,
        )
    }

    private fun extractCutoutRectPx(displayCutout: DisplayCutout?): CutoutRectPx? {
        if (displayCutout == null) return null
        val cutoutPath = displayCutout.cutoutPath
        if (cutoutPath != null && !cutoutPath.isEmpty) {
            val pathBounds = RectF()
            cutoutPath.computeBounds(pathBounds, true)
            if (pathBounds.width() > 0f && pathBounds.height() > 0f) {
                return CutoutRectPx(
                    left = pathBounds.left.roundToInt(),
                    top = pathBounds.top.roundToInt(),
                    right = pathBounds.right.roundToInt(),
                    bottom = pathBounds.bottom.roundToInt(),
                )
            }
        }
        val topRect = displayCutout.boundingRectTop
        return if (!topRect.isEmpty) {
            CutoutRectPx(
                left = topRect.left,
                top = topRect.top,
                right = topRect.right,
                bottom = topRect.bottom,
            )
        } else {
            null
        }
    }

    private fun buildAccessibilityIslandLayoutParams(
        context: Context,
        spec: DynamicIslandLayoutSpec,
    ): WindowManager.LayoutParams {
        val rootTopPad = dp(context, 4f)
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = spec.offsetXPx
            y = spec.pillTopYPx - rootTopPad
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            applyNativeRefreshRate(context)
        }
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
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = topY
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            applyNativeRefreshRate(context)
        }
    }

    private fun buildDynamicIslandView(
        context: Context,
        presentation: OtpOverlayPresentation,
        sourceSmallIcon: Icon?,
        spec: DynamicIslandLayoutSpec,
    ): PillViewRefs {
        val root = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            setPadding(dp(context, 12f), dp(context, 4f), dp(context, 12f), dp(context, 10f))
        }

        val islandShape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, 999f).toFloat()
            setColor(PITCH_BLACK)
            setStroke(dp(context, 1.25f), 0x5C38BDF8)
        }
        val rippleBackground = RippleDrawable(
            ColorStateList.valueOf(ISLAND_RIPPLE_COLOR),
            islandShape,
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(context, 999f).toFloat()
                setColor(Color.WHITE)
            },
        )

        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rippleBackground
            elevation = dp(context, 8f).toFloat()
            isClickable = true
            isFocusable = false
        }

        val leftWing = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setPadding(dp(context, 8f), 0, dp(context, 6f), 0)
        }
        val badgeBackground = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(presentation.accentColor)
        }
        val badgeContainer = FrameLayout(context).apply {
            background = badgeBackground
        }
        val iconDrawable: Drawable? = sourceSmallIcon?.let {
            runCatching { it.loadDrawable(context) }.getOrNull()
        }?.mutate() ?: context.getDrawable(R.drawable.ic_capsule)?.mutate()
        iconDrawable?.setTint(Color.WHITE)
        val badgeIcon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageDrawable(iconDrawable)
        }
        val iconSize = dp(context, 13f)
        badgeContainer.addView(
            badgeIcon,
            FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER),
        )
        val badgeSize = dp(context, 24f)
        leftWing.addView(badgeContainer, LinearLayout.LayoutParams(badgeSize, badgeSize))

        val sourceView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(ISLAND_LABEL_COLOR)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dp(context, 68f)
            text = presentation.sourceLabel ?: context.getString(R.string.overlay_otp_default_source)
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
        }
        val otpView = TextView(context).apply {
            setTextColor(Color.WHITE)
            maxLines = 1
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            if (presentation.showCodeDirectly) {
                text = presentation.otp
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                fontFeatureSettings = "tnum"
                letterSpacing = 0.06f
            } else {
                text = context.getString(R.string.overlay_otp_tap_copy_short)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                letterSpacing = 0.01f
            }
        }
        rightWing.addView(otpView)

        val copyTint = blendColor(presentation.accentColor, Color.WHITE, 0.55f)
        val copyDrawable = context.getDrawable(R.drawable.ic_content_copy)?.mutate()?.apply {
            setTint(copyTint)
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

        if (spec.hasCenteredHole) {
            val widthSpec = View.MeasureSpec.makeMeasureSpec(spec.maxWingWidthPx, View.MeasureSpec.AT_MOST)
            val heightSpec = View.MeasureSpec.makeMeasureSpec(spec.islandHeightPx, View.MeasureSpec.AT_MOST)
            leftWing.measure(widthSpec, heightSpec)
            rightWing.measure(widthSpec, heightSpec)
            val wingWidth = maxOf(leftWing.measuredWidth, rightWing.measuredWidth)
                .coerceAtMost(spec.maxWingWidthPx)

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

        return PillViewRefs(
            isIsland = true,
            root = root,
            pill = pill,
            badgeBackground = badgeBackground,
            badgeIcon = badgeIcon,
            sourceView = sourceView,
            otpView = otpView,
            copyContainer = copyIcon,
        )
    }

    private fun buildFallbackPillView(
        context: Context,
        presentation: OtpOverlayPresentation,
        sourceSmallIcon: Icon?,
        palette: PillPalette,
    ): PillViewRefs {
        val root = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            val hPad = dp(context, 16f)
            val vPad = dp(context, 14f)
            setPadding(hPad, dp(context, 4f), hPad, vPad)
        }

        val pillShape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, 999f).toFloat()
            setColor(palette.surfaceColor)
            setStroke(dp(context, 1f), palette.strokeColor)
        }
        val rippleBackground = RippleDrawable(
            ColorStateList.valueOf(palette.rippleColor),
            pillShape,
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(context, 999f).toFloat()
                setColor(Color.WHITE)
            },
        )

        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rippleBackground
            elevation = dp(context, 10f).toFloat()
            setPadding(dp(context, 8f), dp(context, 7f), dp(context, 12f), dp(context, 7f))
            isClickable = true
            isFocusable = false
        }

        // Left: 32dp accent circle badge with 17dp monochrome icon
        val badgeBackground = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(presentation.accentColor)
        }
        val badgeContainer = FrameLayout(context).apply {
            background = badgeBackground
        }
        val iconDrawable: Drawable? = sourceSmallIcon?.let {
            runCatching { it.loadDrawable(context) }.getOrNull()
        }?.mutate() ?: context.getDrawable(R.drawable.ic_capsule)?.mutate()
        iconDrawable?.setTint(Color.WHITE)
        val badgeIcon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageDrawable(iconDrawable)
        }
        val iconSize = dp(context, 17f)
        badgeContainer.addView(
            badgeIcon,
            FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER),
        )
        val badgeSize = dp(context, 32f)
        pill.addView(badgeContainer, LinearLayout.LayoutParams(badgeSize, badgeSize))

        // Center: optional source micro-label + prominent OTP code
        val textColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val sourceView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setTextColor(palette.secondaryTextColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dp(context, 116f)
            if (presentation.sourceLabel != null) {
                text = presentation.sourceLabel
                visibility = View.VISIBLE
            } else {
                visibility = View.GONE
            }
        }
        val otpView = TextView(context).apply {
            setTextColor(palette.primaryTextColor)
            maxLines = 1
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            if (presentation.showCodeDirectly) {
                text = presentation.otp
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
                fontFeatureSettings = "tnum"
                letterSpacing = 0.08f
            } else {
                text = context.getString(R.string.overlay_otp_tap_copy_long)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                letterSpacing = 0.01f
            }
        }
        textColumn.addView(sourceView)
        textColumn.addView(otpView)
        val columnParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply {
            marginStart = dp(context, 10f)
            marginEnd = dp(context, 10f)
        }
        pill.addView(textColumn, columnParams)

        // Right: tonal mini copy chip
        val copyChip = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(context, 999f).toFloat()
                setColor(withAlpha(presentation.accentColor, 41))
            }
            setPadding(dp(context, 9f), dp(context, 5f), dp(context, 9f), dp(context, 5f))
        }
        val copyDrawable = context.getDrawable(R.drawable.ic_content_copy)?.mutate()?.apply {
            setTint(palette.chipInkColor)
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.chipInkColor)
            maxLines = 1
        }
        copyChip.addView(copyLabel)
        pill.addView(copyChip)

        root.addView(
            pill,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        return PillViewRefs(
            isIsland = false,
            root = root,
            pill = pill,
            badgeBackground = badgeBackground,
            badgeIcon = badgeIcon,
            sourceView = sourceView,
            otpView = otpView,
            copyContainer = copyChip,
        )
    }

    private fun resolvePalette(context: Context, accentColor: Int): PillPalette {
        val isNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        return if (isNight) {
            PillPalette(
                surfaceColor = 0xED131B2D.toInt(),
                strokeColor = 0x29FFFFFF,
                primaryTextColor = 0xFFE4E9FA.toInt(),
                secondaryTextColor = 0xB8BCC6E3.toInt(),
                rippleColor = 0x24FFFFFF,
                chipInkColor = blendColor(accentColor, Color.WHITE, 0.58f),
            )
        } else {
            PillPalette(
                surfaceColor = 0xF8F5F7FF.toInt(),
                strokeColor = 0x1A000000,
                primaryTextColor = 0xFF141C32.toInt(),
                secondaryTextColor = 0xA6434E6B.toInt(),
                rippleColor = 0x14000000,
                chipInkColor = darkenIfLight(accentColor),
            )
        }
    }

    private fun darkenIfLight(color: Int): Int {
        val luminance = (
            0.299f * Color.red(color) +
                0.587f * Color.green(color) +
                0.114f * Color.blue(color)
            ) / 255f
        return if (luminance > 0.52f) blendColor(color, Color.BLACK, 0.35f) else (color or 0xFF000000.toInt())
    }

    private fun blendColor(base: Int, target: Int, ratio: Float): Int {
        val inv = 1f - ratio
        val r = (Color.red(base) * inv + Color.red(target) * ratio).toInt().coerceIn(0, 255)
        val g = (Color.green(base) * inv + Color.green(target) * ratio).toInt().coerceIn(0, 255)
        val b = (Color.blue(base) * inv + Color.blue(target) * ratio).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    private fun dp(context: Context, value: Float): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            context.resources.displayMetrics,
        ).toInt().coerceAtLeast(1)

    private data class PillPalette(
        val surfaceColor: Int,
        val strokeColor: Int,
        val primaryTextColor: Int,
        val secondaryTextColor: Int,
        val rippleColor: Int,
        val chipInkColor: Int,
    )

    private data class PillViewRefs(
        val isIsland: Boolean,
        val root: FrameLayout,
        val pill: LinearLayout,
        val badgeBackground: GradientDrawable,
        val badgeIcon: ImageView,
        val sourceView: TextView,
        val otpView: TextView,
        val copyContainer: View,
    )
}
