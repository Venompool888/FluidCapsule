package io.github.venompool888.fluidcapsule.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.view.Choreographer
import android.view.View
import io.github.venompool888.fluidcapsule.core.DownloadStatus
import io.github.venompool888.fluidcapsule.ui.motion.Motion
import io.github.venompool888.fluidcapsule.ui.motion.SpringConfig
import io.github.venompool888.fluidcapsule.ui.motion.SpringSolver
import io.github.venompool888.fluidcapsule.ui.motion.setAnimationFrameRateHint
import io.github.venompool888.fluidcapsule.ui.motion.setNativeAnimationFrameRate
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Visual style for [CircularProgressRingView].
 */
enum class RingVisualStyle {
    LUMINOUS,
    MINIMAL,
}

internal data class RingPalette(
    val trackColor: Int = 0x40FFFFFF,
    val primaryColor: Int = 0xFF38BDF8.toInt(),
    val secondaryColor: Int = 0xFF818CF8.toInt(),
    val highlightColor: Int = 0xFFE0F2FE.toInt(),
    val labelColor: Int = Color.WHITE,
    val successColor: Int = CircularProgressRingState.COMPLETED_EMERALD_PRIMARY,
    val failureColor: Int = CircularProgressRingState.FAILED_CORAL_PRIMARY,
)

internal enum class RingFrameRateMode {
    NONE,
    LOW_30FPS,
    HIGH_NATIVE,
}

internal data class RingPaletteUpdateResult(
    val changed: Boolean,
    val shaderInvalidated: Boolean,
)

internal data class RingStateUpdateResult(
    val needsRedraw: Boolean,
    val needsAnimationFrame: Boolean,
    val shaderInvalidated: Boolean,
)

internal data class RingFrameStepResult(
    val shouldRedraw: Boolean,
    val continueLoop: Boolean,
    val frameRateMode: RingFrameRateMode,
)

/**
 * Pure, JVM-testable state and animation scheduler for [CircularProgressRingView].
 *
 * Invariants:
 * 1. Palette updates with identical colors are strict no-ops (no shader rebuild or redraw).
 * 2. When determinate download progress settles and the brief advance shimmer pulse finishes,
 *    [needsAnimationFrame] returns false and the Choreographer loop stops (0Hz when idle).
 * 3. Shimmer pulse tail and indeterminate spin throttle redraws to ~30fps instead of 120Hz.
 * 4. Reduced motion snaps immediately and never schedules animation frames.
 */
internal class CircularProgressRingState {
    companion object {
        val FLUID_PROGRESS_SPRING = SpringConfig(dampingRatio = 0.92f, stiffness = 110f)
        val TERMINAL_SNAP_SPRING = Motion.SnappyConfig
        const val COMPLETED_EMERALD_PRIMARY = 0xFF34D399.toInt()
        const val COMPLETED_EMERALD_SECONDARY = 0xFF6EE7B7.toInt()
        const val COMPLETED_EMERALD_HIGHLIGHT = 0xFFD1FAE5.toInt()
        const val FAILED_CORAL_PRIMARY = 0xFFF87171.toInt()
        const val FAILED_CORAL_SECONDARY = 0xFFFCA5A5.toInt()
        const val FAILED_CORAL_HIGHLIGHT = 0xFFFEE2E2.toInt()

        const val FRACTION_SETTLE_THRESHOLD = 0.0015f
        const val VELOCITY_SETTLE_THRESHOLD = 0.01f
        const val PROGRESS_ADVANCE_SHIMMER_THRESHOLD = 0.002f
        const val SHIMMER_PULSE_DURATION_SEC = 0.75f
        const val LOW_FPS_TARGET_HZ = 30f
        // 30ms cadence threshold locks cleanly to 30fps on 60/90/120Hz panels without
        // missing a 4-VSYNC boundary due to sub-millisecond jitter (4 * 8.333ms = 33.33ms).
        const val LOW_FPS_FRAME_INTERVAL_NANOS = 30_000_000L
        private const val SHIMMER_CYCLES_PER_SEC = 0.42f
        private const val INDETERMINATE_DEG_PER_SEC = 270f
    }

    var palette: RingPalette = RingPalette()
        private set

    var currentStatus: DownloadStatus = DownloadStatus.ACTIVE
        private set

    var currentIndeterminate: Boolean = false
        private set

    var centerText: String = ""
        private set

    var visualStyle: RingVisualStyle = RingVisualStyle.LUMINOUS
        private set

    var displayFraction: Float = 0f
        private set

    var targetFraction: Float = 0f
        private set

    var fractionVelocity: Float = 0f
        private set

    var indeterminateAngle: Float = -90f
        private set

    var shimmerPhase: Float = 0f
        private set

    var shimmerRemainingSec: Float = 0f
        private set

    private var lastStepNanos: Long = 0L
    private var lastRenderedNanos: Long = 0L

    fun configurePalette(next: RingPalette): RingPaletteUpdateResult {
        if (palette == next) {
            return RingPaletteUpdateResult(changed = false, shaderInvalidated = false)
        }
        val prev = palette
        val shaderChanged = prev.primaryColor != next.primaryColor ||
            prev.secondaryColor != next.secondaryColor ||
            prev.highlightColor != next.highlightColor ||
            prev.successColor != next.successColor ||
            prev.failureColor != next.failureColor
        palette = next
        return RingPaletteUpdateResult(changed = true, shaderInvalidated = shaderChanged)
    }

    fun setVisualStyle(style: RingVisualStyle, reducedMotion: Boolean): RingStateUpdateResult {
        if (visualStyle == style) {
            return RingStateUpdateResult(
                needsRedraw = false,
                needsAnimationFrame = needsAnimationFrame(reducedMotion),
                shaderInvalidated = false,
            )
        }
        visualStyle = style
        if (style != RingVisualStyle.LUMINOUS) {
            shimmerRemainingSec = 0f
        }
        return RingStateUpdateResult(
            needsRedraw = true,
            needsAnimationFrame = needsAnimationFrame(reducedMotion),
            shaderInvalidated = true,
        )
    }

    fun setState(
        status: DownloadStatus,
        fraction: Float?,
        indeterminate: Boolean,
        centerLabel: String,
        animate: Boolean,
        reducedMotion: Boolean,
    ): RingStateUpdateResult {
        val prevStatus = currentStatus
        val prevIndeterminate = currentIndeterminate
        val prevLabel = centerText
        val prevTarget = targetFraction
        val prevDisplay = displayFraction

        currentStatus = status
        currentIndeterminate = indeterminate && status == DownloadStatus.ACTIVE
        centerText = centerLabel

        val resolvedTarget = when (status) {
            DownloadStatus.COMPLETED -> 1f
            DownloadStatus.FAILED -> (fraction ?: displayFraction).coerceIn(0.08f, 1f)
            DownloadStatus.ACTIVE -> if (currentIndeterminate) {
                displayFraction
            } else {
                (fraction ?: 0f).coerceIn(0f, 1f)
            }
        }
        targetFraction = resolvedTarget

        val statusChanged = prevStatus != status
        val indeterminateChanged = prevIndeterminate != currentIndeterminate
        val labelChanged = prevLabel != centerLabel
        val targetChanged = abs(resolvedTarget - prevTarget) > 0.0001f

        if (!animate || reducedMotion) {
            displayFraction = targetFraction
            fractionVelocity = 0f
            shimmerRemainingSec = 0f
            resetFrameClock()
            val displayChanged = abs(displayFraction - prevDisplay) > 0.0001f
            return RingStateUpdateResult(
                needsRedraw = statusChanged || indeterminateChanged || labelChanged || targetChanged || displayChanged,
                needsAnimationFrame = false,
                shaderInvalidated = statusChanged,
            )
        }

        if (status != DownloadStatus.ACTIVE) {
            shimmerRemainingSec = 0f
        } else if (visualStyle == RingVisualStyle.LUMINOUS &&
            !currentIndeterminate &&
            (resolvedTarget - prevTarget) >= PROGRESS_ADVANCE_SHIMMER_THRESHOLD
        ) {
            // Trigger a brief shimmer pulse only when download progress advances.
            shimmerRemainingSec = SHIMMER_PULSE_DURATION_SEC
        }

        val needsFrame = needsAnimationFrame(reducedMotion = false)
        if (!needsFrame) {
            resetFrameClock()
        }
        val needsRedraw = statusChanged || indeterminateChanged || labelChanged || targetChanged || needsFrame
        return RingStateUpdateResult(
            needsRedraw = needsRedraw,
            needsAnimationFrame = needsFrame,
            shaderInvalidated = statusChanged,
        )
    }

    fun isFractionSettled(): Boolean {
        if (currentIndeterminate) return true
        return abs(displayFraction - targetFraction) <= FRACTION_SETTLE_THRESHOLD &&
            abs(fractionVelocity) <= VELOCITY_SETTLE_THRESHOLD
    }

    fun needsAnimationFrame(reducedMotion: Boolean): Boolean {
        if (reducedMotion) return false
        if (currentIndeterminate) return true
        if (!isFractionSettled()) return true
        return visualStyle == RingVisualStyle.LUMINOUS &&
            currentStatus == DownloadStatus.ACTIVE &&
            shimmerRemainingSec > 0f
    }

    fun desiredFrameRateMode(reducedMotion: Boolean): RingFrameRateMode {
        if (!needsAnimationFrame(reducedMotion)) return RingFrameRateMode.NONE
        if (!currentIndeterminate && !isFractionSettled()) return RingFrameRateMode.HIGH_NATIVE
        return RingFrameRateMode.LOW_30FPS
    }

    fun resetFrameClock() {
        lastStepNanos = 0L
        lastRenderedNanos = 0L
    }

    fun stepFrame(frameTimeNanos: Long, reducedMotion: Boolean): RingFrameStepResult {
        if (reducedMotion) {
            displayFraction = targetFraction
            fractionVelocity = 0f
            shimmerRemainingSec = 0f
            resetFrameClock()
            return RingFrameStepResult(
                shouldRedraw = true,
                continueLoop = false,
                frameRateMode = RingFrameRateMode.NONE,
            )
        }

        val lowFpsOnly = isFractionSettled() && (currentIndeterminate || shimmerRemainingSec > 0f)
        if (lowFpsOnly &&
            lastRenderedNanos != 0L &&
            (frameTimeNanos - lastRenderedNanos) < LOW_FPS_FRAME_INTERVAL_NANOS
        ) {
            return RingFrameStepResult(
                shouldRedraw = false,
                continueLoop = true,
                frameRateMode = RingFrameRateMode.LOW_30FPS,
            )
        }

        val dtSeconds = if (lastStepNanos == 0L) {
            if (lowFpsOnly) 1f / LOW_FPS_TARGET_HZ else 1f / 60f
        } else {
            ((frameTimeNanos - lastStepNanos) / 1_000_000_000f).coerceIn(1f / 240f, 0.05f)
        }
        lastStepNanos = frameTimeNanos
        lastRenderedNanos = frameTimeNanos

        if (currentIndeterminate) {
            indeterminateAngle = (indeterminateAngle + dtSeconds * INDETERMINATE_DEG_PER_SEC) % 360f
        } else if (!isFractionSettled()) {
            val springConfig = if (currentStatus == DownloadStatus.ACTIVE) {
                FLUID_PROGRESS_SPRING
            } else {
                TERMINAL_SNAP_SPRING
            }
            val result = SpringSolver.step(
                currentValue = displayFraction,
                currentVelocity = fractionVelocity,
                targetValue = targetFraction,
                config = springConfig,
                dtSeconds = dtSeconds,
            )
            displayFraction = result.value.coerceIn(0f, 1f)
            fractionVelocity = result.velocity
            if (isFractionSettled()) {
                displayFraction = targetFraction
                fractionVelocity = 0f
            }
        }

        if (visualStyle == RingVisualStyle.LUMINOUS &&
            currentStatus == DownloadStatus.ACTIVE &&
            shimmerRemainingSec > 0f
        ) {
            shimmerPhase = (shimmerPhase + dtSeconds * SHIMMER_CYCLES_PER_SEC) % 1f
            shimmerRemainingSec = (shimmerRemainingSec - dtSeconds).coerceAtLeast(0f)
        }

        val continueLoop = needsAnimationFrame(reducedMotion = false)
        if (!continueLoop) {
            displayFraction = targetFraction
            fractionVelocity = 0f
            resetFrameClock()
        }
        return RingFrameStepResult(
            shouldRedraw = true,
            continueLoop = continueLoop,
            frameRateMode = desiredFrameRateMode(reducedMotion = false),
        )
    }
}

/**
 * Hardware-accelerated circular progress ring for Dynamic Island & Live Capsule overlays.
 * Uses transient refresh-rate hints only while animating, stops Choreographer when settled,
 * caches SweepGradient shaders across identical palette ticks, and reads reduced-motion
 * via the single-observer [OverlayReducedMotion] cache.
 */
class CircularProgressRingView(context: Context) : View(context), Choreographer.FrameCallback {
    private val ringState = CircularProgressRingState()

    private val arcBounds = RectF()
    private val shaderMatrix = Matrix()

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = ringState.palette.trackColor
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val tipHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val tipCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(242, 255, 255, 255)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ringState.palette.labelColor
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private var runningLoop = false
    private var appliedFrameRateMode = RingFrameRateMode.NONE

    private var cachedCenterX = -1f
    private var cachedCenterY = -1f
    private var cachedShaderStartColor = 0
    private var cachedShaderMidColor = 0
    private var cachedShaderEndColor = 0
    private var cachedSweepShader: SweepGradient? = null

    fun configurePalette(
        trackColor: Int,
        primaryColor: Int,
        secondaryColor: Int,
        highlightColor: Int,
        labelColor: Int,
        successColor: Int = CircularProgressRingState.COMPLETED_EMERALD_PRIMARY,
        failureColor: Int = CircularProgressRingState.FAILED_CORAL_PRIMARY,
    ) {
        val next = RingPalette(
            trackColor = trackColor,
            primaryColor = primaryColor,
            secondaryColor = secondaryColor,
            highlightColor = highlightColor,
            labelColor = labelColor,
            successColor = successColor,
            failureColor = failureColor,
        )
        val result = ringState.configurePalette(next)
        if (!result.changed) return

        trackPaint.color = trackColor
        textPaint.color = labelColor
        if (result.shaderInvalidated) {
            invalidateCachedShader()
        }
        invalidate()
    }

    fun setVisualStyle(style: RingVisualStyle) {
        val reducedMotion = OverlayReducedMotion.isReducedMotion(context)
        val result = ringState.setVisualStyle(style, reducedMotion)
        if (!result.needsRedraw) return

        if (result.shaderInvalidated) {
            invalidateCachedShader()
        }
        if (!result.needsAnimationFrame) {
            stopAnimationLoop()
        } else if (isAttachedToWindow && isShown) {
            startAnimationLoop(ringState.desiredFrameRateMode(reducedMotion))
        }
        invalidate()
    }

    fun setState(
        status: DownloadStatus,
        fraction: Float?,
        indeterminate: Boolean,
        centerLabel: String,
        animate: Boolean = true,
    ) {
        val reducedMotion = OverlayReducedMotion.isReducedMotion(context)
        val result = ringState.setState(
            status = status,
            fraction = fraction,
            indeterminate = indeterminate,
            centerLabel = centerLabel,
            animate = animate,
            reducedMotion = reducedMotion,
        )
        if (result.shaderInvalidated) {
            invalidateCachedShader()
        }
        if (result.needsAnimationFrame && isAttachedToWindow && isShown) {
            startAnimationLoop(ringState.desiredFrameRateMode(reducedMotion))
        } else if (!result.needsAnimationFrame) {
            stopAnimationLoop()
        }
        if (result.needsRedraw) {
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        if (size <= 0f) return

        val isMinimal = ringState.visualStyle == RingVisualStyle.MINIMAL
        val strokeWidth = if (isMinimal) {
            (size * 0.115f).coerceIn(2.75f, 7f)
        } else {
            (size * 0.125f).coerceIn(3f, 8f)
        }
        trackPaint.strokeWidth = strokeWidth
        progressPaint.strokeWidth = strokeWidth
        glowPaint.strokeWidth = strokeWidth * 2.35f

        val inset = strokeWidth * 1.15f
        val left = (width - size) * 0.5f + inset
        val top = (height - size) * 0.5f + inset
        val right = left + size - inset * 2f
        val bottom = top + size - inset * 2f
        if (right <= left || bottom <= top) return
        arcBounds.set(left, top, right, bottom)

        val cx = width * 0.5f
        val cy = height * 0.5f
        val radius = arcBounds.width() * 0.5f

        canvas.drawOval(arcBounds, trackPaint)

        val palette = ringState.palette
        val c1: Int
        val c2: Int
        val c3: Int
        when (ringState.currentStatus) {
            DownloadStatus.COMPLETED -> {
                c1 = palette.successColor
                c2 = CircularProgressRingState.COMPLETED_EMERALD_SECONDARY
                c3 = CircularProgressRingState.COMPLETED_EMERALD_HIGHLIGHT
            }
            DownloadStatus.FAILED -> {
                c1 = palette.failureColor
                c2 = CircularProgressRingState.FAILED_CORAL_SECONDARY
                c3 = CircularProgressRingState.FAILED_CORAL_HIGHLIGHT
            }
            DownloadStatus.ACTIVE -> {
                c1 = palette.primaryColor
                c2 = palette.secondaryColor
                c3 = palette.highlightColor
            }
        }

        val startAngle: Float
        val sweepAngle: Float
        if (ringState.currentIndeterminate) {
            startAngle = ringState.indeterminateAngle
            sweepAngle = 92f + 26f * sin(Math.toRadians(ringState.indeterminateAngle.toDouble())).toFloat()
        } else {
            startAngle = -90f
            sweepAngle = ringState.displayFraction.coerceIn(0f, 1f) * 360f
        }

        if (sweepAngle > 0.5f) {
            if (isMinimal) {
                progressPaint.shader = null
                progressPaint.color = c1
                progressPaint.alpha = 255
                canvas.drawArc(arcBounds, startAngle, sweepAngle, false, progressPaint)
            } else {
                val shader = ensureSweepShader(cx, cy, c1, c2, c3)
                val rotationDegrees = if (ringState.currentStatus == DownloadStatus.ACTIVE &&
                    !ringState.currentIndeterminate
                ) {
                    startAngle + ringState.shimmerPhase * 360f
                } else {
                    startAngle
                }
                shaderMatrix.setRotate(rotationDegrees, cx, cy)
                shader.setLocalMatrix(shaderMatrix)

                glowPaint.shader = shader
                glowPaint.alpha = if (ringState.currentStatus == DownloadStatus.ACTIVE) 68 else 48
                canvas.drawArc(arcBounds, startAngle, sweepAngle, false, glowPaint)

                progressPaint.shader = shader
                progressPaint.alpha = 255
                canvas.drawArc(arcBounds, startAngle, sweepAngle, false, progressPaint)

                if (ringState.currentStatus == DownloadStatus.ACTIVE && sweepAngle in 4f..358f) {
                    val tipRad = Math.toRadians((startAngle + sweepAngle).toDouble())
                    val tipX = cx + radius * cos(tipRad).toFloat()
                    val tipY = cy + radius * sin(tipRad).toFloat()
                    tipHaloPaint.color = withAlpha(c3, 0x7A)
                    canvas.drawCircle(tipX, tipY, strokeWidth * 1.05f, tipHaloPaint)
                    canvas.drawCircle(tipX, tipY, strokeWidth * 0.52f, tipCorePaint)
                }
            }
        }

        val label = ringState.centerText
        if (label.isNotEmpty()) {
            val scaledTextSize = when {
                label.length >= 4 -> size * 0.23f
                label.length == 3 -> size * 0.27f
                else -> size * 0.31f
            }.coerceAtLeast(8f)
            textPaint.textSize = scaledTextSize
            val baselineY = cy - (textPaint.descent() + textPaint.ascent()) * 0.5f
            canvas.drawText(label, cx, baselineY, textPaint)
        }
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!runningLoop) return
        val reducedMotion = OverlayReducedMotion.isReducedMotion(context)
        val step = ringState.stepFrame(frameTimeNanos, reducedMotion)
        if (step.shouldRedraw) {
            invalidate()
        }
        if (step.continueLoop) {
            applyFrameRateMode(step.frameRateMode)
            Choreographer.getInstance().postFrameCallback(this)
        } else {
            stopAnimationLoop()
        }
    }

    private fun ensureSweepShader(
        cx: Float,
        cy: Float,
        c1: Int,
        c2: Int,
        c3: Int,
    ): SweepGradient {
        val existing = cachedSweepShader
        if (existing != null &&
            abs(cx - cachedCenterX) < 0.5f &&
            abs(cy - cachedCenterY) < 0.5f &&
            cachedShaderStartColor == c1 &&
            cachedShaderMidColor == c2 &&
            cachedShaderEndColor == c3
        ) {
            return existing
        }
        val created = SweepGradient(
            cx,
            cy,
            intArrayOf(c1, c2, c3, c1),
            floatArrayOf(0f, 0.44f, 0.78f, 1f),
        )
        cachedCenterX = cx
        cachedCenterY = cy
        cachedShaderStartColor = c1
        cachedShaderMidColor = c2
        cachedShaderEndColor = c3
        cachedSweepShader = created
        return created
    }

    private fun invalidateCachedShader() {
        cachedSweepShader = null
    }

    private fun startAnimationLoop(mode: RingFrameRateMode) {
        applyFrameRateMode(mode)
        if (runningLoop) return
        runningLoop = true
        ringState.resetFrameClock()
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun stopAnimationLoop() {
        if (runningLoop) {
            runningLoop = false
            ringState.resetFrameClock()
            Choreographer.getInstance().removeFrameCallback(this)
        }
        applyFrameRateMode(RingFrameRateMode.NONE)
    }

    private fun applyFrameRateMode(mode: RingFrameRateMode) {
        if (appliedFrameRateMode == mode) return
        appliedFrameRateMode = mode
        when (mode) {
            RingFrameRateMode.NONE -> setNativeAnimationFrameRate(false)
            RingFrameRateMode.HIGH_NATIVE -> setNativeAnimationFrameRate(true)
            RingFrameRateMode.LOW_30FPS -> setAnimationFrameRateHint(CircularProgressRingState.LOW_FPS_TARGET_HZ)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val reducedMotion = OverlayReducedMotion.isReducedMotion(context)
        if (isShown && ringState.needsAnimationFrame(reducedMotion)) {
            startAnimationLoop(ringState.desiredFrameRateMode(reducedMotion))
        }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility != VISIBLE) {
            stopAnimationLoop()
        } else if (isAttachedToWindow) {
            val reducedMotion = OverlayReducedMotion.isReducedMotion(context)
            if (ringState.needsAnimationFrame(reducedMotion)) {
                startAnimationLoop(ringState.desiredFrameRateMode(reducedMotion))
            }
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != VISIBLE) {
            stopAnimationLoop()
        } else if (isAttachedToWindow && isShown) {
            val reducedMotion = OverlayReducedMotion.isReducedMotion(context)
            if (ringState.needsAnimationFrame(reducedMotion)) {
                startAnimationLoop(ringState.desiredFrameRateMode(reducedMotion))
            }
        }
    }

    override fun onDetachedFromWindow() {
        stopAnimationLoop()
        super.onDetachedFromWindow()
    }

    private fun withAlpha(argb: Int, alpha: Int): Int {
        return (alpha.coerceIn(0, 255) shl 24) or (argb and 0x00FFFFFF)
    }
}
