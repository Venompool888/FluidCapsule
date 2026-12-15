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
import io.github.venompool888.fluidcapsule.ui.motion.isReducedMotion
import io.github.venompool888.fluidcapsule.ui.motion.setNativeAnimationFrameRate
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Hardware-accelerated circular progress ring for Dynamic Island & Live Capsule overlays.
 * Uses native display refresh rate hints (60/90/120Hz+) and supports both Samsung Luminous
 * multi-stop glow shaders and Pixel Minimal clean flat Material strokes.
 */
enum class RingVisualStyle {
    LUMINOUS,
    MINIMAL,
}

class CircularProgressRingView(context: Context) : View(context), Choreographer.FrameCallback {
    private companion object {
        val FLUID_PROGRESS_SPRING = SpringConfig(dampingRatio = 0.92f, stiffness = 110f)
        val TERMINAL_SNAP_SPRING = Motion.SnappyConfig
        const val COMPLETED_EMERALD_PRIMARY = 0xFF34D399.toInt()
        const val COMPLETED_EMERALD_SECONDARY = 0xFF6EE7B7.toInt()
        const val COMPLETED_EMERALD_HIGHLIGHT = 0xFFD1FAE5.toInt()
        const val FAILED_CORAL_PRIMARY = 0xFFF87171.toInt()
        const val FAILED_CORAL_SECONDARY = 0xFFFCA5A5.toInt()
        const val FAILED_CORAL_HIGHLIGHT = 0xFFFEE2E2.toInt()
    }

    private val arcBounds = RectF()
    private val shaderMatrix = Matrix()

    private var trackColor = Color.argb(64, 255, 255, 255)
    private var primaryColor = 0xFF38BDF8.toInt()
    private var secondaryColor = 0xFF818CF8.toInt()
    private var highlightColor = 0xFFE0F2FE.toInt()
    private var labelColor = Color.WHITE
    private var successColor = COMPLETED_EMERALD_PRIMARY
    private var failureColor = FAILED_CORAL_PRIMARY

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = trackColor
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
        color = labelColor
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private var currentStatus = DownloadStatus.ACTIVE
    private var currentIndeterminate = false
    private var centerText = ""
    private var visualStyle = RingVisualStyle.LUMINOUS

    private var displayFraction = 0f
    private var targetFraction = 0f
    private var fractionVelocity = 0f

    private var indeterminateAngle = -90f
    private var shimmerPhase = 0f
    private var runningLoop = false
    private var lastFrameNanos = 0L

    private var cachedCenterX = -1f
    private var cachedCenterY = -1f
    private var cachedShaderStartColor = 0
    private var cachedShaderMidColor = 0
    private var cachedShaderEndColor = 0
    private var cachedSweepShader: SweepGradient? = null

    fun configureColors(
        trackColor: Int,
        progressColor: Int,
        labelColor: Int,
        successColor: Int = COMPLETED_EMERALD_PRIMARY,
        failureColor: Int = FAILED_CORAL_PRIMARY,
    ) {
        val secondary = AppVisualStyleResolver.extractVibrantPalette(IntArray(0), progressColor).secondaryColor
        val highlight = AppVisualStyleResolver.extractVibrantPalette(IntArray(0), secondary).highlightColor
        configurePalette(
            trackColor = trackColor,
            primaryColor = progressColor,
            secondaryColor = secondary,
            highlightColor = highlight,
            labelColor = labelColor,
            successColor = successColor,
            failureColor = failureColor,
        )
    }

    fun configurePalette(
        trackColor: Int,
        primaryColor: Int,
        secondaryColor: Int,
        highlightColor: Int,
        labelColor: Int,
        successColor: Int = COMPLETED_EMERALD_PRIMARY,
        failureColor: Int = FAILED_CORAL_PRIMARY,
    ) {
        this.trackColor = trackColor
        this.primaryColor = primaryColor
        this.secondaryColor = secondaryColor
        this.highlightColor = highlightColor
        this.labelColor = labelColor
        this.successColor = successColor
        this.failureColor = failureColor
        trackPaint.color = trackColor
        textPaint.color = labelColor
        invalidateCachedShader()
        invalidate()
    }

    fun setVisualStyle(style: RingVisualStyle) {
        if (visualStyle == style) return
        visualStyle = style
        invalidateCachedShader()
        if (!needsAnimationFrame()) {
            stopAnimationLoop()
        } else if (isAttachedToWindow) {
            startAnimationLoop()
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
        val prevStatus = currentStatus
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

        if (prevStatus != status) {
            invalidateCachedShader()
        }

        if (!animate || isReducedMotion(context)) {
            displayFraction = targetFraction
            fractionVelocity = 0f
            stopAnimationLoop()
            invalidate()
            return
        }

        if (needsAnimationFrame()) {
            startAnimationLoop()
        } else {
            stopAnimationLoop()
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        if (size <= 0f) return

        val isMinimal = visualStyle == RingVisualStyle.MINIMAL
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

        // Base track ring
        canvas.drawOval(arcBounds, trackPaint)

        // Resolve active state colors
        val c1: Int
        val c2: Int
        val c3: Int
        when (currentStatus) {
            DownloadStatus.COMPLETED -> {
                c1 = successColor
                c2 = COMPLETED_EMERALD_SECONDARY
                c3 = COMPLETED_EMERALD_HIGHLIGHT
            }
            DownloadStatus.FAILED -> {
                c1 = failureColor
                c2 = FAILED_CORAL_SECONDARY
                c3 = FAILED_CORAL_HIGHLIGHT
            }
            DownloadStatus.ACTIVE -> {
                c1 = primaryColor
                c2 = secondaryColor
                c3 = highlightColor
            }
        }

        val startAngle: Float
        val sweepAngle: Float
        if (currentIndeterminate) {
            startAngle = indeterminateAngle
            sweepAngle = 92f + 26f * sin(Math.toRadians(indeterminateAngle.toDouble())).toFloat()
        } else {
            startAngle = -90f
            sweepAngle = (displayFraction.coerceIn(0f, 1f) * 360f)
        }

        if (sweepAngle > 0.5f) {
            if (visualStyle == RingVisualStyle.MINIMAL) {
                progressPaint.shader = null
                progressPaint.color = c1
                progressPaint.alpha = 255
                canvas.drawArc(arcBounds, startAngle, sweepAngle, false, progressPaint)
            } else {
                val shader = ensureSweepShader(cx, cy, c1, c2, c3)
                val rotationDegrees = if (currentStatus == DownloadStatus.ACTIVE && !currentIndeterminate) {
                    startAngle + shimmerPhase * 360f
                } else {
                    startAngle
                }
                shaderMatrix.setRotate(rotationDegrees, cx, cy)
                shader.setLocalMatrix(shaderMatrix)

                // Dual-pass hardware-accelerated soft glow halo
                glowPaint.shader = shader
                glowPaint.alpha = if (currentStatus == DownloadStatus.ACTIVE) 68 else 48
                canvas.drawArc(arcBounds, startAngle, sweepAngle, false, glowPaint)

                // Crisp luminous foreground arc
                progressPaint.shader = shader
                progressPaint.alpha = 255
                canvas.drawArc(arcBounds, startAngle, sweepAngle, false, progressPaint)

                // Glowing tip orb while actively downloading
                if (currentStatus == DownloadStatus.ACTIVE && sweepAngle in 4f..358f) {
                    val tipRad = Math.toRadians((startAngle + sweepAngle).toDouble())
                    val tipX = cx + radius * cos(tipRad).toFloat()
                    val tipY = cy + radius * sin(tipRad).toFloat()
                    tipHaloPaint.color = withAlpha(c3, 0x7A)
                    canvas.drawCircle(tipX, tipY, strokeWidth * 1.05f, tipHaloPaint)
                    canvas.drawCircle(tipX, tipY, strokeWidth * 0.52f, tipCorePaint)
                }
            }
        }

        if (centerText.isNotEmpty()) {
            val scaledTextSize = when {
                centerText.length >= 4 -> size * 0.23f
                centerText.length == 3 -> size * 0.27f
                else -> size * 0.31f
            }.coerceAtLeast(8f)
            textPaint.textSize = scaledTextSize
            val baselineY = cy - (textPaint.descent() + textPaint.ascent()) * 0.5f
            canvas.drawText(centerText, cx, baselineY, textPaint)
        }
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!runningLoop) return
        val dtSeconds = if (lastFrameNanos == 0L) {
            1f / 120f
        } else {
            ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(1f / 240f, 0.05f)
        }
        lastFrameNanos = frameTimeNanos

        if (currentIndeterminate) {
            indeterminateAngle = (indeterminateAngle + dtSeconds * 270f) % 360f
        } else {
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
        }

        if (visualStyle == RingVisualStyle.LUMINOUS && currentStatus == DownloadStatus.ACTIVE) {
            shimmerPhase = (shimmerPhase + dtSeconds * 0.42f) % 1f
        }

        invalidate()

        if (needsAnimationFrame()) {
            Choreographer.getInstance().postFrameCallback(this)
        } else {
            displayFraction = targetFraction
            fractionVelocity = 0f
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

    private fun needsAnimationFrame(): Boolean {
        if (isReducedMotion(context)) return false
        if (visualStyle == RingVisualStyle.LUMINOUS && currentStatus == DownloadStatus.ACTIVE) return true
        if (visualStyle == RingVisualStyle.MINIMAL && currentIndeterminate) return true
        return abs(displayFraction - targetFraction) > 0.0015f || abs(fractionVelocity) > 0.01f
    }

    private fun startAnimationLoop() {
        if (runningLoop) return
        runningLoop = true
        lastFrameNanos = 0L
        setNativeAnimationFrameRate(true)
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun stopAnimationLoop() {
        if (!runningLoop) return
        runningLoop = false
        lastFrameNanos = 0L
        setNativeAnimationFrameRate(false)
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun onDetachedFromWindow() {
        stopAnimationLoop()
        super.onDetachedFromWindow()
    }

    private fun withAlpha(argb: Int, alpha: Int): Int {
        return (alpha.coerceIn(0, 255) shl 24) or (argb and 0x00FFFFFF)
    }
}
