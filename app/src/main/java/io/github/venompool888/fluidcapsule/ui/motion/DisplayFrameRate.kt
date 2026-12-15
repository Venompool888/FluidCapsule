package io.github.venompool888.fluidcapsule.ui.motion

import android.content.Context
import android.hardware.display.DisplayManager
import android.provider.Settings
import android.view.Display
import android.view.View
import android.view.Window
import android.view.WindowManager

internal data class WindowRefreshRatePolicy(
    val preferredRefreshRate: Float,
    val frameRatePowerSavingsBalanced: Boolean,
)

internal object DisplayFrameRate {
    private const val MIN_VALID_HZ = 30f
    private const val MAX_VALID_HZ = 240f
    private const val DEFAULT_HZ = 60f

    internal fun overlayRefreshRatePolicy(): WindowRefreshRatePolicy = WindowRefreshRatePolicy(
        preferredRefreshRate = 0f,
        frameRatePowerSavingsBalanced = true,
    )

    internal fun resolveEffectiveHz(
        hardwareMaxHz: Float,
        peakSettingHz: Float,
        activeModeHz: Float,
    ): Float {
        val validActive = activeModeHz.takeIf(::isReasonableHz)
        val validHardware = hardwareMaxHz.takeIf(::isReasonableHz)
        val validPeak = peakSettingHz.takeIf(::isReasonableHz)

        val baseline = when {
            validActive != null -> validActive
            validHardware != null -> validHardware
            else -> DEFAULT_HZ
        }
        val cappedByHardware = if (validHardware != null) minOf(baseline, validHardware) else baseline
        val cappedByPeak = if (validPeak != null) minOf(cappedByHardware, validPeak) else cappedByHardware
        return cappedByPeak.coerceIn(MIN_VALID_HZ, MAX_VALID_HZ)
    }

    fun resolveTargetHz(context: Context): Float {
        val display = resolveDisplay(context)
        val activeModeHz = runCatching { display?.mode?.refreshRate }.getOrNull() ?: 0f
        val hardwareMaxHz = runCatching {
            display?.supportedModes?.maxOfOrNull { it.refreshRate }
        }.getOrNull() ?: 0f
        val peakSettingHz = runCatching {
            Settings.System.getFloat(context.contentResolver, "peak_refresh_rate", 0f)
        }.getOrDefault(0f)
        return resolveEffectiveHz(
            hardwareMaxHz = hardwareMaxHz,
            peakSettingHz = peakSettingHz,
            activeModeHz = activeModeHz,
        )
    }

    private fun resolveDisplay(context: Context): Display? {
        val contextual = runCatching { context.display }.getOrNull()
        if (contextual != null) return contextual
        val displayManager = context.getSystemService(DisplayManager::class.java)
        return displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
    }

    private fun isReasonableHz(hz: Float): Boolean {
        return hz.isFinite() && hz >= MIN_VALID_HZ && hz <= MAX_VALID_HZ
    }
}

/**
 * Configures a window to respect LTPO / Adaptive Refresh Rate power savings instead of
 * persistently locking the panel to max refresh rate. Active View animations transiently
 * boost via [View.setNativeAnimationFrameRate].
 */
fun WindowManager.LayoutParams.applyNativeRefreshRate(@Suppress("UNUSED_PARAMETER") context: Context) {
    applyOverlayAdaptiveRefreshRate()
}

fun WindowManager.LayoutParams.applyOverlayAdaptiveRefreshRate() {
    val policy = DisplayFrameRate.overlayRefreshRatePolicy()
    preferredRefreshRate = policy.preferredRefreshRate
    isFrameRatePowerSavingsBalanced = policy.frameRatePowerSavingsBalanced
}

fun Window.applyNativeRefreshRate(context: Context) {
    val updated = WindowManager.LayoutParams().apply {
        copyFrom(attributes)
        applyNativeRefreshRate(context)
    }
    attributes = updated
}

fun View.setNativeAnimationFrameRate(active: Boolean) {
    requestedFrameRate = if (active) {
        View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
    } else {
        View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE
    }
}

fun View.setAnimationFrameRateHint(hz: Float?) {
    requestedFrameRate = if (hz != null && hz.isFinite() && hz > 0f) {
        hz.coerceIn(15f, 240f)
    } else {
        View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE
    }
}
