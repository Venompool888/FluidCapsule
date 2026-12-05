package io.github.venompool888.fluidcapsule.ui

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.view.View
import io.github.venompool888.fluidcapsule.settings.ThemeMode
import io.github.venompool888.fluidcapsule.settings.UserSettings

data class UiPalette(
    val page: Int,
    val surface: Int,
    val surfaceRaised: Int,
    val hero: Int,
    val heroAccent: Int,
    val heroSecondary: Int,
    val primary: Int,
    val accentText: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val textTertiary: Int,
    val border: Int,
    val divider: Int,
    val statusFill: Int,
    val control: Int,
    val accentSoft: Int,
    val quiet: Int,
    val refresh: Int,
    val ripple: Int,
    /** A state that needs attention but recovers by itself, such as reconnecting. */
    val warning: Int,
    /** A failure the user may need to act on. */
    val error: Int,
    val isDark: Boolean,
) {
    companion object {
        fun from(context: Context): UiPalette = if (context.isDarkMode()) dark() else light()

        private fun light() = UiPalette(
            page = Color.rgb(245, 247, 255),
            surface = Color.WHITE,
            surfaceRaised = Color.rgb(237, 241, 255),
            hero = Color.rgb(20, 28, 50),
            heroAccent = Color.rgb(41, 182, 246),
            heroSecondary = Color.rgb(199, 208, 232),
            primary = Color.rgb(50, 83, 255),
            accentText = Color.rgb(0, 20, 83),
            textPrimary = Color.rgb(20, 28, 50),
            textSecondary = Color.rgb(67, 78, 107),
            textTertiary = Color.rgb(111, 122, 153),
            border = Color.rgb(199, 208, 232),
            divider = Color.rgb(220, 227, 245),
            statusFill = Color.rgb(237, 241, 255),
            control = Color.rgb(230, 236, 252),
            accentSoft = Color.rgb(221, 229, 255),
            quiet = Color.rgb(245, 247, 255),
            refresh = Color.rgb(124, 92, 255),
            ripple = Color.argb(48, 50, 83, 255),
            warning = Color.rgb(125, 87, 0),
            error = Color.rgb(186, 26, 26),
            isDark = false,
        )

        private fun dark() = UiPalette(
            page = Color.rgb(10, 15, 26),
            surface = Color.rgb(19, 27, 45),
            surfaceRaised = Color.rgb(24, 34, 56),
            hero = Color.rgb(26, 53, 158),
            heroAccent = Color.rgb(123, 212, 255),
            heroSecondary = Color.rgb(188, 198, 227),
            primary = Color.rgb(147, 174, 255),
            accentText = Color.rgb(147, 174, 255),
            textPrimary = Color.rgb(228, 233, 250),
            textSecondary = Color.rgb(188, 198, 227),
            textTertiary = Color.rgb(136, 148, 180),
            border = Color.rgb(50, 64, 96),
            divider = Color.rgb(41, 54, 84),
            statusFill = Color.rgb(19, 27, 45),
            control = Color.rgb(32, 43, 69),
            accentSoft = Color.rgb(26, 53, 158),
            quiet = Color.rgb(19, 27, 45),
            refresh = Color.rgb(200, 184, 255),
            ripple = Color.argb(64, 147, 174, 255),
            warning = Color.rgb(247, 190, 72),
            error = Color.rgb(255, 180, 171),
            isDark = true,
        )
    }
}

fun Context.isDarkMode(): Boolean =
    resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
        Configuration.UI_MODE_NIGHT_YES

fun Context.withFluidThemeMode(): Context {
    val nightMode = when (UserSettings.themeMode(this)) {
        ThemeMode.DARK -> Configuration.UI_MODE_NIGHT_YES
        ThemeMode.LIGHT -> Configuration.UI_MODE_NIGHT_NO
        ThemeMode.SYSTEM -> return this
    }
    val override = Configuration(resources.configuration).apply {
        uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
    }
    return createConfigurationContext(override)
}

@Suppress("DEPRECATION")
fun Activity.configureFluidSystemBars() {
    val dark = isDarkMode()
    window.statusBarColor = Color.TRANSPARENT
    window.navigationBarColor = Color.TRANSPARENT
    if (Build.VERSION.SDK_INT >= 30) {
        window.setDecorFitsSystemWindows(false)
        window.decorView.windowInsetsController?.apply {
            val lightBars = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            setSystemBarsAppearance(if (dark) 0 else lightBars, lightBars)
        }
    } else {
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                if (dark) 0 else {
                    View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                        View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                }
    }
}
