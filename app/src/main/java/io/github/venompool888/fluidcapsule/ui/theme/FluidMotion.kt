package io.github.venompool888.fluidcapsule.ui.theme

import android.animation.ValueAnimator
import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext

object FluidMotion {
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)
    val StandardDecelerate = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

    const val DURATION_QUICK = 90
    const val DURATION_STANDARD = 140
    const val DURATION_EMPHASIZED = 180

    val SpatialSpring = spring<Float>(
        dampingRatio = 1.0f,
        stiffness = 700f,
    )

    val TactileSpring = spring<Float>(
        dampingRatio = 1.0f,
        stiffness = 900f,
    )
}

fun isMotionEnabled(context: Context): Boolean =
    runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)

@Composable
fun rememberMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) { isMotionEnabled(context) }
}

fun Modifier.tactilePressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.985f,
    enabled: Boolean = true,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val motionEnabled = rememberMotionEnabled()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && motionEnabled) pressedScale else 1f,
        animationSpec = FluidMotion.TactileSpring,
        label = "tactile_press_scale",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

fun View.performTickHaptic() {
    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
}

fun View.performConfirmHaptic() {
    performHapticFeedback(HapticFeedbackConstants.CONFIRM)
}
