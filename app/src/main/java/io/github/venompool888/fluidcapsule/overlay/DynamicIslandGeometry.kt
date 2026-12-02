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
    fun compute(
        screenWidthPx: Int,
        screenHeightPx: Int,
        density: Float,
        statusBarTopPx: Int,
        holeRect: CutoutRectPx?,
    ): DynamicIslandLayoutSpec {
        fun dp(v: Float): Int = (v * density).roundToInt().coerceAtLeast(1)

        val validHole = holeRect?.takeIf {
            it.right > it.left && it.bottom > it.top && it.top < screenHeightPx / 4
        }

        if (validHole != null) {
            val holeWidth = validHole.right - validHole.left
            val rawHeight = validHole.bottom - validHole.top
            val effectiveHoleHeight: Int
            val holeCenterY: Float
            if (rawHeight > holeWidth * 1.4f) {
                effectiveHoleHeight = holeWidth
                holeCenterY = validHole.bottom / 2f
            } else {
                effectiveHoleHeight = rawHeight
                holeCenterY = (validHole.top + validHole.bottom) / 2f
            }
            val holeCenterX = (validHole.left + validHole.right) / 2f
            val hasCenteredHole = abs(holeCenterX - screenWidthPx / 2f) <= dp(24f)

            if (hasCenteredHole) {
                val islandHeightPx = maxOf(effectiveHoleHeight + dp(8f), dp(38f))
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
        }

        val islandHeightPx = dp(38f)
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
