package io.github.venompool888.fluidcapsule.overlay

import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.keepalive.KeepAliveAccessibilityService
import io.github.venompool888.fluidcapsule.settings.UserSettings
import io.github.venompool888.fluidcapsule.settings.activeLocale

/**
 * Compatibility facade for Download progress overlays backed by the unified single-slot [CapsuleOverlayHost].
 */
internal object DownloadCapsuleOverlayController {
    fun isActiveForEvent(eventId: String): Boolean =
        CapsuleOverlayHost.isActiveForEvent(OverlayKind.DOWNLOAD, eventId)

    fun isMuted(eventId: String, sessionId: Long): Boolean =
        CapsuleOverlayHost.isDownloadMuted(eventId, sessionId)

    fun clearMuted(eventId: String) {
        CapsuleOverlayHost.clearDownloadMuted(eventId)
    }

    fun setOnAccessibilityOverlayLost(listener: ((String?) -> Unit)?) {
        CapsuleOverlayHost.setOnAccessibilityOverlayLost(listener)
    }

    fun evaluatePresentation(
        context: Context,
        event: CapsuleEvent,
    ): DownloadOverlayPresentation? {
        val appContext = context.applicationContext
        val keyguardLocked = appContext.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked ?: false
        val isInteractive = appContext.getSystemService(PowerManager::class.java)?.isInteractive ?: true
        val sessionId = event.downloadProgress?.sessionId ?: 0L
        return DownloadOverlayPolicy.evaluate(
            event = event,
            downloadCapsuleEnabled = UserSettings.downloadCapsuleEnabled(appContext),
            canDrawOverlays = Settings.canDrawOverlays(appContext),
            hasAccessibilityOverlay = KeepAliveAccessibilityService.activeInstance() != null,
            isKeyguardLocked = keyguardLocked,
            isInteractive = isInteractive,
            isMutedForEvent = isMuted(event.eventId, sessionId),
            ringMode = UserSettings.downloadRingMode(appContext),
            locale = context.activeLocale(),
            isLandscapeFullscreen = CapsuleOverlayHost.isLandscapeFullscreen(appContext),
        )
    }

    fun showOrUpdate(
        context: Context,
        event: CapsuleEvent,
        presentation: DownloadOverlayPresentation,
        onUserDismissed: (String) -> Unit = {},
        onTerminalFinished: (String) -> Unit = {},
        onShowFailed: (String) -> Unit = {},
    ) {
        CapsuleOverlayHost.showOrUpdateDownload(
            context = context,
            event = event,
            presentation = presentation,
            onUserDismissed = onUserDismissed,
            onTerminalFinished = onTerminalFinished,
            onShowFailed = onShowFailed,
        )
    }

    fun triggerCompletionMorph(
        context: Context,
        eventId: String,
        onTerminalFinished: (String) -> Unit = {},
    ) {
        CapsuleOverlayHost.triggerDownloadCompletionMorph(
            context = context,
            eventId = eventId,
            onTerminalFinished = onTerminalFinished,
        )
    }

    fun dismiss(eventId: String? = null) {
        CapsuleOverlayHost.dismiss(OverlayKind.DOWNLOAD, eventId)
    }

    fun removeOverlayImmediate() {
        CapsuleOverlayHost.removeOverlayImmediate()
    }
}
