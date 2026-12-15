package io.github.venompool888.fluidcapsule.ui.motion

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.Spring
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionPhysicsTest {

    @Test
    fun motionTiersMatchUnifiedSpecConstants() {
        assertEquals(0.75f, Motion.SNAPPY_DAMPING, 0.0001f)
        assertEquals(Spring.StiffnessMedium, Motion.SNAPPY_STIFFNESS, 0.0001f)

        assertEquals(0.8f, Motion.SMOOTH_DAMPING, 0.0001f)
        assertEquals(Spring.StiffnessMediumLow, Motion.SMOOTH_STIFFNESS, 0.0001f)

        assertEquals(Spring.DampingRatioMediumBouncy, Motion.BOUNCY_DAMPING, 0.0001f)
        assertEquals(Spring.StiffnessLow, Motion.BOUNCY_STIFFNESS, 0.0001f)

        assertEquals(0.96f, Motion.PRESSED_SCALE, 0.0001f)
        assertEquals(200, Motion.COLOR_TWEEN_MS)
        assertEquals(200L, Motion.COLOR_TWEEN_DURATION_MS)
    }

    @Test
    fun allThreeTiersConvergeCleanlyToTarget() {
        val configs = listOf(
            "Snappy" to Motion.SnappyConfig,
            "Smooth" to Motion.SmoothConfig,
            "Bouncy" to Motion.BouncyConfig,
        )
        for ((name, config) in configs) {
            val trace = simulate(
                startValue = 0f,
                startVelocity = 0f,
                targetValue = 1f,
                config = config,
                dtSeconds = 1f / 60f,
                maxFrames = 240,
            )
            assertTrue("$name did not settle within 4s", trace.last().settled)
            assertEquals("$name did not reach target", 1f, trace.last().value, 0.0001f)
            assertEquals("$name velocity did not zero", 0f, trace.last().velocity, 0.0001f)
        }
    }

    @Test
    fun bouncyOvershootsMoreThanSmoothAndSnappySettlesFastest() {
        val snappyTrace = simulate(0f, 0f, 1f, Motion.SnappyConfig)
        val smoothTrace = simulate(0f, 0f, 1f, Motion.SmoothConfig)
        val bouncyTrace = simulate(0f, 0f, 1f, Motion.BouncyConfig)

        val smoothMax = smoothTrace.maxOf { it.value }
        val bouncyMax = bouncyTrace.maxOf { it.value }

        assertTrue("Smooth should have subtle overshoot (>1.0f), got $smoothMax", smoothMax > 1.0f)
        assertTrue(
            "Bouncy ($bouncyMax) should overshoot noticeably more than Smooth ($smoothMax)",
            bouncyMax > smoothMax + 0.05f,
        )
        assertTrue(
            "Snappy (${snappyTrace.size} frames) should settle faster than Smooth (${smoothTrace.size} frames)",
            snappyTrace.size < smoothTrace.size,
        )
        assertTrue(
            "Smooth (${smoothTrace.size} frames) should settle faster than Bouncy (${bouncyTrace.size} frames)",
            smoothTrace.size < bouncyTrace.size,
        )

        // Capsule arrival (scale 0.9 -> 1.0) with Bouncy should produce a refined, restrained overshoot.
        val capsuleEntrance = simulate(0.9f, 0f, 1.0f, Motion.BouncyConfig)
        val capsulePeak = capsuleEntrance.maxOf { it.value }
        assertTrue("Capsule entrance should settle", capsuleEntrance.last().settled)
        assertTrue("Capsule entrance overshoot ($capsulePeak) should be subtle and restrained", capsulePeak in 1.005f..1.03f)
    }

    @Test
    fun dragReleasePreservesInitialVelocityBeforeSettling() {
        // Simulates user dragging capsule upward (-30px) and releasing with upward inertia (-600 px/s).
        val firstStep = SpringSolver.step(
            currentValue = -30f,
            currentVelocity = -600f,
            targetValue = 0f,
            config = Motion.SmoothConfig,
            dtSeconds = 1f / 60f,
            valueThreshold = 0.5f,
        )
        assertFalse("Should not settle on first frame with active drag velocity", firstStep.settled)
        assertTrue(
            "Upward initial velocity should carry capsule further negative before reversing (got ${firstStep.value})",
            firstStep.value < -30f,
        )

        val fullTrace = simulate(
            startValue = -30f,
            startVelocity = -600f,
            targetValue = 0f,
            config = Motion.SmoothConfig,
            valueThreshold = 0.5f,
        )
        assertTrue("Drag release spring should settle back to 0", fullTrace.last().settled)
        assertEquals(0f, fullTrace.last().value, 0.0001f)
    }

    @Test
    fun closedFormStepIsFrameRateInvariant() {
        val single60Hz = SpringSolver.step(
            currentValue = 0.9f,
            currentVelocity = 0.4f,
            targetValue = 1.0f,
            config = Motion.BouncyConfig,
            dtSeconds = 1f / 60f,
        )
        val half1 = SpringSolver.step(
            currentValue = 0.9f,
            currentVelocity = 0.4f,
            targetValue = 1.0f,
            config = Motion.BouncyConfig,
            dtSeconds = 1f / 120f,
        )
        val half2 = SpringSolver.step(
            currentValue = half1.value,
            currentVelocity = half1.velocity,
            targetValue = 1.0f,
            config = Motion.BouncyConfig,
            dtSeconds = 1f / 120f,
        )
        assertEquals(single60Hz.value, half2.value, 0.0001f)
        assertEquals(single60Hz.velocity, half2.velocity, 0.001f)
    }

    @Test
    fun criticallyAndOverdampedSpringsConvergeWithoutOvershoot() {
        val critical = simulate(0f, 0f, 1f, SpringConfig(dampingRatio = 1.0f, stiffness = 400f))
        val overdamped = simulate(0f, 0f, 1f, SpringConfig(dampingRatio = 1.4f, stiffness = 400f))

        assertTrue(critical.last().settled)
        assertTrue(overdamped.last().settled)
        assertTrue("Critically damped should not overshoot", critical.maxOf { it.value } <= 1.0001f)
        assertTrue("Overdamped should not overshoot", overdamped.maxOf { it.value } <= 1.0001f)
    }

    @Test
    fun localReducedMotionCompositionLocalProvidesInstantSpecsWhenEnabled() {
        val providedTrue = LocalReducedMotion provides true
        val providedFalse = LocalReducedMotion provides false
        assertTrue(providedTrue.value)
        assertFalse(providedFalse.value)
        assertTrue(Motion.specOrSnap(reducedMotion = true, Motion.Smooth) is SnapSpec)
        assertSame(Motion.Smooth, Motion.specOrSnap(reducedMotion = false, Motion.Smooth))
        assertTrue(Motion.colorSpec(reducedMotion = true) is SnapSpec)
        assertSame(Motion.ColorTween, Motion.colorSpec(reducedMotion = false))
    }

    private fun simulate(
        startValue: Float,
        startVelocity: Float,
        targetValue: Float,
        config: SpringConfig,
        dtSeconds: Float = 1f / 60f,
        valueThreshold: Float = 0.001f,
        maxFrames: Int = 300,
    ): List<SpringState> {
        val states = mutableListOf<SpringState>()
        var value = startValue
        var velocity = startVelocity
        repeat(maxFrames) {
            val next = SpringSolver.step(
                currentValue = value,
                currentVelocity = velocity,
                targetValue = targetValue,
                config = config,
                dtSeconds = dtSeconds,
                valueThreshold = valueThreshold,
            )
            states.add(next)
            value = next.value
            velocity = next.velocity
            if (next.settled) return states
        }
        return states
    }
}
