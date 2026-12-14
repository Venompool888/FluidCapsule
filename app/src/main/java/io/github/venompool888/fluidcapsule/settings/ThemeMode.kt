package io.github.venompool888.fluidcapsule.settings

import androidx.annotation.StringRes
import io.github.venompool888.fluidcapsule.R

enum class ThemeMode(val storageValue: String, @param:StringRes val labelRes: Int) {
    DARK("dark", R.string.theme_mode_dark),
    LIGHT("light", R.string.theme_mode_light),
    SYSTEM("system", R.string.theme_mode_system);

    companion object {
        fun fromStorageValue(value: String?): ThemeMode =
            entries.firstOrNull { it.storageValue == value } ?: SYSTEM
    }
}
