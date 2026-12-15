package io.github.venompool888.fluidcapsule.overlay

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.graphics.drawable.RippleDrawable
import android.view.ViewOutlineProvider
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.DisplayCutout
import android.view.Gravity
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
import io.github.venompool888.fluidcapsule.action.OpenOriginalActivity
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.DownloadStatus
import io.github.venompool888.fluidcapsule.keepalive.KeepAliveAccessibilityService
import io.github.venompool888.fluidcapsule.settings.DownloadRingMode
import io.github.venompool888.fluidcapsule.settings.ResolvedCapsuleSkin
import io.github.venompool888.fluidcapsule.settings.UserSettings
import io.github.venompool888.fluidcapsule.settings.activeLocale
import io.github.venompool888.fluidcapsule.ui.motion.Motion
import io.github.venompool888.fluidcapsule.ui.motion.ViewSpringProperty
import io.github.venompool888.fluidcapsule.ui.motion.ViewSpringTarget
import io.github.venompool888.fluidcapsule.ui.motion.animateColorArgb
import io.github.venompool888.fluidcapsule.ui.motion.animateSprings
import io.github.venompool888.fluidcapsule.ui.motion.applyNativeRefreshRate
import io.github.venompool888.fluidcapsule.ui.motion.cancelSprings
import io.github.venompool888.fluidcapsule.ui.motion.isReducedMotion
import io.github.venompool888.fluidcapsule.ui.motion.performTickHaptic
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

internal object DownloadCapsuleOverlayController {
    private const val COMPLETED_HOLD_MS = 1_800L
    private const val FAILED_HOLD_MS = 2_200L
    private const val PITCH_BLACK = 0xFF000000.toInt()
    private const val ISLAND_STROKE_COLOR = 0x29FFFFFF
    private const val ISLAND_RIPPLE_COLOR = 0x26FFFFFF
    private const val ISLAND_SECONDARY_COLOR = 0xB8FFFFFF.toInt()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val mutedOverlayEventIds = ConcurrentHashMap.newKeySet<String>()

    private var activeViewRef: WeakReference<View>? = null
    private var activeRefs: DownloadPillRefs? = null
    @Volatile
    private var activeEventId: String? = null
    private var activeEvent: CapsuleEvent? = null
    private var activePresentation: DownloadOverlayPresentation? = null
    private var activeIsIsland: Boolean = false
    private var activeSkin: ResolvedCapsuleSkin? = null
    private var currentBadgeColor: Int = 0
    private var badgeColorAnimator: android.animation.ValueAnimator? = null
    private var currentStrokeColor: Int = 0
    private var strokeColorAnimator: android.animation.ValueAnimator? = null
    private var terminalDismissRunnable: Runnable? = null

    private var onUserDismissedCallback: ((String) -> Unit)? = null
    private var onTerminalFinishedCallback: ((String) -> Unit)? = null
    private var onScreenOffCallback: ((String) -> Unit)? = null

    private var screenOffReceiver: BroadcastReceiver? = null
    private var screenOffAppContext: Context? = null

    fun isActiveForEvent(eventId: String): Boolean = activeEventId == eventId

    fun isMuted(eventId: String, sessionId: Long): Boolean =
        muteKey(eventId, sessionId) in mutedOverlayEventIds

    fun clearMuted(eventId: String) {
        mutedOverlayEventIds.removeIf { it == eventId || it.startsWith("$eventId#") }
    }

    private fun muteKey(eventId: String, sessionId: Long): String = "$eventId#$sessionId"

    fun evaluatePresentation(
        context: Context,
        event: CapsuleEvent,
    ): DownloadOverlayPresentation? {
        val appContext = context.applicationContext
        val keyguardLocked = appContext.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked ?: false
        val isInteractive = appContext.getSystemService(PowerManager::class.java)?.isInteractive ?: true
        val sessionId = event.downloadProgress?.sessionId ?: 0L
        return DownloadOverlayPolicy.evaluate(
            event = event,
            downloadCapsuleEnabled = UserSettings.downloadCapsuleEnabled(appContext),
            canDrawOverlays = Settings.canDrawOverlays(appContext),
            hasAccessibilityOverlay = KeepAliveAccessibilityService.activeInstance() != null,
            isKeyguardLocked = keyguardLocked,
            isInteractive = isInteractive,
            isMutedForEvent = isMuted(event.eventId, sessionId),
            ringMode = UserSettings.downloadRingMode(appContext),
            locale = context.activeLocale(),
        )
    }

    fun showOrUpdate(
        context: Context,
        event: CapsuleEvent,
        presentation: DownloadOverlayPresentation,
        onUserDismissed: (String) -> Unit = {},
        onTerminalFinished: (String) -> Unit = {},
        onShowFailed: (String) -> Unit = {},
    ) {
        val appContext = context.applicationContext
        mainHandler.post {
            showOrUpdateOnMainThread(
                appContext = appContext,
                event = event,
                presentation = presentation,
                onUserDismissed = onUserDismissed,
                onTerminalFinished = onTerminalFinished,
                onShowFailed = onShowFailed,
            )
        }
    }

    fun triggerCompletionMorph(
        context: Context,
        eventId: String,
        onTerminalFinished: (String) -> Unit = {},
    ) {
        val appContext = context.applicationContext
        mainHandler.post {
            val refs = activeRefs ?: return@post
            if (activeViewRef?.get() !== refs.root || activeEventId != eventId) return@post
            val current = activePresentation ?: return@post
            val updated = current.copy(
                status = DownloadStatus.COMPLETED,
                etaLabel = appContext.getString(R.string.overlay_dl_done_eta),
                ringCenterLabel = "✓",
                fraction = 1f,
                indeterminate = false,
                canToggleRingMode = false,
            )
            onTerminalFinishedCallback = onTerminalFinished
            applyPresentationToViews(appContext, refs, updated, animate = true)
            scheduleTerminalDismiss(refs.root, eventId, COMPLETED_HOLD_MS)
        }
    }

    fun dismiss(eventId: String? = null) {
        mainHandler.post {
            dismissInternal(eventId)
        }
    }

    private fun dismissInternal(eventId: String?) {
        val view = activeViewRef?.get() ?: return
        if (eventId != null && eventId != activeEventId) return
        animateOutAndRemove(view, isIsland = activeIsIsland)
    }

    private fun showOrUpdateOnMainThread(
        appContext: Context,
        event: CapsuleEvent,
        presentation: DownloadOverlayPresentation,
        onUserDismissed: (String) -> Unit,
        onTerminalFinished: (String) -> Unit,
        onShowFailed: (String) -> Unit,
    ) {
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
        val effectivePresentation = if (resolvedMode == presentation.surfaceMode) {
            presentation
        } else {
            presentation.copy(surfaceMode = resolvedMode)
        }

        val existingRoot = activeViewRef?.get()
        val existingRefs = activeRefs
        val targetIsIsland = resolvedMode == DownloadOverlaySurfaceMode.ACCESSIBILITY_ISLAND
        val targetSkin = UserSettings.resolvedCapsuleSkin(appContext)

        if (existingRoot != null &&
            existingRefs != null &&
            activeEventId == effectivePresentation.eventId &&
            activeIsIsland == targetIsIsland &&
            activeSkin == targetSkin
        ) {
            activeEvent = event
            onUserDismissedCallback = onUserDismissed
            onTerminalFinishedCallback = onTerminalFinished
            onScreenOffCallback = onUserDismissed
            applyPresentationToViews(appContext, existingRefs, effectivePresentation, animate = true)
            handleTerminalScheduling(existingRoot, effectivePresentation)
            return
        }

        val hostContext: Context = service ?: appContext
        val windowManager = hostContext.getSystemService(WindowManager::class.java)
        if (windowManager == null) {
            onShowFailed(effectivePresentation.eventId)
            return
        }
        removeOverlayImmediate()

        val (refs, params) = if (targetIsIsland) {
            val spec = computeDynamicIslandSpec(hostContext, windowManager)
            val initialTokens = OverlaySkinPalette.forDownload(
                context = appContext,
                skin = targetSkin,
                isIsland = true,
                status = effectivePresentation.status,
                hasFullColorIcon = false,
                dynamicPalette = AppVisualStyleResolver.extractVibrantPalette(
                    IntArray(0),
                    effectivePresentation.accentColor,
                ),
                presentationAccentColor = effectivePresentation.accentColor,
            )
            buildDynamicIslandView(hostContext, effectivePresentation, event.sourceSmallIcon, spec, initialTokens) to
                buildAccessibilityIslandLayoutParams(hostContext, spec)
        } else {
            val initialTokens = OverlaySkinPalette.forDownload(
                context = appContext,
                skin = targetSkin,
                isIsland = false,
                status = effectivePresentation.status,
                hasFullColorIcon = false,
                dynamicPalette = AppVisualStyleResolver.extractVibrantPalette(
                    IntArray(0),
                    effectivePresentation.accentColor,
                ),
                presentationAccentColor = effectivePresentation.accentColor,
            )
            buildFallbackPillView(appContext, effectivePresentation, event.sourceSmallIcon, initialTokens) to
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
        activeRefs = refs
        activeEventId = effectivePresentation.eventId
        activeEvent = event
        activePresentation = effectivePresentation
        activeIsIsland = refs.isIsland
        activeSkin = targetSkin
        currentBadgeColor = 0
        currentStrokeColor = 0
        onUserDismissedCallback = onUserDismissed
        onTerminalFinishedCallback = onTerminalFinished
        onScreenOffCallback = onUserDismissed

        registerScreenOffReceiver(appContext)
        applyPresentationToViews(appContext, refs, effectivePresentation, animate = false)
        bindTouchInteractions(appContext, refs)
        animateEntrance(appContext, refs)
        handleTerminalScheduling(refs.root, effectivePresentation)
    }

    private fun handleTerminalScheduling(root: View, presentation: DownloadOverlayPresentation) {
        when (presentation.status) {
            DownloadStatus.ACTIVE -> {
                terminalDismissRunnable?.let(mainHandler::removeCallbacks)
                terminalDismissRunnable = null
            }
            DownloadStatus.COMPLETED -> scheduleTerminalDismiss(root, presentation.eventId, COMPLETED_HOLD_MS)
            DownloadStatus.FAILED -> scheduleTerminalDismiss(root, presentation.eventId, FAILED_HOLD_MS)
        }
    }

    private fun scheduleTerminalDismiss(root: View, eventId: String, delayMs: Long) {
        terminalDismissRunnable?.let(mainHandler::removeCallbacks)
        val runnable = Runnable {
            if (activeViewRef?.get() === root && activeEventId == eventId) {
                val finishedCb = onTerminalFinishedCallback
                animateOutAndRemove(root, isIsland = activeIsIsland) {
                    finishedCb?.invoke(eventId)
                }
            }
        }
        terminalDismissRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun applyPresentationToViews(
        appContext: Context,
        refs: DownloadPillRefs,
        presentation: DownloadOverlayPresentation,
        animate: Boolean,
    ) {
        activePresentation = presentation
        val sourceEvent = activeEvent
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

        bindIconToRefs(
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

        if (currentBadgeColor != nextBadgeColor) {
            badgeColorAnimator = animateColorArgb(
                context = appContext,
                fromColor = currentBadgeColor.takeIf { it != 0 } ?: nextBadgeColor,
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
            currentBadgeColor = nextBadgeColor
        } else if (usesStroke) {
            refs.badgeBackground.setColor(tokens.badgeFillColor)
            refs.badgeBackground.setStroke(badgeStrokePx, nextBadgeColor)
        } else {
            refs.badgeBackground.setStroke(0, Color.TRANSPARENT)
            refs.badgeBackground.setColor(nextBadgeColor)
        }

        val nextStrokeColor = tokens.pillStrokeColor
        val pillStrokePx = dp(appContext, tokens.pillStrokeWidthDp)
        if (currentStrokeColor != nextStrokeColor) {
            strokeColorAnimator = animateColorArgb(
                context = appContext,
                fromColor = currentStrokeColor.takeIf { it != 0 } ?: nextStrokeColor,
                toColor = nextStrokeColor,
                previous = strokeColorAnimator,
            ) { color ->
                refs.pillShape.setStroke(pillStrokePx, color)
            }
            currentStrokeColor = nextStrokeColor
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

        refs.ringView.setState(
            status = presentation.status,
            fraction = presentation.fraction,
            indeterminate = presentation.indeterminate,
            centerLabel = presentation.ringCenterLabel,
            animate = animate,
        )
    }

    private fun bindIconToRefs(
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

    private fun animateEntrance(appContext: Context, refs: DownloadPillRefs) {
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
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun bindTouchInteractions(
        appContext: Context,
        refs: DownloadPillRefs,
    ) {
        val touchSlop = ViewConfiguration.get(appContext).scaledTouchSlop.toFloat()
        val swipeThresholdPx = dp(appContext, 24f).toFloat()
        val dismissFlingVelocityPx = dp(appContext, 420f).toFloat()
        val ringHitPaddingPx = dp(appContext, 8f)
        val ringRect = Rect()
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

        refs.pill.setOnTouchListener { view, event ->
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

                    val currentPres = activePresentation
                    if (!dragging && currentPres != null) {
                        view.animateSprings(
                            ViewSpringTarget(ViewSpringProperty.SCALE_X, 1f, Motion.SnappyConfig),
                            ViewSpringTarget(ViewSpringProperty.SCALE_Y, 1f, Motion.SnappyConfig),
                        )
                        if (currentPres.canToggleRingMode && isInsideRing(event.rawX, event.rawY)) {
                            handleRingModeToggle(appContext, refs)
                        } else {
                            handleOpenSourceApp(appContext, currentPres)
                        }
                    } else if (view.translationY < -swipeThresholdPx || velocityY < -dismissFlingVelocityPx) {
                        val dismissedEventId = currentPres?.eventId
                        val dismissedSessionId = currentPres?.sessionId ?: 0L
                        val dismissedCb = onUserDismissedCallback
                        if (dismissedEventId != null) {
                            mutedOverlayEventIds.add(muteKey(dismissedEventId, dismissedSessionId))
                        }
                        animateOutAndRemove(
                            targetRoot = refs.root,
                            isSwipeDismiss = true,
                            isIsland = refs.isIsland,
                            initialVelocityY = velocityY,
                        )
                        if (dismissedEventId != null) {
                            dismissedCb?.invoke(dismissedEventId)
                        }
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

    private fun handleRingModeToggle(appContext: Context, refs: DownloadPillRefs) {
        val currentMode = UserSettings.downloadRingMode(appContext)
        val nextMode = if (currentMode == DownloadRingMode.PERCENT) {
            DownloadRingMode.SIZE
        } else {
            DownloadRingMode.PERCENT
        }
        UserSettings.setDownloadRingMode(appContext, nextMode)
        refs.pill.performTickHaptic()
        val event = activeEvent ?: return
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
        applyPresentationToViews(appContext, refs, refreshed, animate = true)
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

    private fun animateOutAndRemove(
        targetRoot: View,
        isSwipeDismiss: Boolean = false,
        isIsland: Boolean = false,
        initialVelocityY: Float = 0f,
        onAfterRemoved: (() -> Unit)? = null,
    ) {
        terminalDismissRunnable?.let(mainHandler::removeCallbacks)
        terminalDismissRunnable = null
        badgeColorAnimator?.cancel()
        badgeColorAnimator = null
        strokeColorAnimator?.cancel()
        strokeColorAnimator = null
        if (activeViewRef?.get() !== targetRoot) return

        if (isReducedMotion(targetRoot.context)) {
            removeOverlayImmediate()
            onAfterRemoved?.invoke()
            return
        }

        val pill = (targetRoot as? FrameLayout)?.getChildAt(0) ?: targetRoot
        val onSettled = {
            if (activeViewRef?.get() === targetRoot) {
                removeOverlayImmediate()
                onAfterRemoved?.invoke()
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
        terminalDismissRunnable?.let(mainHandler::removeCallbacks)
        terminalDismissRunnable = null
        badgeColorAnimator?.cancel()
        badgeColorAnimator = null
        strokeColorAnimator?.cancel()
        strokeColorAnimator = null
        unregisterScreenOffReceiver()

        val view = activeViewRef?.get()
        activeViewRef = null
        activeRefs = null
        activeEventId = null
        activeEvent = null
        activePresentation = null
        activeIsIsland = false
        activeSkin = null
        currentBadgeColor = 0
        currentStrokeColor = 0
        onUserDismissedCallback = null
        onTerminalFinishedCallback = null
        onScreenOffCallback = null

        if (view != null) {
            ((view as? FrameLayout)?.getChildAt(0) ?: view).cancelSprings()
            val wm = view.context.getSystemService(WindowManager::class.java)
            if (wm != null) {
                runCatching { wm.removeViewImmediate(view) }
            }
        }
    }

    private fun registerScreenOffReceiver(appContext: Context) {
        if (screenOffReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SCREEN_OFF) {
                    val eventId = activeEventId
                    val cb = onScreenOffCallback
                    removeOverlayImmediate()
                    if (eventId != null) {
                        cb?.invoke(eventId)
                    }
                }
            }
        }
        val registered = runCatching {
            appContext.registerReceiver(receiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
            true
        }.getOrDefault(false)
        if (registered) {
            screenOffReceiver = receiver
            screenOffAppContext = appContext
        }
    }

    private fun unregisterScreenOffReceiver() {
        val receiver = screenOffReceiver ?: return
        val ctx = screenOffAppContext
        screenOffReceiver = null
        screenOffAppContext = null
        if (ctx != null) {
            runCatching { ctx.unregisterReceiver(receiver) }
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
        presentation: DownloadOverlayPresentation,
        sourceSmallIcon: Icon?,
        spec: DynamicIslandLayoutSpec,
        initialTokens: DownloadOverlaySkinTokens,
    ): DownloadPillRefs {
        val root = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            setPadding(dp(context, 12f), dp(context, 4f), dp(context, 12f), dp(context, 10f))
        }

        val islandShape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, 999f).toFloat()
            setColor(initialTokens.pillSurfaceColor)
            setStroke(dp(context, initialTokens.pillStrokeWidthDp), initialTokens.pillStrokeColor)
        }
        val rippleBackground = RippleDrawable(
            ColorStateList.valueOf(initialTokens.pillRippleColor),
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

        val badgeSize = dp(context, 24f)
        val leftConcentricPad = ((spec.islandHeightPx - badgeSize) / 2).coerceAtLeast(dp(context, 6f))
        val leftWing = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setPadding(leftConcentricPad, 0, dp(context, 4f), 0)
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
        badgeContainer.addView(
            badgeIcon,
            FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER),
        )
        leftWing.addView(badgeContainer, LinearLayout.LayoutParams(badgeSize, badgeSize))

        val leftTextColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val appLabelView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            includeFontPadding = false
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dp(context, 72f)
            text = presentation.sourceLabel?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.overlay_dl_default_title)
        }
        val etaView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            fontFeatureSettings = "tnum"
            includeFontPadding = false
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dp(context, 72f)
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

        val ringSize = (spec.islandHeightPx - dp(context, 8f)).coerceIn(dp(context, 26f), dp(context, 32f))
        val rightConcentricPad = ((spec.islandHeightPx - ringSize) / 2).coerceAtLeast(dp(context, 4f))
        val rightWing = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            setPadding(dp(context, 4f), 0, rightConcentricPad, 0)
        }
        val secondaryView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            fontFeatureSettings = "tnum"
            setTextColor(ISLAND_SECONDARY_COLOR)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dp(context, 64f)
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
            val stableMinWing = dp(context, 96f).coerceAtMost(spec.maxWingWidthPx)
            val wingWidth = maxOf(
                stableMinWing,
                dp(context, 106f).coerceAtMost(spec.maxWingWidthPx),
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

    private fun buildFallbackPillView(
        context: Context,
        presentation: DownloadOverlayPresentation,
        sourceSmallIcon: Icon?,
        tokens: DownloadOverlaySkinTokens,
    ): DownloadPillRefs {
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
            setColor(tokens.pillSurfaceColor)
            setStroke(dp(context, tokens.pillStrokeWidthDp), tokens.pillStrokeColor)
        }
        val rippleBackground = RippleDrawable(
            ColorStateList.valueOf(tokens.pillRippleColor),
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
            setPadding(dp(context, 8f), dp(context, 7f), dp(context, 10f), dp(context, 7f))
            isClickable = true
            isFocusable = false
        }

        val badgeBackground = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(tokens.badgeFillColor)
        }
        val badgeContainer = FrameLayout(context).apply {
            background = badgeBackground
            outlineProvider = ViewOutlineProvider.BACKGROUND
            clipToOutline = true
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
        badgeContainer.addView(
            badgeIcon,
            FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER),
        )
        val badgeSize = dp(context, 32f)
        pill.addView(badgeContainer, LinearLayout.LayoutParams(badgeSize, badgeSize))

        val textColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(tokens.titleColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dp(context, 150f)
            text = presentation.title
        }
        val etaView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            fontFeatureSettings = "tnum"
            setTextColor(tokens.etaColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dp(context, 150f)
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
        val ringView = CircularProgressRingView(context)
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

    private data class DownloadPillRefs(
        val isIsland: Boolean,
        val root: FrameLayout,
        val pill: LinearLayout,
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
