package io.github.venompool888.fluidcapsule.overlay

import android.app.Notification
import io.github.venompool888.fluidcapsule.core.CapsuleAction
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.core.CapsulePrivacy
import io.github.venompool888.fluidcapsule.publisher.NotificationFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class OtpOverlayPolicyTest {
    @Test
    fun acceptsValidOtpWhenAllConditionsMet() {
        val presentation = OtpOverlayPolicy.evaluate(
            event = baseOtpEvent(accentColor = 0x001A73E8, expiresAtMillis = 10_000L + 60_000L),
            overlayEnabled = true,
            canDrawOverlays = true,
            isKeyguardLocked = false,
            isInteractive = true,
            onlyAlertOnce = false,
            maskClipboardPreview = false,
            nowMillis = 10_000L,
        )

        assertNotNull(presentation)
        requireNotNull(presentation)
        assertEquals("otp-1", presentation.eventId)
        assertEquals("482913", presentation.otp)
        assertEquals("银行短信", presentation.sourceLabel)
        assertEquals(0xFF1A73E8.toInt(), presentation.accentColor)
        assertTrue(presentation.showCodeDirectly)
        assertEquals(OtpOverlayPolicy.DEFAULT_DISPLAY_DURATION_MS, presentation.displayDurationMs)
        assertEquals("Copied 482913", presentation.copiedLabel())
        assertEquals("已复制 482913", presentation.copiedLabel(Locale.SIMPLIFIED_CHINESE))
        assertEquals("Скопировано: 482913", presentation.copiedLabel(Locale.forLanguageTag("ru")))
    }

    @Test
    fun rejectsNonOtpInvalidActionOrBlockedDeviceStates() {
        val valid = baseOtpEvent()
        assertNull(
            OtpOverlayPolicy.evaluate(
                event = valid,
                overlayEnabled = false,
                canDrawOverlays = true,
                isKeyguardLocked = false,
                isInteractive = true,
                onlyAlertOnce = false,
                maskClipboardPreview = false,
                nowMillis = 1_000L,
            ),
        )
        assertNull(
            OtpOverlayPolicy.evaluate(
                event = valid,
                overlayEnabled = true,
                canDrawOverlays = false,
                isKeyguardLocked = false,
                isInteractive = true,
                onlyAlertOnce = false,
                maskClipboardPreview = false,
                nowMillis = 1_000L,
            ),
        )
        assertNull(
            OtpOverlayPolicy.evaluate(
                event = valid,
                overlayEnabled = true,
                canDrawOverlays = true,
                isKeyguardLocked = true,
                isInteractive = true,
                onlyAlertOnce = false,
                maskClipboardPreview = false,
                nowMillis = 1_000L,
            ),
        )
        assertNull(
            OtpOverlayPolicy.evaluate(
                event = valid,
                overlayEnabled = true,
                canDrawOverlays = true,
                isKeyguardLocked = false,
                isInteractive = false,
                onlyAlertOnce = false,
                maskClipboardPreview = false,
                nowMillis = 1_000L,
            ),
        )
        assertNull(
            OtpOverlayPolicy.evaluate(
                event = valid,
                overlayEnabled = true,
                canDrawOverlays = true,
                isKeyguardLocked = false,
                isInteractive = true,
                onlyAlertOnce = true,
                maskClipboardPreview = false,
                nowMillis = 1_000L,
            ),
        )

        listOf(
            CapsuleKind.NOTIFICATION,
            CapsuleKind.VERIFICATION,
            CapsuleKind.CUSTOM,
        ).forEach { nonOtpKind ->
            assertNull(
                OtpOverlayPolicy.evaluate(
                    event = valid.copy(kind = nonOtpKind),
                    overlayEnabled = true,
                    canDrawOverlays = true,
                    isKeyguardLocked = false,
                    isInteractive = true,
                    onlyAlertOnce = false,
                    maskClipboardPreview = false,
                    nowMillis = 1_000L,
                ),
            )
        }

        assertNull(
            OtpOverlayPolicy.evaluate(
                event = valid.copy(action = CapsuleAction.OpenVerificationLink("https://example.test")),
                overlayEnabled = true,
                canDrawOverlays = true,
                isKeyguardLocked = false,
                isInteractive = true,
                onlyAlertOnce = false,
                maskClipboardPreview = false,
                nowMillis = 1_000L,
            ),
        )
        assertNull(
            OtpOverlayPolicy.evaluate(
                event = valid.copy(action = CapsuleAction.CopySensitiveText("12")),
                overlayEnabled = true,
                canDrawOverlays = true,
                isKeyguardLocked = false,
                isInteractive = true,
                onlyAlertOnce = false,
                maskClipboardPreview = false,
                nowMillis = 1_000L,
            ),
        )
    }

    @Test
    fun respectsPrivacyMaskingFallbackAccentAndDurationClamping() {
        val hidden = OtpOverlayPolicy.evaluate(
            event = baseOtpEvent(
                privacy = CapsulePrivacy.HIDE_SENSITIVE,
                accentColor = Notification.COLOR_DEFAULT,
                expiresAtMillis = 1_500L,
                sourceLabel = "  ",
            ),
            overlayEnabled = true,
            canDrawOverlays = true,
            isKeyguardLocked = false,
            isInteractive = true,
            onlyAlertOnce = false,
            maskClipboardPreview = false,
            nowMillis = 1_000L,
        )
        requireNotNull(hidden)
        assertFalse(hidden.showCodeDirectly)
        assertEquals("Code copied", hidden.copiedLabel())
        assertEquals("验证码已复制", hidden.copiedLabel(Locale.SIMPLIFIED_CHINESE))
        assertEquals("Код скопирован", hidden.copiedLabel(Locale.forLanguageTag("ru")))
        assertEquals(NotificationFactory.DEFAULT_ACCENT_COLOR, hidden.accentColor)
        assertEquals(OtpOverlayPolicy.MIN_DISPLAY_DURATION_MS, hidden.displayDurationMs)
        assertNull(hidden.sourceLabel)

        val maskedClipboard = OtpOverlayPolicy.evaluate(
            event = baseOtpEvent(
                privacy = CapsulePrivacy.SHOW_FULL,
                expiresAtMillis = 10_000L,
            ),
            overlayEnabled = true,
            canDrawOverlays = true,
            isKeyguardLocked = false,
            isInteractive = true,
            onlyAlertOnce = false,
            maskClipboardPreview = true,
            nowMillis = 2_000L,
        )
        requireNotNull(maskedClipboard)
        assertTrue(maskedClipboard.showCodeDirectly)
        assertEquals("Code copied", maskedClipboard.copiedLabel())
        assertEquals(8_000L, maskedClipboard.displayDurationMs)
    }

    @Test
    fun selectsAccessibilityIslandOrFallbackSurfaceMode() {
        val event = baseOtpEvent()

        val islandNoOverlayPerm = OtpOverlayPolicy.evaluate(
            event = event,
            overlayEnabled = true,
            canDrawOverlays = false,
            isKeyguardLocked = false,
            isInteractive = true,
            onlyAlertOnce = false,
            maskClipboardPreview = false,
            hasAccessibilityOverlay = true,
            nowMillis = 1_000L,
        )
        requireNotNull(islandNoOverlayPerm)
        assertEquals(OtpOverlaySurfaceMode.ACCESSIBILITY_ISLAND, islandNoOverlayPerm.surfaceMode)

        val islandWithOverlayPerm = OtpOverlayPolicy.evaluate(
            event = event,
            overlayEnabled = true,
            canDrawOverlays = true,
            isKeyguardLocked = false,
            isInteractive = true,
            onlyAlertOnce = false,
            maskClipboardPreview = false,
            hasAccessibilityOverlay = true,
            nowMillis = 1_000L,
        )
        requireNotNull(islandWithOverlayPerm)
        assertEquals(OtpOverlaySurfaceMode.ACCESSIBILITY_ISLAND, islandWithOverlayPerm.surfaceMode)

        val fallback = OtpOverlayPolicy.evaluate(
            event = event,
            overlayEnabled = true,
            canDrawOverlays = true,
            isKeyguardLocked = false,
            isInteractive = true,
            onlyAlertOnce = false,
            maskClipboardPreview = false,
            hasAccessibilityOverlay = false,
            nowMillis = 1_000L,
        )
        requireNotNull(fallback)
        assertEquals(OtpOverlaySurfaceMode.APP_OVERLAY_FALLBACK, fallback.surfaceMode)
    }

    @Test
    fun dynamicIslandGeometryAlignsToPixelPunchHoleAndHandlesFallbacks() {
        val pixelSpec = DynamicIslandGeometry.compute(
            screenWidthPx = 1344,
            screenHeightPx = 2992,
            density = 3f,
            statusBarTopPx = 200,
            holeRect = CutoutRectPx(left = 624, top = 52, right = 720, bottom = 148),
        )
        assertTrue(pixelSpec.hasCenteredHole)
        assertEquals(120, pixelSpec.islandHeightPx)
        assertEquals(126, pixelSpec.holeDeadZoneWidthPx)
        assertEquals(40, pixelSpec.pillTopYPx)
        assertEquals(0, pixelSpec.offsetXPx)
        assertTrue(pixelSpec.pillTopYPx + pixelSpec.islandHeightPx <= 200)

        val tallBoundingSpec = DynamicIslandGeometry.compute(
            screenWidthPx = 1344,
            screenHeightPx = 2992,
            density = 3f,
            statusBarTopPx = 200,
            holeRect = CutoutRectPx(left = 618, top = 0, right = 727, bottom = 200),
        )
        assertTrue(tallBoundingSpec.hasCenteredHole)
        assertEquals(133, tallBoundingSpec.islandHeightPx)
        assertEquals(139, tallBoundingSpec.holeDeadZoneWidthPx)
        // Tall top bounding rect (0..200, width 109): physical lens sits at bottom (91..200),
        // centerY = 200 - 109/2 = 145.5, pillTopY = round(145.5 - 133/2) = 79.
        assertEquals(79, tallBoundingSpec.pillTopYPx)
        assertTrue(tallBoundingSpec.pillTopYPx <= 200 - 109)
        assertTrue(tallBoundingSpec.pillTopYPx + tallBoundingSpec.islandHeightPx >= 200)

        val noCutoutSpec = DynamicIslandGeometry.compute(
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            density = 3f,
            statusBarTopPx = 120,
            holeRect = null,
        )
        assertFalse(noCutoutSpec.hasCenteredHole)
        assertEquals(0, noCutoutSpec.holeDeadZoneWidthPx)
        assertEquals(114, noCutoutSpec.islandHeightPx)
        assertEquals(3, noCutoutSpec.pillTopYPx)
        assertEquals(0, noCutoutSpec.offsetXPx)

        val cornerCutoutSpec = DynamicIslandGeometry.compute(
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            density = 3f,
            statusBarTopPx = 120,
            holeRect = CutoutRectPx(left = 40, top = 24, right = 120, bottom = 104),
        )
        assertFalse(cornerCutoutSpec.hasCenteredHole)
        assertEquals(0, cornerCutoutSpec.holeDeadZoneWidthPx)
    }

    @Test
    fun rejectsOtpOverlayInLandscapeFullscreen() {
        assertNull(
            OtpOverlayPolicy.evaluate(
                event = baseOtpEvent(),
                overlayEnabled = true,
                canDrawOverlays = true,
                isKeyguardLocked = false,
                isInteractive = true,
                onlyAlertOnce = false,
                maskClipboardPreview = false,
                hasAccessibilityOverlay = true,
                isLandscapeFullscreen = true,
                nowMillis = 1_000L,
            ),
        )
    }

    private fun baseOtpEvent(
        privacy: CapsulePrivacy = CapsulePrivacy.SHOW_FULL,
        accentColor: Int = NotificationFactory.DEFAULT_ACCENT_COLOR,
        expiresAtMillis: Long = 301_000L,
        sourceLabel: String? = "银行短信",
    ) = CapsuleEvent(
        sourcePackage = "com.android.mms",
        sourceLabel = sourceLabel,
        eventId = "otp-1",
        kind = CapsuleKind.OTP,
        title = "登录验证码",
        shortText = "482913",
        body = "5 分钟内有效 · 点击复制",
        action = CapsuleAction.CopySensitiveText("482913"),
        privacy = privacy,
        createdAtMillis = 1_000L,
        expiresAtMillis = expiresAtMillis,
        dedupeKey = "otp:482913",
        accentColor = accentColor,
    )
}
