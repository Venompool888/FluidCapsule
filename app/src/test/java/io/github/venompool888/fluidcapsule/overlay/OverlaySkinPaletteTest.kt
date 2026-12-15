package io.github.venompool888.fluidcapsule.overlay

import android.graphics.Color
import io.github.venompool888.fluidcapsule.core.DownloadStatus
import io.github.venompool888.fluidcapsule.settings.ResolvedCapsuleSkin
import io.github.venompool888.fluidcapsule.settings.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlaySkinPaletteTest {
    private val sampleDynamicPalette = DynamicColorPalette(
        primaryColor = 0xFF38BDF8.toInt(),
        secondaryColor = 0xFF818CF8.toInt(),
        highlightColor = 0xFFE0F2FE.toInt(),
        glowColor = 0x8A38BDF8.toInt(),
    )

    @Test
    fun pixelMinimalDownloadDisablesLuminousEffectsAndUsesMatteHairline() {
        val tokens = OverlaySkinPalette.forDownload(
            skin = ResolvedCapsuleSkin.PIXEL_MINIMAL,
            isIsland = true,
            isNight = true,
            status = DownloadStatus.ACTIVE,
            hasFullColorIcon = true,
            dynamicPalette = sampleDynamicPalette,
            presentationAccentColor = 0xFF3253FF.toInt(),
        )

        assertEquals(RingVisualStyle.MINIMAL, tokens.ringStyle)
        assertFalse(tokens.useLuminousBadgeRing)
        assertEquals(0f, tokens.badgeStrokeWidthDp, 0.001f)
        assertEquals(Color.TRANSPARENT, tokens.badgeStrokeColor)
        assertEquals(OverlaySkinPalette.PIXEL_ISLAND_HAIRLINE, tokens.pillStrokeColor)
        assertEquals(tokens.ringPrimaryColor, tokens.ringSecondaryColor)
        assertEquals(tokens.ringPrimaryColor, tokens.ringHighlightColor)
        assertEquals(OverlaySkinPalette.PIXEL_CLEAN_ACCENT_LIGHT, tokens.ringPrimaryColor)
        assertEquals(SystemMaterialYouColors.CLEAN_MINIMAL.accentLight, tokens.ringPrimaryColor)
    }

    @Test
    fun pixelMinimalAdaptsWhenCustomDynamicColorsPassed() {
        val customWallpaperColors = SystemMaterialYouColors(
            accentLight = 0xFFFFB77C.toInt(),
            accentOnContainerDark = 0xFFFFDCC2.toInt(),
            accentDark = 0xFF8B5000.toInt(),
            accentContainerDark = 0xFF6B3B00.toInt(),
            neutralLight = 0xFFFFF8F5.toInt(),
            neutralDark = 0xFF201A17.toInt(),
        )
        val dlTokens = OverlaySkinPalette.forDownload(
            skin = ResolvedCapsuleSkin.PIXEL_MINIMAL,
            isIsland = true,
            isNight = true,
            status = DownloadStatus.ACTIVE,
            hasFullColorIcon = false,
            dynamicPalette = sampleDynamicPalette,
            presentationAccentColor = 0xFF3253FF.toInt(),
            materialYou = customWallpaperColors,
        )
        val otpTokens = OverlaySkinPalette.forOtp(
            skin = ResolvedCapsuleSkin.PIXEL_MINIMAL,
            isIsland = true,
            isNight = true,
            accentColor = 0xFF3253FF.toInt(),
            materialYou = customWallpaperColors,
        )

        assertEquals(RingVisualStyle.MINIMAL, dlTokens.ringStyle)
        assertEquals(0xFFFFB77C.toInt(), dlTokens.ringPrimaryColor)
        assertEquals(0xFF6B3B00.toInt(), dlTokens.badgeFillColor)
        assertEquals(0xFF6B3B00.toInt(), otpTokens.badgeColor)
        assertEquals(0xFFFFB77C.toInt(), otpTokens.copyIconTint)
    }

    @Test
    fun samsungLuminousDownloadPreservesGlowingRingAndColoredBorders() {
        val tokens = OverlaySkinPalette.forDownload(
            skin = ResolvedCapsuleSkin.SAMSUNG_LUMINOUS,
            isIsland = true,
            isNight = true,
            status = DownloadStatus.ACTIVE,
            hasFullColorIcon = true,
            dynamicPalette = sampleDynamicPalette,
            presentationAccentColor = 0xFF3253FF.toInt(),
        )

        assertEquals(RingVisualStyle.LUMINOUS, tokens.ringStyle)
        assertTrue(tokens.useLuminousBadgeRing)
        assertEquals(1.5f, tokens.badgeStrokeWidthDp, 0.001f)
        assertEquals(sampleDynamicPalette.primaryColor, tokens.badgeStrokeColor)
        assertNotEquals(OverlaySkinPalette.PIXEL_ISLAND_HAIRLINE, tokens.pillStrokeColor)
        assertEquals(sampleDynamicPalette.primaryColor, tokens.ringPrimaryColor)
        assertEquals(sampleDynamicPalette.secondaryColor, tokens.ringSecondaryColor)
        assertEquals(sampleDynamicPalette.highlightColor, tokens.ringHighlightColor)
    }

    @Test
    fun otpTokensDifferCleanlyBetweenPixelMinimalAndSamsungLuminous() {
        val pixelIsland = OverlaySkinPalette.forOtp(
            skin = ResolvedCapsuleSkin.PIXEL_MINIMAL,
            isIsland = true,
            isNight = true,
            accentColor = 0xFF3253FF.toInt(),
        )
        val samsungIsland = OverlaySkinPalette.forOtp(
            skin = ResolvedCapsuleSkin.SAMSUNG_LUMINOUS,
            isIsland = true,
            isNight = true,
            accentColor = 0xFF3253FF.toInt(),
        )

        assertEquals(OverlaySkinPalette.PIXEL_ISLAND_HAIRLINE, pixelIsland.pillStrokeColor)
        assertEquals(1.0f, pixelIsland.pillStrokeWidthDp, 0.001f)
        assertEquals(OverlaySkinPalette.PIXEL_CLEAN_CONTAINER_DARK, pixelIsland.badgeColor)
        assertEquals(OverlaySkinPalette.PIXEL_CLEAN_ACCENT_LIGHT, pixelIsland.copyIconTint)

        assertEquals(0x5C38BDF8, samsungIsland.pillStrokeColor)
        assertEquals(1.25f, samsungIsland.pillStrokeWidthDp, 0.001f)
        assertEquals(0xFF3253FF.toInt(), samsungIsland.badgeColor)
    }

    @Test
    fun resolveNightModeRespectsExplicitUserThemeModeOverSystemUiMode() {
        assertTrue(OverlaySkinPalette.resolveNightMode(ThemeMode.DARK, systemNightMode = false))
        assertTrue(OverlaySkinPalette.resolveNightMode(ThemeMode.DARK, systemNightMode = true))

        assertFalse(OverlaySkinPalette.resolveNightMode(ThemeMode.LIGHT, systemNightMode = true))
        assertFalse(OverlaySkinPalette.resolveNightMode(ThemeMode.LIGHT, systemNightMode = false))

        assertTrue(OverlaySkinPalette.resolveNightMode(ThemeMode.SYSTEM, systemNightMode = true))
        assertFalse(OverlaySkinPalette.resolveNightMode(ThemeMode.SYSTEM, systemNightMode = false))

        val forcedDarkOtp = OverlaySkinPalette.forOtp(
            skin = ResolvedCapsuleSkin.PIXEL_MINIMAL,
            isIsland = false,
            isNight = OverlaySkinPalette.resolveNightMode(ThemeMode.DARK, systemNightMode = false),
            accentColor = 0xFF3253FF.toInt(),
        )
        val forcedLightOtp = OverlaySkinPalette.forOtp(
            skin = ResolvedCapsuleSkin.PIXEL_MINIMAL,
            isIsland = false,
            isNight = OverlaySkinPalette.resolveNightMode(ThemeMode.LIGHT, systemNightMode = true),
            accentColor = 0xFF3253FF.toInt(),
        )
        assertNotEquals(forcedDarkOtp.pillSurfaceColor, forcedLightOtp.pillSurfaceColor)
        assertNotEquals(forcedDarkOtp.otpTextColor, forcedLightOtp.otpTextColor)
    }
}
