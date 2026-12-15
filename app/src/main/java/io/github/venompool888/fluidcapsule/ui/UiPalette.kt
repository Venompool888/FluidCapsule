package io.github.venompool888.fluidcapsule.ui

import android.content.Context
import android.content.res.Configuration
import io.github.venompool888.fluidcapsule.settings.ThemeMode
import io.github.venompool888.fluidcapsule.settings.UserSettings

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
