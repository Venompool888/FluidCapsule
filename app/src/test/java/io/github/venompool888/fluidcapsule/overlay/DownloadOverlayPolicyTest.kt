package io.github.venompool888.fluidcapsule.overlay

import android.app.Notification
import io.github.venompool888.fluidcapsule.core.CapsuleAction
import io.github.venompool888.fluidcapsule.core.CapsuleDownloadProgress
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.core.CapsulePrivacy
import io.github.venompool888.fluidcapsule.core.DownloadStatus
import io.github.venompool888.fluidcapsule.settings.DownloadRingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class DownloadOverlayPolicyTest {
    @Test
    fun selectsAccessibilityIslandOrFallbackAndRejectsLockedMutedOrDisabled() {
        val event = downloadEvent(downloadedBytes = 48_000_000L, totalBytes = 120_000_000L)

        val island = DownloadOverlayPolicy.evaluate(
            event = event,
            downloadCapsuleEnabled = true,
            canDrawOverlays = false,
            hasAccessibilityOverlay = true,
            isKeyguardLocked = false,
            isInteractive = true,
            isMutedForEvent = false,
            ringMode = DownloadRingMode.PERCENT,
        )
        assertNotNull(island)
        requireNotNull(island)
        assertEquals(DownloadOverlaySurfaceMode.ACCESSIBILITY_ISLAND, island.surfaceMode)
        assertEquals("24s left", island.etaLabel)
        assertEquals("40%", island.ringCenterLabel)
        assertEquals("48M/120M", island.compactSizeLabel)
        assertTrue(island.canToggleRingMode)

        val ruIsland = DownloadOverlayPolicy.evaluate(
            event = event,
            downloadCapsuleEnabled = true,
            canDrawOverlays = false,
            hasAccessibilityOverlay = true,
            isKeyguardLocked = false,
            isInteractive = true,
            isMutedForEvent = false,
            ringMode = DownloadRingMode.PERCENT,
            locale = Locale.forLanguageTag("ru"),
        )!!
        assertEquals("Ост. 24 с", ruIsland.etaLabel)

        val sizeMode = DownloadOverlayPolicy.evaluate(
            event = event,
            downloadCapsuleEnabled = true,
            canDrawOverlays = true,
            hasAccessibilityOverlay = false,
            isKeyguardLocked = false,
            isInteractive = true,
            isMutedForEvent = false,
            ringMode = DownloadRingMode.SIZE,
        )
        assertNotNull(sizeMode)
        requireNotNull(sizeMode)
        assertEquals(DownloadOverlaySurfaceMode.APP_OVERLAY_FALLBACK, sizeMode.surfaceMode)
        assertEquals("48M", sizeMode.ringCenterLabel)

        assertNull(
            DownloadOverlayPolicy.evaluate(
                event = event,
                downloadCapsuleEnabled = false,
                canDrawOverlays = true,
                hasAccessibilityOverlay = true,
                isKeyguardLocked = false,
                isInteractive = true,
                isMutedForEvent = false,
                ringMode = DownloadRingMode.PERCENT,
            ),
        )
        assertNull(
            DownloadOverlayPolicy.evaluate(
                event = event,
                downloadCapsuleEnabled = true,
                canDrawOverlays = true,
                hasAccessibilityOverlay = true,
                isKeyguardLocked = true,
                isInteractive = true,
                isMutedForEvent = false,
                ringMode = DownloadRingMode.PERCENT,
            ),
        )
        assertNull(
            DownloadOverlayPolicy.evaluate(
                event = event,
                downloadCapsuleEnabled = true,
                canDrawOverlays = true,
                hasAccessibilityOverlay = true,
                isKeyguardLocked = false,
                isInteractive = false,
                isMutedForEvent = false,
                ringMode = DownloadRingMode.PERCENT,
            ),
        )
        assertNull(
            DownloadOverlayPolicy.evaluate(
                event = event,
                downloadCapsuleEnabled = true,
                canDrawOverlays = true,
                hasAccessibilityOverlay = true,
                isKeyguardLocked = false,
                isInteractive = true,
                isMutedForEvent = true,
                ringMode = DownloadRingMode.PERCENT,
            ),
        )
    }

    @Test
    fun disablesRingModeToggleWhenBytesAreUnavailable() {
        val driveEvent = downloadEvent(downloadedBytes = null, totalBytes = null)
        val presentation = DownloadOverlayPolicy.evaluate(
            event = driveEvent,
            downloadCapsuleEnabled = true,
            canDrawOverlays = true,
            hasAccessibilityOverlay = true,
            isKeyguardLocked = false,
            isInteractive = true,
            isMutedForEvent = false,
            ringMode = DownloadRingMode.SIZE,
        )
        assertNotNull(presentation)
        requireNotNull(presentation)
        assertFalse(presentation.canToggleRingMode)
        assertEquals("40%", presentation.ringCenterLabel)
    }

    @Test
    fun rejectsDownloadOverlayInLandscapeFullscreen() {
        val event = downloadEvent(downloadedBytes = 48_000_000L, totalBytes = 120_000_000L)
        assertNull(
            DownloadOverlayPolicy.evaluate(
                event = event,
                downloadCapsuleEnabled = true,
                canDrawOverlays = true,
                hasAccessibilityOverlay = true,
                isKeyguardLocked = false,
                isInteractive = true,
                isMutedForEvent = false,
                ringMode = DownloadRingMode.PERCENT,
                isLandscapeFullscreen = true,
            ),
        )
    }

    private fun downloadEvent(
        downloadedBytes: Long?,
        totalBytes: Long?,
    ) = CapsuleEvent(
        sourcePackage = "com.google.android.apps.docs",
        sourceLabel = "Drive",
        eventId = "dl-key",
        kind = CapsuleKind.CUSTOM,
        title = "Downloading 1 item",
        shortText = "40%",
        body = "剩 24秒 · 40%",
        action = CapsuleAction.None,
        privacy = CapsulePrivacy.SHOW_FULL,
        createdAtMillis = 1_000L,
        expiresAtMillis = 61_000L,
        dedupeKey = "dl-key",
        progress = 400,
        progressMax = 1000,
        progressIndeterminate = false,
        accentColor = Notification.COLOR_DEFAULT,
        downloadProgress = CapsuleDownloadProgress(
            status = DownloadStatus.ACTIVE,
            fraction = 0.40f,
            percent = 40,
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            etaSeconds = 24L,
            itemLabel = "Downloading 1 item",
        ),
    )
}
