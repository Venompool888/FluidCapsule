package io.github.venompool888.fluidcapsule.overlay

import kotlin.math.abs
import kotlin.math.roundToInt

internal data class CutoutRectPx(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
)

internal data class DynamicIslandLayoutSpec(
    val hasCenteredHole: Boolean,
    val islandHeightPx: Int,
    val holeDeadZoneWidthPx: Int,
    val maxWingWidthPx: Int,
    val offsetXPx: Int,
    val pillTopYPx: Int,
)

internal object DynamicIslandGeometry {
    private const val MIN_FONT_SCALE = 0.85f
    private const val MAX_FONT_SCALE = 1.5f
    private const val BASE_ISLAND_HEIGHT_DP = 38f
    private const val FONT_HEIGHT_GROWTH_FACTOR = 0.65f
    private const val CUTOUT_PATH_TOLERANCE_PX = 4

    /**
     * Selects the top cutout rect safely without falling prey to multi-cutout path union bugs
     * (e.g., waterfall displays or dual-cutout devices where DisplayCutout.cutoutPath merges
     * cutouts from multiple edges into a full-screen bounding box).
     *
     * Always prefers [boundingRectTop]; only refines with [cutoutPathBounds] when there is
     * strictly a single bounding rect AND [boundingRectTop] is non-empty AND [cutoutPathBounds]
     * stays within [boundingRectTop].
     */
    fun selectCutoutRect(
        boundingRectTop: CutoutRectPx?,
        boundingRectCount: Int,
        cutoutPathBounds: CutoutRectPx?,
    ): CutoutRectPx? {
        val validTop = boundingRectTop?.takeIf { it.right > it.left && it.bottom > it.top }
            ?: return null
        if (boundingRectCount == 1 && cutoutPathBounds != null) {
            val validPath = cutoutPathBounds.takeIf {
                it.right > it.left &&
                    it.bottom > it.top &&
                    it.left >= validTop.left - CUTOUT_PATH_TOLERANCE_PX &&
                    it.right <= validTop.right + CUTOUT_PATH_TOLERANCE_PX &&
                    it.top >= validTop.top - CUTOUT_PATH_TOLERANCE_PX &&
                    it.bottom <= validTop.bottom + CUTOUT_PATH_TOLERANCE_PX
            }
            if (validPath != null) return validPath
        }
        return validTop
    }

    /**
     * Suppresses Dynamic Island / floating pills in landscape fullscreen (e.g. games, videos)
     * so overlays never block media content or game controls.
     */
    fun isLandscapeFullscreen(
        screenWidthPx: Int,
        screenHeightPx: Int,
        statusBarVisible: Boolean,
    ): Boolean = screenWidthPx > screenHeightPx && !statusBarVisible

    fun clampOverlayFontScale(fontScale: Float): Float {
        if (!fontScale.isFinite() || fontScale <= 0f) return 1f
        return fontScale.coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE)
    }

    /**
     * Computes symmetric wing width around a centered punch-hole, ensuring neither wing truncates
     * updated text (such as OTP copy-confirmation morphing to "Copied"/"Готово") while staying
     * within [maxWingWidthPx].
     */
    fun computeSymmetricWingWidth(
        leftMeasuredPx: Int,
        rightMeasuredPx: Int,
        minWingWidthPx: Int = 0,
        maxWingWidthPx: Int,
    ): Int {
        val clampedMax = maxWingWidthPx.coerceAtLeast(1)
        val clampedMin = minWingWidthPx.coerceIn(0, clampedMax)
        return maxOf(clampedMin, leftMeasuredPx, rightMeasuredPx).coerceAtMost(clampedMax)
    }

    fun compute(
        screenWidthPx: Int,
        screenHeightPx: Int,
        density: Float,
        statusBarTopPx: Int,
        holeRect: CutoutRectPx?,
        fontScale: Float = 1f,
    ): DynamicIslandLayoutSpec {
        fun dp(v: Float): Int = (v * density).roundToInt().coerceAtLeast(1)

        val effectiveFontScale = clampOverlayFontScale(fontScale)
        val baseHeightDp = if (effectiveFontScale > 1f) {
            BASE_ISLAND_HEIGHT_DP * (1f + (effectiveFontScale - 1f) * FONT_HEIGHT_GROWTH_FACTOR)
        } else {
            BASE_ISLAND_HEIGHT_DP
        }
        val minIslandHeightPx = dp(baseHeightDp)

        val validHole = holeRect?.takeIf {
            it.right > it.left && it.bottom > it.top && it.top < screenHeightPx / 4
        }

        if (validHole != null) {
            val holeWidth = validHole.right - validHole.left
            val rawHeight = validHole.bottom - validHole.top
            val effectiveHoleHeight: Int
            val holeCenterY: Float
            if (rawHeight > holeWidth * 1.4f) {
                // Tall top bounding rect includes bezel padding above the circular camera lens;
                // anchor the physical lens at the bottom of the top bounding rect.
                effectiveHoleHeight = holeWidth
                holeCenterY = validHole.bottom - effectiveHoleHeight / 2f
            } else {
                effectiveHoleHeight = rawHeight
                holeCenterY = (validHole.top + validHole.bottom) / 2f
            }
            val holeCenterX = (validHole.left + validHole.right) / 2f
            val hasCenteredHole = abs(holeCenterX - screenWidthPx / 2f) <= dp(24f)

            if (hasCenteredHole) {
                val islandHeightPx = maxOf(effectiveHoleHeight + dp(8f), minIslandHeightPx)
                val holeDeadZoneWidthPx = holeWidth + dp(10f)
                val pillTopYPx = (holeCenterY - islandHeightPx / 2f).roundToInt().coerceAtLeast(dp(4f))
                val offsetXPx = (holeCenterX - screenWidthPx / 2f).roundToInt()
                val maxWingWidthPx = ((screenWidthPx - holeDeadZoneWidthPx - dp(40f)) / 2)
                    .coerceAtLeast(dp(64f))
                return DynamicIslandLayoutSpec(
                    hasCenteredHole = true,
                    islandHeightPx = islandHeightPx,
                    holeDeadZoneWidthPx = holeDeadZoneWidthPx,
                    maxWingWidthPx = maxWingWidthPx,
                    offsetXPx = offsetXPx,
                    pillTopYPx = pillTopYPx,
                )
            }

            // Off-center top cutout: avoid overlapping the camera hole either horizontally
            // (by constraining symmetric pill half-width) or vertically (if too close to center).
            val islandHeightPx = minIslandHeightPx
            val baseMaxWingWidthPx = ((screenWidthPx - dp(48f)) / 2).coerceAtLeast(dp(80f))
            val screenCenterX = screenWidthPx / 2f
            val horizontalClearancePx = dp(8f)
            val safeHalfWidthPx = when {
                validHole.right + horizontalClearancePx <= screenCenterX ->
                    (screenCenterX - (validHole.right + horizontalClearancePx)).toInt()
                validHole.left - horizontalClearancePx >= screenCenterX ->
                    ((validHole.left - horizontalClearancePx) - screenCenterX).toInt()
                else -> 0
            }
            val minComfortableHalfWidthPx = dp(96f)
            val defaultTopYPx = if (statusBarTopPx > islandHeightPx) {
                (statusBarTopPx - islandHeightPx) / 2
            } else {
                dp(8f)
            }
            val overlapsVertically = defaultTopYPx < validHole.bottom &&
                (defaultTopYPx + islandHeightPx) > validHole.top

            if (!overlapsVertically) {
                return DynamicIslandLayoutSpec(
                    hasCenteredHole = false,
                    islandHeightPx = islandHeightPx,
                    holeDeadZoneWidthPx = 0,
                    maxWingWidthPx = baseMaxWingWidthPx,
                    offsetXPx = 0,
                    pillTopYPx = defaultTopYPx,
                )
            }

            if (safeHalfWidthPx >= minComfortableHalfWidthPx) {
                val centerGapHalfPx = dp(4f)
                val boundedWingPx = minOf(baseMaxWingWidthPx, safeHalfWidthPx - centerGapHalfPx)
                    .coerceAtLeast(dp(64f))
                return DynamicIslandLayoutSpec(
                    hasCenteredHole = false,
                    islandHeightPx = islandHeightPx,
                    holeDeadZoneWidthPx = 0,
                    maxWingWidthPx = boundedWingPx,
                    offsetXPx = 0,
                    pillTopYPx = defaultTopYPx,
                )
            }

            // Cutout is too close to center to fit a centered pill beside it; place cleanly below.
            val belowCutoutTopYPx = maxOf(validHole.bottom + dp(6f), statusBarTopPx + dp(4f))
            return DynamicIslandLayoutSpec(
                hasCenteredHole = false,
                islandHeightPx = islandHeightPx,
                holeDeadZoneWidthPx = 0,
                maxWingWidthPx = baseMaxWingWidthPx,
                offsetXPx = 0,
                pillTopYPx = belowCutoutTopYPx,
            )
        }

        val islandHeightPx = minIslandHeightPx
        val pillTopYPx = if (statusBarTopPx > islandHeightPx) {
            (statusBarTopPx - islandHeightPx) / 2
        } else {
            dp(8f)
        }
        val maxWingWidthPx = ((screenWidthPx - dp(48f)) / 2).coerceAtLeast(dp(80f))
        return DynamicIslandLayoutSpec(
            hasCenteredHole = false,
            islandHeightPx = islandHeightPx,
            holeDeadZoneWidthPx = 0,
            maxWingWidthPx = maxWingWidthPx,
            offsetXPx = 0,
            pillTopYPx = pillTopYPx,
        )
    }
}
