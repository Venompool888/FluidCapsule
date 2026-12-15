package io.github.venompool888.fluidcapsule.overlay

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import io.github.venompool888.fluidcapsule.core.DownloadStatus
import io.github.venompool888.fluidcapsule.settings.ResolvedCapsuleSkin
import io.github.venompool888.fluidcapsule.settings.ThemeMode
import io.github.venompool888.fluidcapsule.settings.UserSettings

internal data class SystemMaterialYouColors(
    val accentLight: Int,
    val accentOnContainerDark: Int,
    val accentDark: Int,
    val accentContainerDark: Int,
    val neutralLight: Int,
    val neutralDark: Int,
) {
    companion object {
        val CLEAN_MINIMAL = SystemMaterialYouColors(
            accentLight = OverlaySkinPalette.PIXEL_CLEAN_ACCENT_LIGHT,
            accentOnContainerDark = OverlaySkinPalette.PIXEL_CLEAN_ON_CONTAINER,
            accentDark = OverlaySkinPalette.PIXEL_CLEAN_ACCENT_DARK,
            accentContainerDark = OverlaySkinPalette.PIXEL_CLEAN_CONTAINER_DARK,
            neutralLight = OverlaySkinPalette.PIXEL_CLEAN_NEUTRAL_LIGHT,
            neutralDark = OverlaySkinPalette.PIXEL_CLEAN_NEUTRAL_DARK,
        )

        val FALLBACK = CLEAN_MINIMAL

        fun fromContext(context: Context): SystemMaterialYouColors {
            fun resolveColor(resId: Int, fallback: Int): Int =
                runCatching { context.getColor(resId) }.getOrDefault(fallback)
            return SystemMaterialYouColors(
                accentLight = resolveColor(
                    android.R.color.system_accent1_200,
                    OverlaySkinPalette.PIXEL_ACCENT_LIGHT_FALLBACK,
                ),
                accentOnContainerDark = resolveColor(
                    android.R.color.system_accent1_100,
                    OverlaySkinPalette.PIXEL_ACCENT_ON_CONTAINER_FALLBACK,
                ),
                accentDark = resolveColor(
                    android.R.color.system_accent1_600,
                    OverlaySkinPalette.PIXEL_ACCENT_DARK_FALLBACK,
                ),
                accentContainerDark = resolveColor(
                    android.R.color.system_accent1_700,
                    OverlaySkinPalette.PIXEL_ACCENT_CONTAINER_DARK_FALLBACK,
                ),
                neutralLight = resolveColor(
                    android.R.color.system_neutral1_50,
                    OverlaySkinPalette.PIXEL_NEUTRAL_LIGHT_FALLBACK,
                ),
                neutralDark = resolveColor(
                    android.R.color.system_neutral1_900,
                    OverlaySkinPalette.PIXEL_NEUTRAL_DARK_FALLBACK,
                ),
            )
        }
    }
}

internal data class DownloadOverlaySkinTokens(
    val ringStyle: RingVisualStyle,
    val useLuminousBadgeRing: Boolean,
    val pillSurfaceColor: Int,
    val pillStrokeColor: Int,
    val pillStrokeWidthDp: Float,
    val pillRippleColor: Int,
    val badgeFillColor: Int,
    val badgeStrokeColor: Int,
    val badgeStrokeWidthDp: Float,
    val badgeGlyphTint: Int,
    val titleColor: Int,
    val etaColor: Int,
    val secondaryColor: Int,
    val ringTrackColor: Int,
    val ringPrimaryColor: Int,
    val ringSecondaryColor: Int,
    val ringHighlightColor: Int,
    val ringLabelColor: Int,
    val ringSuccessColor: Int,
    val ringFailureColor: Int,
)

internal data class OtpOverlaySkinTokens(
    val pillSurfaceColor: Int,
    val pillStrokeColor: Int,
    val pillStrokeWidthDp: Float,
    val pillRippleColor: Int,
    val badgeColor: Int,
    val badgeGlyphTint: Int,
    val sourceLabelColor: Int,
    val otpTextColor: Int,
    val copyChipColor: Int,
    val copyIconTint: Int,
    val copiedBadgeColor: Int,
    val copiedBadgeGlyphTint: Int,
    val copiedTextColor: Int,
)

internal object OverlaySkinPalette {
    const val PIXEL_CLEAN_ACCENT_LIGHT = 0xFF93AEFF.toInt()
    const val PIXEL_CLEAN_ON_CONTAINER = 0xFFDDE5FF.toInt()
    const val PIXEL_CLEAN_ACCENT_DARK = 0xFF3253FF.toInt()
    const val PIXEL_CLEAN_CONTAINER_DARK = 0xFF1E2F6B.toInt()
    const val PIXEL_CLEAN_NEUTRAL_LIGHT = 0xFFF8F9FC.toInt()
    const val PIXEL_CLEAN_NEUTRAL_DARK = 0xFF181C24.toInt()

    const val PIXEL_ACCENT_LIGHT_FALLBACK = 0xFFA8C7FA.toInt()
    const val PIXEL_ACCENT_ON_CONTAINER_FALLBACK = 0xFFD3E3FD.toInt()
    const val PIXEL_ACCENT_CONTAINER_DARK_FALLBACK = 0xFF0842A0.toInt()
    const val PIXEL_ACCENT_DARK_FALLBACK = 0xFF1A73E8.toInt()
    const val PIXEL_NEUTRAL_LIGHT_FALLBACK = 0xFFFDFDFD.toInt()
    const val PIXEL_NEUTRAL_DARK_FALLBACK = 0xFF1F1F1F.toInt()
    const val PIXEL_SUCCESS_DARK = 0xFF81C995.toInt()
    const val PIXEL_SUCCESS_CONTAINER_DARK = 0xFF1E4620.toInt()
    const val PIXEL_SUCCESS_LIGHT = 0xFF137333.toInt()
    const val PIXEL_SUCCESS_CONTAINER_LIGHT = 0xFFE6F4EA.toInt()
    const val PIXEL_FAILURE_DARK = 0xFFF28B82.toInt()
    const val PIXEL_FAILURE_CONTAINER_DARK = 0xFF5C1916.toInt()
    const val PIXEL_FAILURE_LIGHT = 0xFFC5221F.toInt()
    const val PIXEL_FAILURE_CONTAINER_LIGHT = 0xFFFCE8E6.toInt()
    const val PIXEL_ISLAND_HAIRLINE = 0x24FFFFFF

    private const val PITCH_BLACK = 0xFF000000.toInt()
    private const val SAMSUNG_SUCCESS_MINT = 0xFF2AD4B8.toInt()
    private const val SAMSUNG_FAILURE_CORAL = 0xFFFF6B6B.toInt()
    private const val SAMSUNG_EMERALD_SUCCESS = 0xFF0F7E6A.toInt()
    private const val SAMSUNG_FAILURE_BADGE_RED = 0xFFB3261E.toInt()
    private const val SAMSUNG_BADGE_DARK_FILL = 0xEB0A0D14.toInt()
    private const val PIXEL_ICON_BACKDROP_DARK = 0xFF1C1F24.toInt()

    fun forDownload(
        context: Context,
        skin: ResolvedCapsuleSkin,
        isIsland: Boolean,
        status: DownloadStatus,
        hasFullColorIcon: Boolean,
        dynamicPalette: DynamicColorPalette,
        presentationAccentColor: Int,
    ): DownloadOverlaySkinTokens = forDownload(
        skin = skin,
        isIsland = isIsland,
        isNight = isNightMode(context),
        status = status,
        hasFullColorIcon = hasFullColorIcon,
        dynamicPalette = dynamicPalette,
        presentationAccentColor = presentationAccentColor,
        materialYou = if (UserSettings.dynamicColorEnabled(context)) {
            SystemMaterialYouColors.fromContext(context)
        } else {
            SystemMaterialYouColors.CLEAN_MINIMAL
        },
    )

    fun forDownload(
        skin: ResolvedCapsuleSkin,
        isIsland: Boolean,
        isNight: Boolean,
        status: DownloadStatus,
        hasFullColorIcon: Boolean,
        dynamicPalette: DynamicColorPalette,
        presentationAccentColor: Int,
        materialYou: SystemMaterialYouColors = SystemMaterialYouColors.FALLBACK,
    ): DownloadOverlaySkinTokens = when (skin) {
        ResolvedCapsuleSkin.SAMSUNG_LUMINOUS -> buildSamsungDownloadTokens(
            isIsland = isIsland,
            isNight = isNight,
            status = status,
            hasFullColorIcon = hasFullColorIcon,
            dynamicPalette = dynamicPalette,
            presentationAccentColor = presentationAccentColor,
        )
        ResolvedCapsuleSkin.PIXEL_MINIMAL -> buildPixelDownloadTokens(
            isIsland = isIsland,
            isNight = isNight,
            status = status,
            hasFullColorIcon = hasFullColorIcon,
            materialYou = materialYou,
        )
    }

    fun forOtp(
        context: Context,
        skin: ResolvedCapsuleSkin,
        isIsland: Boolean,
        accentColor: Int,
    ): OtpOverlaySkinTokens = forOtp(
        skin = skin,
        isIsland = isIsland,
        isNight = isNightMode(context),
        accentColor = accentColor,
        materialYou = if (UserSettings.dynamicColorEnabled(context)) {
            SystemMaterialYouColors.fromContext(context)
        } else {
            SystemMaterialYouColors.CLEAN_MINIMAL
        },
    )

    fun forOtp(
        skin: ResolvedCapsuleSkin,
        isIsland: Boolean,
        isNight: Boolean,
        accentColor: Int,
        materialYou: SystemMaterialYouColors = SystemMaterialYouColors.FALLBACK,
    ): OtpOverlaySkinTokens = when (skin) {
        ResolvedCapsuleSkin.SAMSUNG_LUMINOUS -> buildSamsungOtpTokens(
            isIsland = isIsland,
            isNight = isNight,
            accentColor = accentColor,
        )
        ResolvedCapsuleSkin.PIXEL_MINIMAL -> buildPixelOtpTokens(
            isIsland = isIsland,
            isNight = isNight,
            materialYou = materialYou,
        )
    }

    private fun buildSamsungDownloadTokens(
        isIsland: Boolean,
        isNight: Boolean,
        status: DownloadStatus,
        hasFullColorIcon: Boolean,
        dynamicPalette: DynamicColorPalette,
        presentationAccentColor: Int,
    ): DownloadOverlaySkinTokens {
        val statusAccent = when (status) {
            DownloadStatus.ACTIVE -> if (hasFullColorIcon) dynamicPalette.primaryColor else presentationAccentColor
            DownloadStatus.COMPLETED -> SAMSUNG_SUCCESS_MINT
            DownloadStatus.FAILED -> SAMSUNG_FAILURE_CORAL
        }
        val pillStrokeColor = when (status) {
            DownloadStatus.ACTIVE -> withAlpha(dynamicPalette.primaryColor, if (isIsland) 0x82 else 0x5E)
            DownloadStatus.COMPLETED -> withAlpha(SAMSUNG_SUCCESS_MINT, 0xC2)
            DownloadStatus.FAILED -> withAlpha(SAMSUNG_FAILURE_CORAL, 0xC2)
        }
        val badgeFillColor = if (hasFullColorIcon) SAMSUNG_BADGE_DARK_FILL else statusAccent
        val badgeStrokeColor = if (hasFullColorIcon) statusAccent else Color.TRANSPARENT
        val badgeStrokeWidthDp = if (hasFullColorIcon) 1.5f else 0f

        return if (isIsland) {
            DownloadOverlaySkinTokens(
                ringStyle = RingVisualStyle.LUMINOUS,
                useLuminousBadgeRing = true,
                pillSurfaceColor = PITCH_BLACK,
                pillStrokeColor = pillStrokeColor,
                pillStrokeWidthDp = 1.25f,
                pillRippleColor = 0x26FFFFFF,
                badgeFillColor = badgeFillColor,
                badgeStrokeColor = badgeStrokeColor,
                badgeStrokeWidthDp = badgeStrokeWidthDp,
                badgeGlyphTint = Color.WHITE,
                titleColor = Color.WHITE,
                etaColor = when (status) {
                    DownloadStatus.ACTIVE -> dynamicPalette.highlightColor
                    DownloadStatus.COMPLETED -> SAMSUNG_SUCCESS_MINT
                    DownloadStatus.FAILED -> SAMSUNG_FAILURE_CORAL
                },
                secondaryColor = when (status) {
                    DownloadStatus.ACTIVE -> 0xB8FFFFFF.toInt()
                    DownloadStatus.COMPLETED -> SAMSUNG_SUCCESS_MINT
                    DownloadStatus.FAILED -> SAMSUNG_FAILURE_CORAL
                },
                ringTrackColor = 0x33FFFFFF,
                ringPrimaryColor = dynamicPalette.primaryColor,
                ringSecondaryColor = dynamicPalette.secondaryColor,
                ringHighlightColor = dynamicPalette.highlightColor,
                ringLabelColor = Color.WHITE,
                ringSuccessColor = SAMSUNG_SUCCESS_MINT,
                ringFailureColor = SAMSUNG_FAILURE_CORAL,
            )
        } else {
            val surfaceColor = if (isNight) 0xED131B2D.toInt() else 0xF8F5F7FF.toInt()
            val titleColor = if (isNight) 0xFFE4E9FA.toInt() else 0xFF141C32.toInt()
            val secondaryTextColor = if (isNight) 0xB8BCC6E3.toInt() else 0xA6434E6B.toInt()
            val rippleColor = if (isNight) 0x24FFFFFF else 0x14000000
            val ringTrackColor = if (isNight) 0x33FFFFFF else 0x1E000000
            DownloadOverlaySkinTokens(
                ringStyle = RingVisualStyle.LUMINOUS,
                useLuminousBadgeRing = true,
                pillSurfaceColor = surfaceColor,
                pillStrokeColor = pillStrokeColor,
                pillStrokeWidthDp = 1.25f,
                pillRippleColor = rippleColor,
                badgeFillColor = badgeFillColor,
                badgeStrokeColor = badgeStrokeColor,
                badgeStrokeWidthDp = badgeStrokeWidthDp,
                badgeGlyphTint = Color.WHITE,
                titleColor = titleColor,
                etaColor = when (status) {
                    DownloadStatus.COMPLETED -> SAMSUNG_EMERALD_SUCCESS
                    DownloadStatus.FAILED -> SAMSUNG_FAILURE_BADGE_RED
                    DownloadStatus.ACTIVE -> secondaryTextColor
                },
                secondaryColor = secondaryTextColor,
                ringTrackColor = ringTrackColor,
                ringPrimaryColor = dynamicPalette.primaryColor,
                ringSecondaryColor = dynamicPalette.secondaryColor,
                ringHighlightColor = dynamicPalette.highlightColor,
                ringLabelColor = titleColor,
                ringSuccessColor = SAMSUNG_EMERALD_SUCCESS,
                ringFailureColor = SAMSUNG_FAILURE_BADGE_RED,
            )
        }
    }

    private fun buildPixelDownloadTokens(
        isIsland: Boolean,
        isNight: Boolean,
        status: DownloadStatus,
        hasFullColorIcon: Boolean,
        materialYou: SystemMaterialYouColors,
    ): DownloadOverlaySkinTokens {
        val useDarkTextSurface = !isIsland && !isNight
        val badgeFillColor = when {
            hasFullColorIcon -> if (useDarkTextSurface) Color.TRANSPARENT else PIXEL_ICON_BACKDROP_DARK
            useDarkTextSurface -> when (status) {
                DownloadStatus.ACTIVE -> materialYou.accentOnContainerDark
                DownloadStatus.COMPLETED -> PIXEL_SUCCESS_CONTAINER_LIGHT
                DownloadStatus.FAILED -> PIXEL_FAILURE_CONTAINER_LIGHT
            }
            else -> when (status) {
                DownloadStatus.ACTIVE -> materialYou.accentContainerDark
                DownloadStatus.COMPLETED -> PIXEL_SUCCESS_CONTAINER_DARK
                DownloadStatus.FAILED -> PIXEL_FAILURE_CONTAINER_DARK
            }
        }
        val badgeGlyphTint = when {
            useDarkTextSurface -> when (status) {
                DownloadStatus.ACTIVE -> materialYou.accentDark
                DownloadStatus.COMPLETED -> PIXEL_SUCCESS_LIGHT
                DownloadStatus.FAILED -> PIXEL_FAILURE_LIGHT
            }
            else -> when (status) {
                DownloadStatus.ACTIVE -> materialYou.accentOnContainerDark
                DownloadStatus.COMPLETED -> PIXEL_SUCCESS_DARK
                DownloadStatus.FAILED -> PIXEL_FAILURE_DARK
            }
        }

        return if (isIsland) {
            val pillStrokeColor = when (status) {
                DownloadStatus.ACTIVE -> PIXEL_ISLAND_HAIRLINE
                DownloadStatus.COMPLETED -> withAlpha(PIXEL_SUCCESS_DARK, 0x42)
                DownloadStatus.FAILED -> withAlpha(PIXEL_FAILURE_DARK, 0x42)
            }
            val titleColor = 0xFFF2F4F8.toInt()
            DownloadOverlaySkinTokens(
                ringStyle = RingVisualStyle.MINIMAL,
                useLuminousBadgeRing = false,
                pillSurfaceColor = PITCH_BLACK,
                pillStrokeColor = pillStrokeColor,
                pillStrokeWidthDp = 1.0f,
                pillRippleColor = 0x1FFFFFFF,
                badgeFillColor = badgeFillColor,
                badgeStrokeColor = Color.TRANSPARENT,
                badgeStrokeWidthDp = 0f,
                badgeGlyphTint = badgeGlyphTint,
                titleColor = titleColor,
                etaColor = when (status) {
                    DownloadStatus.ACTIVE -> materialYou.accentLight
                    DownloadStatus.COMPLETED -> PIXEL_SUCCESS_DARK
                    DownloadStatus.FAILED -> PIXEL_FAILURE_DARK
                },
                secondaryColor = when (status) {
                    DownloadStatus.ACTIVE -> 0xB3FFFFFF.toInt()
                    DownloadStatus.COMPLETED -> PIXEL_SUCCESS_DARK
                    DownloadStatus.FAILED -> PIXEL_FAILURE_DARK
                },
                ringTrackColor = 0x2EFFFFFF,
                ringPrimaryColor = materialYou.accentLight,
                ringSecondaryColor = materialYou.accentLight,
                ringHighlightColor = materialYou.accentLight,
                ringLabelColor = titleColor,
                ringSuccessColor = PIXEL_SUCCESS_DARK,
                ringFailureColor = PIXEL_FAILURE_DARK,
            )
        } else if (isNight) {
            val surfaceColor = withAlpha(materialYou.neutralDark, 0xF2)
            val titleColor = 0xFFF2F4F8.toInt()
            val pillStrokeColor = when (status) {
                DownloadStatus.ACTIVE -> PIXEL_ISLAND_HAIRLINE
                DownloadStatus.COMPLETED -> withAlpha(PIXEL_SUCCESS_DARK, 0x42)
                DownloadStatus.FAILED -> withAlpha(PIXEL_FAILURE_DARK, 0x42)
            }
            DownloadOverlaySkinTokens(
                ringStyle = RingVisualStyle.MINIMAL,
                useLuminousBadgeRing = false,
                pillSurfaceColor = surfaceColor,
                pillStrokeColor = pillStrokeColor,
                pillStrokeWidthDp = 1.0f,
                pillRippleColor = 0x1FFFFFFF,
                badgeFillColor = badgeFillColor,
                badgeStrokeColor = Color.TRANSPARENT,
                badgeStrokeWidthDp = 0f,
                badgeGlyphTint = badgeGlyphTint,
                titleColor = titleColor,
                etaColor = when (status) {
                    DownloadStatus.ACTIVE -> 0xB8E3E3E3.toInt()
                    DownloadStatus.COMPLETED -> PIXEL_SUCCESS_DARK
                    DownloadStatus.FAILED -> PIXEL_FAILURE_DARK
                },
                secondaryColor = 0xB8E3E3E3.toInt(),
                ringTrackColor = 0x2EFFFFFF,
                ringPrimaryColor = materialYou.accentLight,
                ringSecondaryColor = materialYou.accentLight,
                ringHighlightColor = materialYou.accentLight,
                ringLabelColor = titleColor,
                ringSuccessColor = PIXEL_SUCCESS_DARK,
                ringFailureColor = PIXEL_FAILURE_DARK,
            )
        } else {
            val surfaceColor = withAlpha(materialYou.neutralLight, 0xFA)
            val titleColor = 0xFF1F1F1F.toInt()
            val pillStrokeColor = when (status) {
                DownloadStatus.ACTIVE -> 0x1A000000
                DownloadStatus.COMPLETED -> withAlpha(PIXEL_SUCCESS_LIGHT, 0x3D)
                DownloadStatus.FAILED -> withAlpha(PIXEL_FAILURE_LIGHT, 0x3D)
            }
            DownloadOverlaySkinTokens(
                ringStyle = RingVisualStyle.MINIMAL,
                useLuminousBadgeRing = false,
                pillSurfaceColor = surfaceColor,
                pillStrokeColor = pillStrokeColor,
                pillStrokeWidthDp = 1.0f,
                pillRippleColor = 0x12000000,
                badgeFillColor = badgeFillColor,
                badgeStrokeColor = Color.TRANSPARENT,
                badgeStrokeWidthDp = 0f,
                badgeGlyphTint = badgeGlyphTint,
                titleColor = titleColor,
                etaColor = when (status) {
                    DownloadStatus.ACTIVE -> 0xB8444746.toInt()
                    DownloadStatus.COMPLETED -> PIXEL_SUCCESS_LIGHT
                    DownloadStatus.FAILED -> PIXEL_FAILURE_LIGHT
                },
                secondaryColor = 0xB8444746.toInt(),
                ringTrackColor = 0x1C000000,
                ringPrimaryColor = materialYou.accentDark,
                ringSecondaryColor = materialYou.accentDark,
                ringHighlightColor = materialYou.accentDark,
                ringLabelColor = titleColor,
                ringSuccessColor = PIXEL_SUCCESS_LIGHT,
                ringFailureColor = PIXEL_FAILURE_LIGHT,
            )
        }
    }

    private fun buildSamsungOtpTokens(
        isIsland: Boolean,
        isNight: Boolean,
        accentColor: Int,
    ): OtpOverlaySkinTokens = if (isIsland) {
        OtpOverlaySkinTokens(
            pillSurfaceColor = PITCH_BLACK,
            pillStrokeColor = 0x5C38BDF8,
            pillStrokeWidthDp = 1.25f,
            pillRippleColor = 0x26FFFFFF,
            badgeColor = accentColor,
            badgeGlyphTint = Color.WHITE,
            sourceLabelColor = 0xD9FFFFFF.toInt(),
            otpTextColor = Color.WHITE,
            copyChipColor = Color.TRANSPARENT,
            copyIconTint = blendColor(accentColor, Color.WHITE, 0.55f),
            copiedBadgeColor = SAMSUNG_EMERALD_SUCCESS,
            copiedBadgeGlyphTint = Color.WHITE,
            copiedTextColor = SAMSUNG_SUCCESS_MINT,
        )
    } else if (isNight) {
        val chipInk = blendColor(accentColor, Color.WHITE, 0.58f)
        OtpOverlaySkinTokens(
            pillSurfaceColor = 0xED131B2D.toInt(),
            pillStrokeColor = 0x29FFFFFF,
            pillStrokeWidthDp = 1.0f,
            pillRippleColor = 0x24FFFFFF,
            badgeColor = accentColor,
            badgeGlyphTint = Color.WHITE,
            sourceLabelColor = 0xB8BCC6E3.toInt(),
            otpTextColor = 0xFFE4E9FA.toInt(),
            copyChipColor = withAlpha(accentColor, 41),
            copyIconTint = chipInk,
            copiedBadgeColor = SAMSUNG_EMERALD_SUCCESS,
            copiedBadgeGlyphTint = Color.WHITE,
            copiedTextColor = 0xFFE4E9FA.toInt(),
        )
    } else {
        val chipInk = darkenIfLight(accentColor)
        OtpOverlaySkinTokens(
            pillSurfaceColor = 0xF8F5F7FF.toInt(),
            pillStrokeColor = 0x1A000000,
            pillStrokeWidthDp = 1.0f,
            pillRippleColor = 0x14000000,
            badgeColor = accentColor,
            badgeGlyphTint = Color.WHITE,
            sourceLabelColor = 0xA6434E6B.toInt(),
            otpTextColor = 0xFF141C32.toInt(),
            copyChipColor = withAlpha(accentColor, 41),
            copyIconTint = chipInk,
            copiedBadgeColor = SAMSUNG_EMERALD_SUCCESS,
            copiedBadgeGlyphTint = Color.WHITE,
            copiedTextColor = 0xFF141C32.toInt(),
        )
    }

    private fun buildPixelOtpTokens(
        isIsland: Boolean,
        isNight: Boolean,
        materialYou: SystemMaterialYouColors,
    ): OtpOverlaySkinTokens = if (isIsland) {
        OtpOverlaySkinTokens(
            pillSurfaceColor = PITCH_BLACK,
            pillStrokeColor = PIXEL_ISLAND_HAIRLINE,
            pillStrokeWidthDp = 1.0f,
            pillRippleColor = 0x1FFFFFFF,
            badgeColor = materialYou.accentContainerDark,
            badgeGlyphTint = materialYou.accentOnContainerDark,
            sourceLabelColor = 0xCCFFFFFF.toInt(),
            otpTextColor = Color.WHITE,
            copyChipColor = Color.TRANSPARENT,
            copyIconTint = materialYou.accentLight,
            copiedBadgeColor = PIXEL_SUCCESS_CONTAINER_DARK,
            copiedBadgeGlyphTint = PIXEL_SUCCESS_DARK,
            copiedTextColor = PIXEL_SUCCESS_DARK,
        )
    } else if (isNight) {
        OtpOverlaySkinTokens(
            pillSurfaceColor = withAlpha(materialYou.neutralDark, 0xF2),
            pillStrokeColor = PIXEL_ISLAND_HAIRLINE,
            pillStrokeWidthDp = 1.0f,
            pillRippleColor = 0x1FFFFFFF,
            badgeColor = materialYou.accentContainerDark,
            badgeGlyphTint = materialYou.accentOnContainerDark,
            sourceLabelColor = 0xB8E3E3E3.toInt(),
            otpTextColor = 0xFFF2F4F8.toInt(),
            copyChipColor = withAlpha(materialYou.accentContainerDark, 0xB3),
            copyIconTint = materialYou.accentOnContainerDark,
            copiedBadgeColor = PIXEL_SUCCESS_CONTAINER_DARK,
            copiedBadgeGlyphTint = PIXEL_SUCCESS_DARK,
            copiedTextColor = PIXEL_SUCCESS_DARK,
        )
    } else {
        OtpOverlaySkinTokens(
            pillSurfaceColor = withAlpha(materialYou.neutralLight, 0xFA),
            pillStrokeColor = 0x1A000000,
            pillStrokeWidthDp = 1.0f,
            pillRippleColor = 0x12000000,
            badgeColor = materialYou.accentOnContainerDark,
            badgeGlyphTint = materialYou.accentDark,
            sourceLabelColor = 0xB8444746.toInt(),
            otpTextColor = 0xFF1F1F1F.toInt(),
            copyChipColor = withAlpha(materialYou.accentOnContainerDark, 0xCC),
            copyIconTint = materialYou.accentDark,
            copiedBadgeColor = PIXEL_SUCCESS_CONTAINER_LIGHT,
            copiedBadgeGlyphTint = PIXEL_SUCCESS_LIGHT,
            copiedTextColor = PIXEL_SUCCESS_LIGHT,
        )
    }

    internal fun resolveNightMode(themeMode: ThemeMode, systemNightMode: Boolean): Boolean = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemNightMode
    }

    private fun isNightMode(context: Context): Boolean {
        val systemNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        return resolveNightMode(UserSettings.themeMode(context), systemNight)
    }

    private fun darkenIfLight(color: Int): Int {
        val r = (color ushr 16) and 0xFF
        val g = (color ushr 8) and 0xFF
        val b = color and 0xFF
        val luminance = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
        return if (luminance > 0.52f) blendColor(color, Color.BLACK, 0.35f) else (color or 0xFF000000.toInt())
    }

    private fun blendColor(base: Int, target: Int, ratio: Float): Int {
        val inv = 1f - ratio
        val br = (base ushr 16) and 0xFF
        val bg = (base ushr 8) and 0xFF
        val bb = base and 0xFF
        val tr = (target ushr 16) and 0xFF
        val tg = (target ushr 8) and 0xFF
        val tb = target and 0xFF
        val r = (br * inv + tr * ratio).toInt().coerceIn(0, 255)
        val g = (bg * inv + tg * ratio).toInt().coerceIn(0, 255)
        val b = (bb * inv + tb * ratio).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun withAlpha(argb: Int, alpha: Int): Int =
        (alpha.coerceIn(0, 255) shl 24) or (argb and 0x00FFFFFF)
}
