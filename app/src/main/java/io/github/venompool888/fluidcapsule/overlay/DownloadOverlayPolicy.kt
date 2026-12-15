package io.github.venompool888.fluidcapsule.overlay

import android.app.PendingIntent
import io.github.venompool888.fluidcapsule.core.CapsuleAction
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.DownloadStatus
import io.github.venompool888.fluidcapsule.integration.DownloadDisplayFormatter
import io.github.venompool888.fluidcapsule.publisher.NotificationFactory
import io.github.venompool888.fluidcapsule.settings.DownloadRingMode
import java.util.Locale

internal enum class DownloadOverlaySurfaceMode {
    ACCESSIBILITY_ISLAND,
    APP_OVERLAY_FALLBACK,
}

internal data class DownloadOverlayPresentation(
    val eventId: String,
    val sessionId: Long = 0L,
    val sourcePackage: String,
    val sourceLabel: String?,
    val title: String,
    val etaLabel: String,
    val ringCenterLabel: String,
    val secondarySizeLabel: String?,
    val compactSizeLabel: String?,
    val fraction: Float?,
    val indeterminate: Boolean,
    val accentColor: Int,
    val status: DownloadStatus,
    val canToggleRingMode: Boolean,
    val openIntent: PendingIntent?,
    val surfaceMode: DownloadOverlaySurfaceMode = DownloadOverlaySurfaceMode.ACCESSIBILITY_ISLAND,
)

internal object DownloadOverlayPolicy {
    fun evaluate(
        event: CapsuleEvent,
        downloadCapsuleEnabled: Boolean,
        canDrawOverlays: Boolean,
        hasAccessibilityOverlay: Boolean,
        isKeyguardLocked: Boolean,
        isInteractive: Boolean,
        isMutedForEvent: Boolean,
        ringMode: DownloadRingMode,
        locale: Locale = Locale.ENGLISH,
        isLandscapeFullscreen: Boolean = false,
    ): DownloadOverlayPresentation? {
        if (!downloadCapsuleEnabled ||
            isKeyguardLocked ||
            !isInteractive ||
            isMutedForEvent ||
            isLandscapeFullscreen
        ) {
            return null
        }
        val progress = event.downloadProgress ?: return null
        val surfaceMode = when {
            hasAccessibilityOverlay -> DownloadOverlaySurfaceMode.ACCESSIBILITY_ISLAND
            canDrawOverlays -> DownloadOverlaySurfaceMode.APP_OVERLAY_FALLBACK
            else -> return null
        }
        val accentColor = NotificationFactory.resolveAccentColor(event.accentColor)
        val etaLabel = DownloadDisplayFormatter.formatEtaCompact(
            etaSeconds = progress.etaSeconds,
            status = progress.status,
            indeterminate = event.progressIndeterminate,
            locale = locale,
        )
        val ringCenterLabel = DownloadDisplayFormatter.formatRingCenter(
            progress = progress,
            mode = ringMode,
        )
        val secondarySizeLabel = DownloadDisplayFormatter.formatSizeSummary(
            downloadedBytes = progress.downloadedBytes,
            totalBytes = progress.totalBytes,
            locale = locale,
        )
        val compactSizeLabel = DownloadDisplayFormatter.formatCompactSizeSummary(
            downloadedBytes = progress.downloadedBytes,
            totalBytes = progress.totalBytes,
        )
        val canToggleRingMode = progress.status == DownloadStatus.ACTIVE &&
            (progress.downloadedBytes != null || progress.totalBytes != null)
        val openIntent = (event.action as? CapsuleAction.OpenOriginal)?.pendingIntent

        return DownloadOverlayPresentation(
            eventId = event.eventId,
            sessionId = progress.sessionId,
            sourcePackage = event.sourcePackage,
            sourceLabel = event.sourceLabel?.trim()?.takeIf(String::isNotEmpty),
            title = event.title,
            etaLabel = etaLabel,
            ringCenterLabel = ringCenterLabel,
            secondarySizeLabel = secondarySizeLabel,
            compactSizeLabel = compactSizeLabel,
            fraction = progress.fraction,
            indeterminate = event.progressIndeterminate && progress.fraction == null,
            accentColor = accentColor,
            status = progress.status,
            canToggleRingMode = canToggleRingMode,
            openIntent = openIntent,
            surfaceMode = surfaceMode,
        )
    }
}
