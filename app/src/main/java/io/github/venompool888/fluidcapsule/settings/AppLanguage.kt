package io.github.venompool888.fluidcapsule.settings

import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList
import io.github.venompool888.fluidcapsule.publisher.NotificationFactory
import java.util.Locale
import kotlin.math.abs

enum class AppLanguage(val languageTag: String?) {
    SYSTEM(null),
    ENGLISH("en"),
    CHINESE("zh"),
    RUSSIAN("ru"),
    ;

    companion object {
        fun fromLanguageTag(tag: String?): AppLanguage {
            val normalized = tag?.trim()?.lowercase(Locale.ROOT).orEmpty()
            return when {
                normalized.isEmpty() -> SYSTEM
                normalized == "zh" || normalized.startsWith("zh-") -> CHINESE
                normalized == "ru" || normalized.startsWith("ru-") -> RUSSIAN
                else -> ENGLISH
            }
        }

        fun current(context: Context): AppLanguage {
            val localeManager = context.getSystemService(LocaleManager::class.java)
            val locales = localeManager?.applicationLocales
            if (locales == null || locales.isEmpty) return SYSTEM
            return fromLanguageTag(locales[0]?.toLanguageTag())
        }

        fun apply(context: Context, language: AppLanguage) {
            val localeManager = context.getSystemService(LocaleManager::class.java) ?: return
            val targetLocales = if (language.languageTag == null) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(language.languageTag)
            }
            if (localeManager.applicationLocales != targetLocales) {
                localeManager.applicationLocales = targetLocales
            }
            NotificationFactory.ensureChannels(context)
        }
    }
}

internal enum class AppLocaleBucket {
    EN,
    ZH,
    RU,
}

internal fun Locale.appLocaleBucket(): AppLocaleBucket = when (language.lowercase(Locale.ROOT)) {
    "zh" -> AppLocaleBucket.ZH
    "ru" -> AppLocaleBucket.RU
    else -> AppLocaleBucket.EN
}

internal fun Context.activeLocale(): Locale =
    resources.configuration.locales.takeIf { !it.isEmpty }?.get(0) ?: Locale.getDefault()

/** Returns 0 = one, 1 = few, 2 = many for Russian plural agreement. */
internal fun russianPluralForm(n: Long): Int {
    val absN = abs(n)
    val mod100 = absN % 100L
    val mod10 = absN % 10L
    return when {
        mod100 in 11L..19L -> 2
        mod10 == 1L -> 0
        mod10 in 2L..4L -> 1
        else -> 2
    }
}

internal fun pickRussianPlural(n: Long, one: String, few: String, many: String): String =
    when (russianPluralForm(n)) {
        0 -> one
        1 -> few
        else -> many
    }
