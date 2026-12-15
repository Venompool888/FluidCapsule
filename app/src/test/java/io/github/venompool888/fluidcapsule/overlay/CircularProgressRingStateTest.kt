package io.github.venompool888.fluidcapsule.overlay

import io.github.venompool888.fluidcapsule.core.DownloadStatus
import io.github.venompool888.fluidcapsule.ui.motion.DisplayFrameRate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CircularProgressRingStateTest {
    @Test
    fun luminousDeterminateRingStopsLoopOnceFractionAndBriefShimmerSettle() {
        val state = CircularProgressRingState()
        val update = state.setState(
            status = DownloadStatus.ACTIVE,
            fraction = 0.40f,
            indeterminate = false,
            centerLabel = "40%",
            animate = true,
            reducedMotion = false,
        )
        assertTrue(update.needsAnimationFrame)
        assertEquals(RingFrameRateMode.HIGH_NATIVE, state.desiredFrameRateMode(reducedMotion = false))

        var nowNanos = 1_000_000_000L
        val step120HzNanos = 8_333_333L
        var settledFrameCount = 0
        var sawLowFpsShimmerTail = false
        var skippedLowFpsFrames = 0
        var stopped = false

        for (i in 0 until 360) { // up to 3s at 120Hz
            nowNanos += step120HzNanos
            val step = state.stepFrame(nowNanos, reducedMotion = false)
            settledFrameCount++
            if (step.frameRateMode == RingFrameRateMode.LOW_30FPS) {
                sawLowFpsShimmerTail = true
                if (!step.shouldRedraw) {
                    skippedLowFpsFrames++
                }
            }
            if (!step.continueLoop) {
                stopped = true
                break
            }
        }

        assertTrue("Ring loop MUST stop when progress is idle/settled (was still running after 3s)", stopped)
        assertEquals(0.40f, state.displayFraction, 0.001f)
        assertFalse(state.needsAnimationFrame(reducedMotion = false))
        assertEquals(RingFrameRateMode.NONE, state.desiredFrameRateMode(reducedMotion = false))
        assertTrue("Expected brief shimmer pulse tail to throttle to 30fps", sawLowFpsShimmerTail)
        assertTrue("Expected 30fps throttling to skip intermediate 120Hz frames", skippedLowFpsFrames > 0)
        assertTrue("Should settle within ~1.5s, took $settledFrameCount frames", settledFrameCount < 180)

        // Duplicate tick with same fraction (e.g. ETA changed) MUST NOT restart Choreographer loop!
        val idleTick = state.setState(
            status = DownloadStatus.ACTIVE,
            fraction = 0.40f,
            indeterminate = false,
            centerLabel = "40%",
            animate = true,
            reducedMotion = false,
        )
        assertFalse(idleTick.needsAnimationFrame)
        assertFalse(idleTick.needsRedraw)
        assertFalse(state.needsAnimationFrame(reducedMotion = false))
    }

    @Test
    fun indeterminateRingThrottlesToLowFpsInBothLuminousAndMinimalStyles() {
        for (style in RingVisualStyle.entries) {
            val state = CircularProgressRingState()
            state.setVisualStyle(style, reducedMotion = false)
            val update = state.setState(
                status = DownloadStatus.ACTIVE,
                fraction = null,
                indeterminate = true,
                centerLabel = "",
                animate = true,
                reducedMotion = false,
            )
            assertTrue("$style indeterminate must animate", update.needsAnimationFrame)
            assertEquals(RingFrameRateMode.LOW_30FPS, state.desiredFrameRateMode(reducedMotion = false))

            var nowNanos = 1_000_000_000L
            val step120Hz = 8_333_333L
            var redrawnFrames = 0
            repeat(120) { // 1 second of 120Hz VSYNC
                nowNanos += step120Hz
                val step = state.stepFrame(nowNanos, reducedMotion = false)
                assertTrue(step.continueLoop)
                if (step.shouldRedraw) redrawnFrames++
            }
            assertTrue(
                "$style indeterminate must throttle to ~30fps, got $redrawnFrames redraws/sec",
                redrawnFrames in 25..36,
            )
        }
    }

    @Test
    fun reducedMotionSnapsImmediatelyAndNeverSchedulesFrames() {
        val state = CircularProgressRingState()
        val update = state.setState(
            status = DownloadStatus.ACTIVE,
            fraction = 0.75f,
            indeterminate = false,
            centerLabel = "75%",
            animate = true,
            reducedMotion = true,
        )
        assertFalse(update.needsAnimationFrame)
        assertEquals(0.75f, state.displayFraction, 0.0001f)
        assertFalse(state.needsAnimationFrame(reducedMotion = true))

        // Mid-flight toggle to reduced motion terminates immediately
        state.setState(DownloadStatus.ACTIVE, 0.90f, false, "90%", animate = true, reducedMotion = false)
        assertTrue(state.needsAnimationFrame(reducedMotion = false))
        val step = state.stepFrame(1_000_000_000L, reducedMotion = true)
        assertFalse(step.continueLoop)
        assertEquals(RingFrameRateMode.NONE, step.frameRateMode)
        assertEquals(0.90f, state.displayFraction, 0.0001f)
    }

    @Test
    fun configurePaletteIsNoOpWhenColorsUnchangedAndAvoidsShaderInvalidationForTrackOnlyChanges() {
        val state = CircularProgressRingState()
        val palette = RingPalette(
            trackColor = 0x33FFFFFF,
            primaryColor = 0xFF38BDF8.toInt(),
            secondaryColor = 0xFF818CF8.toInt(),
            highlightColor = 0xFFE0F2FE.toInt(),
            labelColor = 0xFFFFFFFF.toInt(),
            successColor = 0xFF2AD4B8.toInt(),
            failureColor = 0xFFFF6B6B.toInt(),
        )

        val first = state.configurePalette(palette)
        assertTrue(first.changed)
        assertTrue(first.shaderInvalidated)

        // Identical palette on every progress tick -> strict no-op (zero SweepGradient recreation)
        val identical = state.configurePalette(palette.copy())
        assertFalse(identical.changed)
        assertFalse(identical.shaderInvalidated)

        // Track/label only change -> redraw needed, SweepGradient preserved
        val trackChanged = state.configurePalette(palette.copy(trackColor = 0x22FFFFFF))
        assertTrue(trackChanged.changed)
        assertFalse(trackChanged.shaderInvalidated)

        // Primary gradient color change -> shader invalidated
        val primaryChanged = state.configurePalette(palette.copy(trackColor = 0x22FFFFFF, primaryColor = 0xFF00E5FF.toInt()))
        assertTrue(primaryChanged.changed)
        assertTrue(primaryChanged.shaderInvalidated)
    }

    @Test
    fun reducedMotionCacheEliminatesPerFrameSettingsIpcAndRefreshesOnObserverChange() {
        var systemValue = false
        var ipcReadCount = 0
        var observerRegisterCount = 0
        var observerCallback: (() -> Unit)? = null

        val cache = ReducedMotionCache(
            readSystemReducedMotion = {
                ipcReadCount++
                systemValue
            },
            registerObserver = { onChanged ->
                observerRegisterCount++
                observerCallback = onChanged
                true
            },
        )

        // Simulate 120 VSYNC frames
        repeat(120) {
            assertFalse(cache.isReducedMotion())
        }
        assertEquals("Must register single ContentObserver", 1, observerRegisterCount)
        assertEquals("120 frames must execute only 1 Settings IPC read", 1, ipcReadCount)

        // User enables Remove Animations -> observer fires
        systemValue = true
        observerCallback?.invoke()

        repeat(120) {
            assertTrue(cache.isReducedMotion())
        }
        assertEquals("Observer change should trigger exactly 1 fresh IPC read", 2, ipcReadCount)
    }

    @Test
    fun reducedMotionCacheThrottlesReadsIfObserverRegistrationFails() {
        var nowMs = 10_000L
        var ipcReadCount = 0
        val cache = ReducedMotionCache(
            readSystemReducedMotion = {
                ipcReadCount++
                false
            },
            registerObserver = { false },
            nowMillis = { nowMs },
            fallbackCacheTtlMs = 1_000L,
        )

        repeat(60) {
            cache.isReducedMotion()
            nowMs += 8L // 480ms total < 1000ms TTL
        }
        assertEquals("Failed observer registration must still cache within fallback TTL", 1, ipcReadCount)

        nowMs += 1_000L
        cache.isReducedMotion()
        assertEquals(2, ipcReadCount)
    }

    @Test
    fun displayFrameRatePolicyRespectsLtpoPowerSavingsAndResolvesEffectiveHz() {
        val policy = DisplayFrameRate.overlayRefreshRatePolicy()
        assertEquals(0f, policy.preferredRefreshRate, 0.0001f)
        assertTrue(
            "Overlay windows must preserve LTPO power savings balance",
            policy.frameRatePowerSavingsBalanced,
        )

        assertEquals(120f, DisplayFrameRate.resolveEffectiveHz(120f, 120f, 120f), 0.001f)
        assertEquals(90f, DisplayFrameRate.resolveEffectiveHz(120f, 90f, 120f), 0.001f)
        assertEquals(60f, DisplayFrameRate.resolveEffectiveHz(0f, 0f, 0f), 0.001f)
        assertEquals(60f, DisplayFrameRate.resolveEffectiveHz(Float.NaN, -1f, 500f), 0.001f)
    }
}
