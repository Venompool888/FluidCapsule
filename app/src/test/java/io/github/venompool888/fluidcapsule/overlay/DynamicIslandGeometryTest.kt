package io.github.venompool888.fluidcapsule.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicIslandGeometryTest {
    @Test
    fun selectCutoutRectIgnoresMultiCutoutPathUnionAndPrefersTopRect() {
        val topRect = CutoutRectPx(left = 490, top = 0, right = 590, bottom = 110)
        // Waterfall / dual-cutout union path spans the full screen.
        val unionPathBounds = CutoutRectPx(left = 0, top = 0, right = 1080, bottom = 2400)

        val multiCutout = DynamicIslandGeometry.selectCutoutRect(
            boundingRectTop = topRect,
            boundingRectCount = 2,
            cutoutPathBounds = unionPathBounds,
        )
        assertEquals(topRect, multiCutout)

        // Single cutout with valid refined circular punch-hole path inside topRect uses path.
        val refinedPath = CutoutRectPx(left = 500, top = 28, right = 580, bottom = 108)
        val singleCutout = DynamicIslandGeometry.selectCutoutRect(
            boundingRectTop = topRect,
            boundingRectCount = 1,
            cutoutPathBounds = refinedPath,
        )
        assertEquals(refinedPath, singleCutout)

        // Single cutout where path bounds exceed topRect safely falls back to topRect.
        val bogusPath = CutoutRectPx(left = 0, top = 0, right = 1080, bottom = 2400)
        val clampedFallback = DynamicIslandGeometry.selectCutoutRect(
            boundingRectTop = topRect,
            boundingRectCount = 1,
            cutoutPathBounds = bogusPath,
        )
        assertEquals(topRect, clampedFallback)

        // Landscape device where cutout is on left/right (boundingRectTop empty/null) returns null.
        assertNull(
            DynamicIslandGeometry.selectCutoutRect(
                boundingRectTop = null,
                boundingRectCount = 1,
                cutoutPathBounds = CutoutRectPx(left = 0, top = 500, right = 100, bottom = 600),
            ),
        )
    }

    @Test
    fun tallBoundingCutoutCentersIslandAroundBottomCameraLens() {
        // Samsung/Pixel style tall boundingRectTop (top=0, bottom=160, width=84) where the
        // physical circular lens sits at y=[76..160].
        val spec = DynamicIslandGeometry.compute(
            screenWidthPx = 1080,
            screenHeightPx = 2340,
            density = 3f,
            statusBarTopPx = 160,
            holeRect = CutoutRectPx(left = 498, top = 0, right = 582, bottom = 160),
        )
        val lensTop = 160 - 84 // 76
        val lensBottom = 160
        assertTrue(spec.hasCenteredHole)
        assertEquals(114, spec.islandHeightPx) // max(84 + 24, 114) = 114
        // holeCenterY = 160 - 84/2 = 118; pillTopY = round(118 - 114/2) = 61
        assertEquals(61, spec.pillTopYPx)
        assertTrue("Island top (${spec.pillTopYPx}) must enclose lensTop ($lensTop)", spec.pillTopYPx < lensTop)
        assertTrue(
            "Island bottom (${spec.pillTopYPx + spec.islandHeightPx}) must enclose lensBottom ($lensBottom)",
            spec.pillTopYPx + spec.islandHeightPx > lensBottom,
        )
    }

    @Test
    fun offCenterCornerCutoutConstrainsMaxWingWidthToAvoidOverlap() {
        val leftCorner = CutoutRectPx(left = 36, top = 24, right = 132, bottom = 108)
        val spec = DynamicIslandGeometry.compute(
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            density = 3f,
            statusBarTopPx = 120,
            holeRect = leftCorner,
        )
        assertFalse(spec.hasCenteredHole)
        val center = 1080 / 2
        val gapHalf = 12 // 4dp at density 3
        val worstCasePillLeft = center - (spec.maxWingWidthPx + gapHalf)
        assertTrue(
            "Centered pill left ($worstCasePillLeft) must stay right of corner cutout (${leftCorner.right})",
            worstCasePillLeft > leftCorner.right,
        )

        val rightCorner = CutoutRectPx(left = 948, top = 24, right = 1044, bottom = 108)
        val rightSpec = DynamicIslandGeometry.compute(
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            density = 3f,
            statusBarTopPx = 120,
            holeRect = rightCorner,
        )
        assertFalse(rightSpec.hasCenteredHole)
        val worstCasePillRight = center + (rightSpec.maxWingWidthPx + gapHalf)
        assertTrue(
            "Centered pill right ($worstCasePillRight) must stay left of right corner cutout (${rightCorner.left})",
            worstCasePillRight < rightCorner.left,
        )
    }

    @Test
    fun offCenterNearCenterCutoutDropsPillCleanlyBelowCutout() {
        // Cutout offset just beyond centered threshold (centerX=390 vs screenCenter=540),
        // leaving only ~76px to screen center (< 96dp comfortable half-width).
        val nearCenterCutout = CutoutRectPx(left = 340, top = 20, right = 440, bottom = 104)
        val spec = DynamicIslandGeometry.compute(
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            density = 3f,
            statusBarTopPx = 120,
            holeRect = nearCenterCutout,
        )
        assertFalse(spec.hasCenteredHole)
        assertTrue(
            "Pill top (${spec.pillTopYPx}) must clear below near-center cutout bottom (${nearCenterCutout.bottom})",
            spec.pillTopYPx > nearCenterCutout.bottom,
        )
    }

    @Test
    fun largeFontScaleGrowsIslandHeightSafelyAndClampsExtremes() {
        val hole = CutoutRectPx(left = 504, top = 28, right = 576, bottom = 100)
        val normal = DynamicIslandGeometry.compute(1080, 2400, 3f, 120, hole, fontScale = 1.0f)
        val large = DynamicIslandGeometry.compute(1080, 2400, 3f, 120, hole, fontScale = 1.3f)
        val maxScaled = DynamicIslandGeometry.compute(1080, 2400, 3f, 120, hole, fontScale = 1.5f)
        val hugeScaled = DynamicIslandGeometry.compute(1080, 2400, 3f, 120, hole, fontScale = 3.0f)
        val invalidScaled = DynamicIslandGeometry.compute(1080, 2400, 3f, 120, hole, fontScale = Float.NaN)

        assertTrue("1.3x font scale should grow island height", large.islandHeightPx > normal.islandHeightPx)
        assertTrue("1.5x font scale should grow beyond 1.3x", maxScaled.islandHeightPx > large.islandHeightPx)
        assertEquals("Extreme fontScale must clamp at 1.5x", maxScaled.islandHeightPx, hugeScaled.islandHeightPx)
        assertEquals("Invalid fontScale falls back to 1.0x", normal.islandHeightPx, invalidScaled.islandHeightPx)
    }

    @Test
    fun symmetricWingReMeasureWidensForCopyConfirmationMorphWithoutOverflow() {
        // Initial short OTP pill ("OTP" + "1234"): measured wings = 190px and 210px
        val initialWing = DynamicIslandGeometry.computeSymmetricWingWidth(
            leftMeasuredPx = 190,
            rightMeasuredPx = 210,
            maxWingWidthPx = 420,
        )
        assertEquals(210, initialWing)

        // After tap-copy morph ("Готово" / "Copied" in left wing): left wing measures 295px
        val morphedWing = DynamicIslandGeometry.computeSymmetricWingWidth(
            leftMeasuredPx = 295,
            rightMeasuredPx = 180,
            maxWingWidthPx = 420,
        )
        assertEquals(295, morphedWing)

        // Very long text clamps to maxWingWidthPx so pill stays inside screen bounds
        val clampedWing = DynamicIslandGeometry.computeSymmetricWingWidth(
            leftMeasuredPx = 600,
            rightMeasuredPx = 250,
            maxWingWidthPx = 420,
        )
        assertEquals(420, clampedWing)
    }

    @Test
    fun landscapeFullscreenDetectionMatchesOrientationAndStatusBarVisibility() {
        assertTrue(DynamicIslandGeometry.isLandscapeFullscreen(2400, 1080, statusBarVisible = false))
        assertFalse(DynamicIslandGeometry.isLandscapeFullscreen(2400, 1080, statusBarVisible = true))
        assertFalse(DynamicIslandGeometry.isLandscapeFullscreen(1080, 2400, statusBarVisible = false))
        assertFalse(DynamicIslandGeometry.isLandscapeFullscreen(1080, 2400, statusBarVisible = true))
    }
}
