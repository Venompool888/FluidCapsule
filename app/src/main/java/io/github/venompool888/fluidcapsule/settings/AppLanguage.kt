package io.github.venompool888.fluidcapsule.settings

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Handler
import android.os.LocaleList
import android.os.Looper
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
            val appContext = context.applicationContext ?: context
            // Refresh channels immediately with an explicitly localized configuration context,
            // and again on the next main-looper turn after LocaleManager's async update settles.
            NotificationFactory.ensureChannels(createLocalizedContext(appContext, language))
            Handler(Looper.getMainLooper()).post {
                NotificationFactory.ensureChannels(createLocalizedContext(appContext, language))
            }
        }

        internal fun resolveChannelLocaleTag(
            language: AppLanguage,
            systemLocaleTag: String?,
        ): String? = language.languageTag ?: systemLocaleTag?.trim()?.takeIf { it.isNotEmpty() }

        private fun createLocalizedContext(context: Context, language: AppLanguage): Context {
            val systemLocales = Resources.getSystem().configuration.locales
            val targetLocales = when {
                language.languageTag != null -> LocaleList.forLanguageTags(language.languageTag)
                !systemLocales.isEmpty -> systemLocales
                else -> LocaleList(Locale.getDefault())
            }
            val overrideConfig = Configuration(context.resources.configuration).apply {
                setLocales(targetLocales)
            }
            return context.createConfigurationContext(overrideConfig)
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
