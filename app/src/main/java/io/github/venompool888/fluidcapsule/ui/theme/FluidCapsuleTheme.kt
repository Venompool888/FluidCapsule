package io.github.venompool888.fluidcapsule.ui.theme

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.venompool888.fluidcapsule.settings.ThemeMode
import io.github.venompool888.fluidcapsule.settings.UserSettings
import io.github.venompool888.fluidcapsule.ui.motion.LocalReducedMotion
import io.github.venompool888.fluidcapsule.ui.motion.rememberObservedReducedMotion

@Immutable
data class FluidSemanticColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
)

private val LightFluidSemanticColors = FluidSemanticColors(
    success = Color(0xFF0F7E6A),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFD9F7F1),
    onSuccessContainer = Color(0xFF074F42),
    warning = Color(0xFF7D5700),
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFFFDEA6),
    onWarningContainer = Color(0xFF271900),
)

private val DarkFluidSemanticColors = FluidSemanticColors(
    success = Color(0xFF2AD4B8),
    onSuccess = Color(0xFF061B17),
    successContainer = Color(0xFF113933),
    onSuccessContainer = Color(0xFF72EED8),
    warning = Color(0xFFF7BE48),
    onWarning = Color(0xFF090F0F),
    warningContainer = Color(0xFF5F4100),
    onWarningContainer = Color(0xFFFFDEA6),
)

object FluidBrandPalette {
    val Indigo = Color(0xFF3253FF)
    val Sky = Color(0xFF29B6F6)
    val Violet = Color(0xFF7C5CFF)
    val Mint = Color(0xFF2AD4B8)
    val TileBackground = Color(0xFFEAEFFA)
}

val LocalFluidSemanticColors = staticCompositionLocalOf { LightFluidSemanticColors }

object FluidTheme {
    val semanticColors: FluidSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalFluidSemanticColors.current
}

val BrandTealLightColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF3253FF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDDE5FF),
    onPrimaryContainer = Color(0xFF001453),
    secondary = Color(0xFF006782),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFC9ECFF),
    onSecondaryContainer = Color(0xFF001F29),
    tertiary = Color(0xFF6B4EFF),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFEAE3FF),
    onTertiaryContainer = Color(0xFF1F0060),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF5F7FF),
    onBackground = Color(0xFF141C32),
    surface = Color(0xFFF5F7FF),
    onSurface = Color(0xFF141C32),
    surfaceVariant = Color(0xFFDCE3F5),
    onSurfaceVariant = Color(0xFF434E6B),
    outline = Color(0xFF6F7A99),
    outlineVariant = Color(0xFFC7D0E8),
    inverseSurface = Color(0xFF283044),
    inverseOnSurface = Color(0xFFEDF1FF),
    inversePrimary = Color(0xFF93AEFF),
    surfaceDim = Color(0xFFD3DCF0),
    surfaceBright = Color(0xFFF5F7FF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEDF1FF),
    surfaceContainer = Color(0xFFE6ECFC),
    surfaceContainerHigh = Color(0xFFDFE6F8),
    surfaceContainerHighest = Color(0xFFD7E0F5),
)

val BrandTealDarkColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF93AEFF),
    onPrimary = Color(0xFF001D6F),
    primaryContainer = Color(0xFF1A359E),
    onPrimaryContainer = Color(0xFFDDE5FF),
    secondary = Color(0xFF7BD4FF),
    onSecondary = Color(0xFF003545),
    secondaryContainer = Color(0xFF004D62),
    onSecondaryContainer = Color(0xFFC9ECFF),
    tertiary = Color(0xFFC8B8FF),
    onTertiary = Color(0xFF2B1080),
    tertiaryContainer = Color(0xFF4327B8),
    onTertiaryContainer = Color(0xFFEAE3FF),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0A0F1A),
    onBackground = Color(0xFFE4E9FA),
    surface = Color(0xFF0A0F1A),
    onSurface = Color(0xFFE4E9FA),
    surfaceVariant = Color(0xFF324060),
    onSurfaceVariant = Color(0xFFBCC6E3),
    outline = Color(0xFF8894B4),
    outlineVariant = Color(0xFF324060),
    inverseSurface = Color(0xFFE4E9FA),
    inverseOnSurface = Color(0xFF283044),
    inversePrimary = Color(0xFF3253FF),
    surfaceDim = Color(0xFF0A0F1A),
    surfaceBright = Color(0xFF2D3852),
    surfaceContainerLowest = Color(0xFF060A12),
    surfaceContainerLow = Color(0xFF131B2D),
    surfaceContainer = Color(0xFF182238),
    surfaceContainerHigh = Color(0xFF202B45),
    surfaceContainerHighest = Color(0xFF293654),
)

private val FluidShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val FluidTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 24.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
    ),
)

fun isDarkThemeForContext(
    context: Context,
    themeMode: ThemeMode = UserSettings.themeMode(context),
): Boolean = when (themeMode) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM -> {
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
    }
}

@Composable
fun resolveDarkTheme(themeMode: ThemeMode): Boolean = when (themeMode) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

fun configureEdgeToEdgeForTheme(activity: ComponentActivity, isDark: Boolean) {
    val barStyle = if (isDark) {
        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
    } else {
        SystemBarStyle.light(
            android.graphics.Color.TRANSPARENT,
            android.graphics.Color.TRANSPARENT,
        )
    }
    activity.enableEdgeToEdge(
        statusBarStyle = barStyle,
        navigationBarStyle = barStyle,
    )
}

@Composable
fun FluidCapsuleTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val isDark = resolveDarkTheme(themeMode)
    val context = LocalContext.current
    val view = LocalView.current
    if (!view.isInEditMode) {
        val activity = context as? ComponentActivity
        if (activity != null) {
            DisposableEffect(activity, isDark) {
                configureEdgeToEdgeForTheme(activity, isDark)
                onDispose {}
            }
        }
    }
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        isDark -> BrandTealDarkColorScheme
        else -> BrandTealLightColorScheme
    }
    val semanticColors = if (isDark) DarkFluidSemanticColors else LightFluidSemanticColors
    val reducedMotion = if (view.isInEditMode) false else rememberObservedReducedMotion()

    CompositionLocalProvider(
        LocalFluidSemanticColors provides semanticColors,
        LocalReducedMotion provides reducedMotion,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FluidTypography,
            shapes = FluidShapes,
            content = content,
        )
    }
}
