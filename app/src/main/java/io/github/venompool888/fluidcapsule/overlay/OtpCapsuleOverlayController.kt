package io.github.venompool888.fluidcapsule.overlay

import android.app.KeyguardManager
import android.content.Context
import android.graphics.drawable.Icon
import android.os.PowerManager
import android.provider.Settings
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.keepalive.KeepAliveAccessibilityService
import io.github.venompool888.fluidcapsule.settings.UserSettings

/**
 * Compatibility facade for OTP overlays backed by the unified single-slot [CapsuleOverlayHost].
 */
internal object OtpCapsuleOverlayController {
    fun isActiveForEvent(eventId: String): Boolean =
        CapsuleOverlayHost.isActiveForEvent(OverlayKind.OTP, eventId)

    fun setOnAccessibilityOverlayLost(listener: ((String?) -> Unit)?) {
        CapsuleOverlayHost.setOnAccessibilityOverlayLost(listener)
    }

    fun evaluatePresentation(
        context: Context,
        event: CapsuleEvent,
        onlyAlertOnce: Boolean,
    ): OtpOverlayPresentation? {
        val appContext = context.applicationContext
        val keyguardLocked = appContext.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked ?: false
        val isInteractive = appContext.getSystemService(PowerManager::class.java)?.isInteractive ?: true
        return OtpOverlayPolicy.evaluate(
            event = event,
            overlayEnabled = UserSettings.otpOverlayEnabled(appContext),
            canDrawOverlays = Settings.canDrawOverlays(appContext),
            isKeyguardLocked = keyguardLocked,
            isInteractive = isInteractive,
            onlyAlertOnce = onlyAlertOnce,
            maskClipboardPreview = UserSettings.maskOtpClipboardPreview(appContext),
            hasAccessibilityOverlay = KeepAliveAccessibilityService.activeInstance() != null,
            isLandscapeFullscreen = CapsuleOverlayHost.isLandscapeFullscreen(appContext),
        )
    }

    fun show(
        context: Context,
        presentation: OtpOverlayPresentation,
        sourceSmallIcon: Icon?,
        onAutoDismissTimeout: (String) -> Unit = {},
        onShowFailed: (String) -> Unit = {},
    ) {
        CapsuleOverlayHost.showOtp(
            context = context,
            presentation = presentation,
            sourceSmallIcon = sourceSmallIcon,
            onAutoDismissTimeout = onAutoDismissTimeout,
            onShowFailed = onShowFailed,
        )
    }

    fun dismissStaleNonOtp(event: CapsuleEvent) {
        if (event.kind == CapsuleKind.OTP) return
        CapsuleOverlayHost.dismissStaleOtp(event.eventId)
    }

    fun maybeShow(context: Context, event: CapsuleEvent, onlyAlertOnce: Boolean) {
        val presentation = evaluatePresentation(context, event, onlyAlertOnce)
        if (presentation == null) {
            dismissStaleNonOtp(event)
            return
        }
        show(context, presentation, event.sourceSmallIcon)
    }

    fun dismiss(eventId: String? = null) {
        CapsuleOverlayHost.dismiss(OverlayKind.OTP, eventId)
    }

    fun removeOverlayImmediate() {
        CapsuleOverlayHost.removeOverlayImmediate()
    }
}
