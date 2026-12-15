package io.github.venompool888.fluidcapsule.settings

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class AppLanguageTest {
    @Test
    fun fromLanguageTagMapsSystemEnglishChineseAndRussian() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromLanguageTag(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromLanguageTag(""))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromLanguageTag("   "))

        assertEquals(AppLanguage.CHINESE, AppLanguage.fromLanguageTag("zh"))
        assertEquals(AppLanguage.CHINESE, AppLanguage.fromLanguageTag("zh-CN"))
        assertEquals(AppLanguage.CHINESE, AppLanguage.fromLanguageTag("zh-Hans-CN"))

        assertEquals(AppLanguage.RUSSIAN, AppLanguage.fromLanguageTag("ru"))
        assertEquals(AppLanguage.RUSSIAN, AppLanguage.fromLanguageTag("ru-RU"))

        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromLanguageTag("en"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromLanguageTag("en-AU"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromLanguageTag("fr-FR"))
    }

    @Test
    fun appLocaleBucketMapsAllSupportedAndFallbackLocales() {
        assertEquals(AppLocaleBucket.EN, Locale.ENGLISH.appLocaleBucket())
        assertEquals(AppLocaleBucket.EN, Locale.forLanguageTag("en-AU").appLocaleBucket())
        assertEquals(AppLocaleBucket.ZH, Locale.SIMPLIFIED_CHINESE.appLocaleBucket())
        assertEquals(AppLocaleBucket.ZH, Locale.TRADITIONAL_CHINESE.appLocaleBucket())
        assertEquals(AppLocaleBucket.RU, Locale.forLanguageTag("ru").appLocaleBucket())
        assertEquals(AppLocaleBucket.RU, Locale.forLanguageTag("ru-RU").appLocaleBucket())
        assertEquals(AppLocaleBucket.EN, Locale.GERMAN.appLocaleBucket())
    }

    @Test
    fun russianPluralFormFollowsSlavicRules() {
        // 0 = one, 1 = few, 2 = many
        listOf(1L, 21L, 31L, 101L).forEach { n ->
            assertEquals("n=$n", 0, russianPluralForm(n))
        }
        listOf(2L, 3L, 4L, 22L, 23L, 24L, 102L).forEach { n ->
            assertEquals("n=$n", 1, russianPluralForm(n))
        }
        listOf(0L, 5L, 10L, 11L, 12L, 14L, 19L, 20L, 25L, 111L, 114L).forEach { n ->
            assertEquals("n=$n", 2, russianPluralForm(n))
        }

        assertEquals("день", pickRussianPlural(1L, "день", "дня", "дней"))
        assertEquals("дня", pickRussianPlural(24L, "день", "дня", "дней"))
        assertEquals("дней", pickRussianPlural(14L, "день", "дня", "дней"))
    }

    @Test
    fun resolveChannelLocaleTagPrefersExplicitOverrideAndFallsBackToSystem() {
        assertEquals("zh", AppLanguage.resolveChannelLocaleTag(AppLanguage.CHINESE, "en-US"))
        assertEquals("ru", AppLanguage.resolveChannelLocaleTag(AppLanguage.RUSSIAN, "zh-CN"))
        assertEquals("en", AppLanguage.resolveChannelLocaleTag(AppLanguage.ENGLISH, "ru-RU"))
        assertEquals("zh-CN", AppLanguage.resolveChannelLocaleTag(AppLanguage.SYSTEM, " zh-CN "))
        assertEquals(null, AppLanguage.resolveChannelLocaleTag(AppLanguage.SYSTEM, "   "))
    }
}
