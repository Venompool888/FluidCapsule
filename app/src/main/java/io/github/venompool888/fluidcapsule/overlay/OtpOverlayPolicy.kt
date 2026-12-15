package io.github.venompool888.fluidcapsule.overlay

import io.github.venompool888.fluidcapsule.action.OtpClipboardHelper
import io.github.venompool888.fluidcapsule.core.CapsuleAction
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.core.CapsulePrivacy
import io.github.venompool888.fluidcapsule.publisher.NotificationFactory
import io.github.venompool888.fluidcapsule.settings.AppLocaleBucket
import io.github.venompool888.fluidcapsule.settings.appLocaleBucket
import java.util.Locale

internal enum class OtpOverlaySurfaceMode {
    ACCESSIBILITY_ISLAND,
    APP_OVERLAY_FALLBACK,
}

internal data class OtpOverlayPresentation(
    val eventId: String,
    val otp: String,
    val sourceLabel: String?,
    val accentColor: Int,
    val showCodeDirectly: Boolean,
    val maskClipboardPreview: Boolean,
    val displayDurationMs: Long,
    val surfaceMode: OtpOverlaySurfaceMode = OtpOverlaySurfaceMode.APP_OVERLAY_FALLBACK,
) {
    fun copiedLabel(locale: Locale = Locale.ENGLISH): String = when (locale.appLocaleBucket()) {
        AppLocaleBucket.ZH -> if (showCodeDirectly && !maskClipboardPreview) "已复制 $otp" else "验证码已复制"
        AppLocaleBucket.RU -> if (showCodeDirectly && !maskClipboardPreview) "Скопировано: $otp" else "Код скопирован"
        AppLocaleBucket.EN -> if (showCodeDirectly && !maskClipboardPreview) "Copied $otp" else "Code copied"
    }
}

internal object OtpOverlayPolicy {
    const val MIN_DISPLAY_DURATION_MS = 3_000L
    const val DEFAULT_DISPLAY_DURATION_MS = 12_000L

    fun evaluate(
        event: CapsuleEvent,
        overlayEnabled: Boolean,
        canDrawOverlays: Boolean,
        isKeyguardLocked: Boolean,
        isInteractive: Boolean,
        onlyAlertOnce: Boolean,
        maskClipboardPreview: Boolean,
        hasAccessibilityOverlay: Boolean = false,
        isLandscapeFullscreen: Boolean = false,
        nowMillis: Long = System.currentTimeMillis(),
    ): OtpOverlayPresentation? {
        if (!overlayEnabled || isKeyguardLocked || !isInteractive || onlyAlertOnce || isLandscapeFullscreen) {
            return null
        }
        val surfaceMode = when {
            hasAccessibilityOverlay -> OtpOverlaySurfaceMode.ACCESSIBILITY_ISLAND
            canDrawOverlays -> OtpOverlaySurfaceMode.APP_OVERLAY_FALLBACK
            else -> return null
        }
        if (event.kind != CapsuleKind.OTP) return null
        val action = event.action as? CapsuleAction.CopySensitiveText ?: return null
        if (!OtpClipboardHelper.isValidOtp(action.value)) return null

        val accentColor = NotificationFactory.resolveAccentColor(event.accentColor)
        val displayDurationMs = (event.expiresAtMillis - nowMillis)
            .coerceIn(MIN_DISPLAY_DURATION_MS, DEFAULT_DISPLAY_DURATION_MS)
        val showCodeDirectly = event.privacy == CapsulePrivacy.SHOW_FULL

        return OtpOverlayPresentation(
            eventId = event.eventId,
            otp = action.value,
            sourceLabel = event.sourceLabel?.trim()?.takeIf(String::isNotEmpty),
            accentColor = accentColor,
            showCodeDirectly = showCodeDirectly,
            maskClipboardPreview = maskClipboardPreview,
            displayDurationMs = displayDurationMs,
            surfaceMode = surfaceMode,
        )
    }
}
