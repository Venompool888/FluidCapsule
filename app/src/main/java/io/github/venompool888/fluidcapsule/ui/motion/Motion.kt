package io.github.venompool888.fluidcapsule.ui.motion

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Spring parameters shared across both Jetpack Compose animations and Android View physics springs.
 */
data class SpringConfig(
    val dampingRatio: Float,
    val stiffness: Float,
)

/**
 * State snapshot of a 1D spring integration step.
 */
data class SpringState(
    val value: Float,
    val velocity: Float,
    val settled: Boolean,
)

/**
 * Exact closed-form solver for a damped harmonic oscillator:
 *   x'' + 2 * zeta * omega0 * x' + omega0^2 * (x - target) = 0
 *
 * Unconditionally stable for arbitrary frame deltas (60Hz / 90Hz / 120Hz / frame drops) and
 * directly preserves arbitrary initial velocities.
 */
object SpringSolver {
    private const val VELOCITY_THRESHOLD_MULTIPLIER = 62.5f

    fun step(
        currentValue: Float,
        currentVelocity: Float,
        targetValue: Float,
        config: SpringConfig,
        dtSeconds: Float,
        valueThreshold: Float = 0.001f,
    ): SpringState {
        require(config.stiffness > 0f) { "stiffness must be > 0" }
        require(config.dampingRatio >= 0f) { "dampingRatio must be >= 0" }

        val dt = dtSeconds.coerceIn(0f, 0.064f).toDouble()
        val displacement0 = (currentValue - targetValue).toDouble()
        val velocity0 = currentVelocity.toDouble()
        val velocityThreshold = valueThreshold * VELOCITY_THRESHOLD_MULTIPLIER

        if (abs(displacement0) <= valueThreshold && abs(velocity0) <= velocityThreshold) {
            return SpringState(value = targetValue, velocity = 0f, settled = true)
        }
        if (dt == 0.0) {
            return SpringState(value = currentValue, velocity = currentVelocity, settled = false)
        }

        val omega0 = sqrt(config.stiffness.toDouble())
        val zeta = config.dampingRatio.toDouble()

        val nextDisplacement: Double
        val nextVelocity: Double

        when {
            zeta < 1.0 -> {
                val omegaD = omega0 * sqrt(1.0 - zeta * zeta)
                val decay = exp(-zeta * omega0 * dt)
                val cosTerm = cos(omegaD * dt)
                val sinTerm = sin(omegaD * dt)
                val a = displacement0
                val b = (velocity0 + zeta * omega0 * displacement0) / omegaD
                nextDisplacement = decay * (a * cosTerm + b * sinTerm)
                nextVelocity = decay * (
                    (omegaD * b - zeta * omega0 * a) * cosTerm -
                        (omegaD * a + zeta * omega0 * b) * sinTerm
                    )
            }
            zeta == 1.0 -> {
                val decay = exp(-omega0 * dt)
                val a = displacement0
                val b = velocity0 + omega0 * displacement0
                nextDisplacement = decay * (a + b * dt)
                nextVelocity = decay * (b - omega0 * (a + b * dt))
            }
            else -> {
                val gamma = omega0 * sqrt(zeta * zeta - 1.0)
                val r1 = -zeta * omega0 + gamma
                val r2 = -zeta * omega0 - gamma
                val c1 = (velocity0 - r2 * displacement0) / (r1 - r2)
                val c2 = displacement0 - c1
                val e1 = exp(r1 * dt)
                val e2 = exp(r2 * dt)
                nextDisplacement = c1 * e1 + c2 * e2
                nextVelocity = c1 * r1 * e1 + c2 * r2 * e2
            }
        }

        val settled = abs(nextDisplacement) <= valueThreshold && abs(nextVelocity) <= velocityThreshold
        return if (settled) {
            SpringState(value = targetValue, velocity = 0f, settled = true)
        } else {
            SpringState(
                value = (targetValue + nextDisplacement).toFloat(),
                velocity = nextVelocity.toFloat(),
                settled = false,
            )
        }
    }
}

/**
 * Single source of truth for all FluidCapsule physics-based spring motion.
 *
 * Three unified spring tiers:
 * - [Snappy]: small controls (switches, button press feedback, icon/badge transitions)
 * - [Smooth]: cards, containers, tab transitions, capsule expand/collapse/drag settle
 * - [Bouncy]: new content entrance, OTP capsule arrival, alerts
 */
object Motion {
    const val SNAPPY_DAMPING = 0.75f
    const val SNAPPY_STIFFNESS = Spring.StiffnessMedium // 1500f

    const val SMOOTH_DAMPING = 0.8f
    const val SMOOTH_STIFFNESS = Spring.StiffnessMediumLow // 400f

    const val BOUNCY_DAMPING = Spring.DampingRatioMediumBouncy // 0.5f
    const val BOUNCY_STIFFNESS = Spring.StiffnessLow // 200f

    const val PRESSED_SCALE = 0.96f
    const val COLOR_TWEEN_MS = 200
    const val COLOR_TWEEN_DURATION_MS = 200L

    val SnappyConfig = SpringConfig(dampingRatio = SNAPPY_DAMPING, stiffness = SNAPPY_STIFFNESS)
    val SmoothConfig = SpringConfig(dampingRatio = SMOOTH_DAMPING, stiffness = SMOOTH_STIFFNESS)
    val BouncyConfig = SpringConfig(dampingRatio = BOUNCY_DAMPING, stiffness = BOUNCY_STIFFNESS)

    fun <T> snappy(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = SNAPPY_DAMPING,
        stiffness = SNAPPY_STIFFNESS,
        visibilityThreshold = visibilityThreshold,
    )

    fun <T> smooth(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = SMOOTH_DAMPING,
        stiffness = SMOOTH_STIFFNESS,
        visibilityThreshold = visibilityThreshold,
    )

    fun <T> bouncy(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = BOUNCY_DAMPING,
        stiffness = BOUNCY_STIFFNESS,
        visibilityThreshold = visibilityThreshold,
    )

    val Snappy: SpringSpec<Float> = snappy()
    val Smooth: SpringSpec<Float> = smooth()
    val Bouncy: SpringSpec<Float> = bouncy()

    val SnappyDp: SpringSpec<Dp> = snappy(Dp.VisibilityThreshold)
    val SmoothDp: SpringSpec<Dp> = smooth(Dp.VisibilityThreshold)

    val SnappyIntSize: SpringSpec<IntSize> = snappy(IntSize.VisibilityThreshold)
    val SmoothIntSize: SpringSpec<IntSize> = smooth(IntSize.VisibilityThreshold)
    val BouncyIntSize: SpringSpec<IntSize> = bouncy(IntSize.VisibilityThreshold)

    val SnappyIntOffset: SpringSpec<IntOffset> = snappy(IntOffset.VisibilityThreshold)
    val SmoothIntOffset: SpringSpec<IntOffset> = smooth(IntOffset.VisibilityThreshold)
    val BouncyIntOffset: SpringSpec<IntOffset> = bouncy(IntOffset.VisibilityThreshold)

    val ColorTween: TweenSpec<Color> = tween(durationMillis = COLOR_TWEEN_MS)

    fun <T> specOrSnap(
        reducedMotion: Boolean,
        spec: FiniteAnimationSpec<T>,
    ): FiniteAnimationSpec<T> = if (reducedMotion) snap() else spec

    fun colorSpec(reducedMotion: Boolean): FiniteAnimationSpec<Color> =
        if (reducedMotion) snap() else ColorTween

    fun expandVerticalEnter(
        reducedMotion: Boolean,
        bouncy: Boolean = false,
    ): EnterTransition = if (reducedMotion) {
        fadeIn(snap())
    } else {
        fadeIn(Smooth) + expandVertically(if (bouncy) BouncyIntSize else SmoothIntSize)
    }

    fun shrinkVerticalExit(reducedMotion: Boolean): ExitTransition = if (reducedMotion) {
        fadeOut(snap())
    } else {
        fadeOut(Snappy) + shrinkVertically(SmoothIntSize)
    }

    fun expandHorizontalEnter(
        reducedMotion: Boolean,
        bouncy: Boolean = false,
    ): EnterTransition = if (reducedMotion) {
        fadeIn(snap())
    } else {
        fadeIn(Snappy) + expandHorizontally(if (bouncy) BouncyIntSize else SmoothIntSize)
    }

    fun shrinkHorizontalExit(reducedMotion: Boolean): ExitTransition = if (reducedMotion) {
        fadeOut(snap())
    } else {
        fadeOut(Snappy) + shrinkHorizontally(SmoothIntSize)
    }

    fun fadeEnter(reducedMotion: Boolean): EnterTransition =
        fadeIn(specOrSnap(reducedMotion, Snappy))

    fun fadeExit(reducedMotion: Boolean): ExitTransition =
        fadeOut(specOrSnap(reducedMotion, Snappy))
}

/**
 * CompositionLocal providing the system reduced-motion preference observed once at the
 * [io.github.venompool888.fluidcapsule.ui.theme.FluidCapsuleTheme] root.
 */
val LocalReducedMotion = compositionLocalOf { false }

private object ReducedMotionCache {
    private val observerRegistered = AtomicBoolean(false)
    @Volatile
    private var cachedScaleZero: Boolean? = null

    fun isReduced(context: Context): Boolean {
        val cached = cachedScaleZero
        val scaleZero = if (cached != null) {
            cached
        } else {
            ensureObserver(context)
            cachedScaleZero ?: refreshScaleZero(context)
        }
        if (scaleZero) return true
        return !runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)
    }

    fun refresh(context: Context): Boolean {
        ensureObserver(context)
        val scaleZero = refreshScaleZero(context)
        if (scaleZero) return true
        return !runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)
    }

    private fun refreshScaleZero(context: Context): Boolean {
        val scale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
        val zero = scale == 0f
        if (observerRegistered.get()) {
            cachedScaleZero = zero
        }
        return zero
    }

    private fun ensureObserver(context: Context) {
        if (!observerRegistered.compareAndSet(false, true)) return
        val appContext = context.applicationContext ?: context
        val registered = runCatching {
            val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    refreshScaleZero(appContext)
                }
            }
            appContext.contentResolver.registerContentObserver(uri, false, observer)
            true
        }.getOrDefault(false)
        if (registered) {
            refreshScaleZero(appContext)
        } else {
            observerRegistered.set(false)
            cachedScaleZero = null
        }
    }
}

/**
 * Returns true when system reduced-motion ("Remove animations" / ANIMATOR_DURATION_SCALE == 0f)
 * is active. Uses a single process-wide ContentObserver cache so VSYNC frame callbacks never
 * perform per-frame Binder IPC.
 */
fun isReducedMotion(context: Context): Boolean = ReducedMotionCache.isReduced(context)

/**
 * Observes system reduced-motion settings once at the theme root and updates immediately
 * when the user toggles system animation settings mid-session.
 */
@Composable
internal fun rememberObservedReducedMotion(): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var reduced by remember(context) { mutableStateOf(ReducedMotionCache.refresh(context)) }

    DisposableEffect(context, lifecycleOwner) {
        val appContext = context.applicationContext ?: context
        val refresh = { reduced = ReducedMotionCache.refresh(appContext) }
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                refresh()
            }
        }
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        val registered = runCatching {
            appContext.contentResolver.registerContentObserver(uri, false, observer)
            true
        }.getOrDefault(false)

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            if (registered) {
                runCatching { appContext.contentResolver.unregisterContentObserver(observer) }
            }
        }
    }
    return reduced
}

/**
 * Reads the hoisted reduced-motion state from [LocalReducedMotion] without registering
 * per-composable ContentObservers or LifecycleObservers.
 */
@Composable
@ReadOnlyComposable
fun rememberReducedMotion(): Boolean = LocalReducedMotion.current

/**
 * Tactile press scale feedback: scales to [pressedScale] (default 0.96f) on press and springs
 * back to 1.0f using [Motion.Snappy] on release. Instant no-op under reduced motion.
 */
fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = Motion.PRESSED_SCALE,
    enabled: Boolean = true,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = rememberReducedMotion()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !reducedMotion) pressedScale else 1f,
        animationSpec = Motion.specOrSnap(reducedMotion, Motion.Snappy),
        label = "motion_press_scale",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Per-digit vertical rolling number readout.
 *
 * Each digit animates independently in its right-aligned place-value slot:
 * - increasing numbers roll upward (new digit enters from below, old exits above)
 * - decreasing numbers roll downward (new digit enters from above, old exits below)
 * - non-digit prefix/suffix remain static
 * - degrades to instant text swap under reduced motion
 */
@Composable
fun RollingNumberText(
    number: Int,
    modifier: Modifier = Modifier,
    prefix: String = "",
    suffix: String = "",
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    RollingNumberText(
        number = number.toLong(),
        modifier = modifier,
        prefix = prefix,
        suffix = suffix,
        style = style,
        color = color,
        fontWeight = fontWeight,
        maxLines = maxLines,
        overflow = overflow,
    )
}

@Composable
fun RollingNumberText(
    number: Long,
    modifier: Modifier = Modifier,
    prefix: String = "",
    suffix: String = "",
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    val reducedMotion = rememberReducedMotion()
    var previousNumber by remember { mutableLongStateOf(number) }
    val increasing = number >= previousNumber
    SideEffect {
        previousNumber = number
    }

    val effectiveStyle = remember(style) {
        if (style.fontFeatureSettings.isNullOrBlank()) {
            style.copy(fontFeatureSettings = "tnum")
        } else {
            style
        }
    }
    val digits = number.toString()
    val fullText = "$prefix$digits$suffix"

    if (reducedMotion) {
        Text(
            text = fullText,
            modifier = modifier,
            style = effectiveStyle,
            color = color,
            fontWeight = fontWeight,
            maxLines = maxLines,
            overflow = overflow,
        )
        return
    }

    Row(
        modifier = modifier.clearAndSetSemantics {
            text = AnnotatedString(fullText)
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (prefix.isNotEmpty()) {
            Text(
                text = prefix,
                style = effectiveStyle,
                color = color,
                fontWeight = fontWeight,
                maxLines = maxLines,
                softWrap = false,
            )
        }
        val length = digits.length
        for (i in 0 until length) {
            val digitChar = digits[i]
            val placeFromRight = length - 1 - i
            key(placeFromRight) {
                AnimatedContent(
                    targetState = digitChar,
                    transitionSpec = {
                        val enterOffset: (Int) -> Int = { fullHeight ->
                            if (increasing) fullHeight else -fullHeight
                        }
                        val exitOffset: (Int) -> Int = { fullHeight ->
                            if (increasing) -fullHeight else fullHeight
                        }
                        (
                            slideInVertically(Motion.SnappyIntOffset, enterOffset) +
                                fadeIn(Motion.Snappy)
                            ).togetherWith(
                            slideOutVertically(Motion.SnappyIntOffset, exitOffset) +
                                fadeOut(Motion.Snappy),
                        ).using(SizeTransform(clip = true))
                    },
                    label = "rolling_digit_$placeFromRight",
                ) { char ->
                    Text(
                        text = char.toString(),
                        style = effectiveStyle,
                        color = color,
                        fontWeight = fontWeight,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        if (suffix.isNotEmpty()) {
            Text(
                text = suffix,
                style = effectiveStyle,
                color = color,
                fontWeight = fontWeight,
                maxLines = maxLines,
                overflow = overflow,
                softWrap = false,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Zero-dependency Choreographer spring driver for Android View layers
// (used by WindowManager OTP overlay and translucent ReplyActivity)
// ---------------------------------------------------------------------------

enum class ViewSpringProperty(val valueThreshold: Float) {
    SCALE_X(0.001f),
    SCALE_Y(0.001f),
    ALPHA(0.002f),
    TRANSLATION_X(0.5f),
    TRANSLATION_Y(0.5f);

    fun get(view: View): Float = when (this) {
        SCALE_X -> view.scaleX
        SCALE_Y -> view.scaleY
        ALPHA -> view.alpha
        TRANSLATION_X -> view.translationX
        TRANSLATION_Y -> view.translationY
    }

    fun set(view: View, value: Float) {
        when (this) {
            SCALE_X -> view.scaleX = value
            SCALE_Y -> view.scaleY = value
            ALPHA -> view.alpha = value.coerceIn(0f, 1f)
            TRANSLATION_X -> view.translationX = value
            TRANSLATION_Y -> view.translationY = value
        }
    }
}

data class ViewSpringTarget(
    val property: ViewSpringProperty,
    val targetValue: Float,
    val config: SpringConfig = Motion.SmoothConfig,
    val initialVelocity: Float? = null,
)

private class ActivePropertySpring(
    var value: Float,
    var velocity: Float,
    var target: Float,
    var config: SpringConfig,
    val threshold: Float,
)

private class SpringBatchCallback(
    val properties: MutableSet<ViewSpringProperty>,
    val onEnd: () -> Unit,
)

private class ViewSpringController(private val view: View) :
    Choreographer.FrameCallback,
    View.OnAttachStateChangeListener {

    private val activeSprings = LinkedHashMap<ViewSpringProperty, ActivePropertySpring>()
    private val batchCallbacks = mutableListOf<SpringBatchCallback>()
    private var lastFrameNanos: Long = 0L
    private var running: Boolean = false

    init {
        view.addOnAttachStateChangeListener(this)
    }

    fun animate(
        targets: List<ViewSpringTarget>,
        onEnd: (() -> Unit)? = null,
    ) {
        if (targets.isEmpty()) {
            onEnd?.invoke()
            return
        }
        if (isReducedMotion(view.context)) {
            targets.forEach { target ->
                activeSprings.remove(target.property)
                target.property.set(view, target.targetValue)
            }
            if (activeSprings.isEmpty()) stopFrameLoop()
            onEnd?.invoke()
            return
        }

        val pendingForBatch = LinkedHashSet<ViewSpringProperty>()
        for (item in targets) {
            val existing = activeSprings[item.property]
            val currentValue = existing?.value ?: item.property.get(view)
            val velocity = item.initialVelocity ?: existing?.velocity ?: 0f

            // Remove this property from any older batch callbacks since it is being retargeted.
            batchCallbacks.forEach { it.properties.remove(item.property) }
            batchCallbacks.removeAll { it.properties.isEmpty() }

            val alreadySettled = SpringSolver.step(
                currentValue = currentValue,
                currentVelocity = velocity,
                targetValue = item.targetValue,
                config = item.config,
                dtSeconds = 0f,
                valueThreshold = item.property.valueThreshold,
            ).settled

            if (alreadySettled) {
                activeSprings.remove(item.property)
                item.property.set(view, item.targetValue)
            } else {
                activeSprings[item.property] = ActivePropertySpring(
                    value = currentValue,
                    velocity = velocity,
                    target = item.targetValue,
                    config = item.config,
                    threshold = item.property.valueThreshold,
                )
                pendingForBatch.add(item.property)
            }
        }

        if (pendingForBatch.isEmpty()) {
            if (activeSprings.isEmpty()) stopFrameLoop()
            onEnd?.invoke()
            return
        }

        if (onEnd != null) {
            batchCallbacks.add(SpringBatchCallback(pendingForBatch, onEnd))
        }
        startFrameLoop()
    }

    fun cancelAll() {
        activeSprings.clear()
        batchCallbacks.clear()
        stopFrameLoop()
    }

    private fun startFrameLoop() {
        if (running) return
        running = true
        lastFrameNanos = 0L
        view.setNativeAnimationFrameRate(true)
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun stopFrameLoop() {
        if (!running) return
        running = false
        lastFrameNanos = 0L
        view.setNativeAnimationFrameRate(false)
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        val dtSeconds = if (lastFrameNanos == 0L) {
            1f / 60f
        } else {
            ((frameTimeNanos - lastFrameNanos) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.064f)
        }
        lastFrameNanos = frameTimeNanos

        if (isReducedMotion(view.context)) {
            val finishedCallbacks = batchCallbacks.map { it.onEnd }
            activeSprings.forEach { (prop, spring) -> prop.set(view, spring.target) }
            activeSprings.clear()
            batchCallbacks.clear()
            stopFrameLoop()
            finishedCallbacks.forEach { it() }
            return
        }

        val settledProps = mutableListOf<ViewSpringProperty>()
        activeSprings.forEach { (prop, spring) ->
            val next = SpringSolver.step(
                currentValue = spring.value,
                currentVelocity = spring.velocity,
                targetValue = spring.target,
                config = spring.config,
                dtSeconds = dtSeconds,
                valueThreshold = spring.threshold,
            )
            spring.value = next.value
            spring.velocity = next.velocity
            prop.set(view, next.value)
            if (next.settled) {
                settledProps.add(prop)
            }
        }

        settledProps.forEach { activeSprings.remove(it) }

        val completedCallbacks = mutableListOf<() -> Unit>()
        if (settledProps.isNotEmpty() && batchCallbacks.isNotEmpty()) {
            val iter = batchCallbacks.iterator()
            while (iter.hasNext()) {
                val batch = iter.next()
                batch.properties.removeAll(settledProps)
                if (batch.properties.isEmpty()) {
                    iter.remove()
                    completedCallbacks.add(batch.onEnd)
                }
            }
        }

        if (activeSprings.isEmpty()) {
            stopFrameLoop()
        } else {
            Choreographer.getInstance().postFrameCallback(this)
        }

        completedCallbacks.forEach { it() }
    }

    override fun onViewAttachedToWindow(v: View) = Unit

    override fun onViewDetachedFromWindow(v: View) {
        cancelAll()
    }
}

private val viewSpringControllers = WeakHashMap<View, ViewSpringController>()

private fun View.springController(): ViewSpringController =
    viewSpringControllers.getOrPut(this) { ViewSpringController(this) }

/**
 * Animates one or more View properties with physics springs, supporting mid-flight retargeting,
 * explicit gesture initial velocities, and automatic reduced-motion instant fallback.
 */
fun View.animateSprings(
    vararg targets: ViewSpringTarget,
    onEnd: (() -> Unit)? = null,
) {
    springController().animate(targets.toList(), onEnd)
}

/**
 * Cancels all active physics springs on this View without snapping.
 */
fun View.cancelSprings() {
    viewSpringControllers[this]?.cancelAll()
}

/**
 * Attaches Snappy 0.96f press-scale feedback to an Android View without consuming click events.
 * Degrades to an instant no-op (scale stays 1f) under reduced motion.
 */
@SuppressLint("ClickableViewAccessibility")
fun View.attachPressScale(pressedScale: Float = Motion.PRESSED_SCALE) {
    setOnTouchListener { v, event ->
        if (!v.isEnabled) return@setOnTouchListener false
        if (isReducedMotion(v.context)) {
            v.cancelSprings()
            v.scaleX = 1f
            v.scaleY = 1f
            return@setOnTouchListener false
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                v.pivotX = v.width / 2f
                v.pivotY = v.height / 2f
                v.animateSprings(
                    ViewSpringTarget(ViewSpringProperty.SCALE_X, pressedScale, Motion.SnappyConfig),
                    ViewSpringTarget(ViewSpringProperty.SCALE_Y, pressedScale, Motion.SnappyConfig),
                )
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                v.animateSprings(
                    ViewSpringTarget(ViewSpringProperty.SCALE_X, 1f, Motion.SnappyConfig),
                    ViewSpringTarget(ViewSpringProperty.SCALE_Y, 1f, Motion.SnappyConfig),
                )
            }
        }
        false
    }
}

/**
 * Color-only 200ms transition helper for Android Views (explicitly permitted color tween exception).
 * Cancels [previous] if still running so rapid state toggles never leave competing animators.
 */
fun animateColorArgb(
    context: Context,
    fromColor: Int,
    toColor: Int,
    previous: ValueAnimator? = null,
    onUpdate: (Int) -> Unit,
): ValueAnimator? {
    previous?.cancel()
    if (fromColor == toColor || isReducedMotion(context)) {
        onUpdate(toColor)
        return null
    }
    return ValueAnimator.ofArgb(fromColor, toColor).apply {
        duration = Motion.COLOR_TWEEN_DURATION_MS
        addUpdateListener { anim -> onUpdate(anim.animatedValue as Int) }
        start()
    }
}

fun View.performTickHaptic() {
    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
}

fun View.performConfirmHaptic() {
    performHapticFeedback(HapticFeedbackConstants.CONFIRM)
}
