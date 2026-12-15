package io.github.venompool888.fluidcapsule.ui.components

import io.github.venompool888.fluidcapsule.settings.AppRule
import io.github.venompool888.fluidcapsule.ui.state.DeviceOemHint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class M3ComponentsHelpersTest {
    @Test
    fun relativeTimeHandlesEmptyFutureSecondsMinutesHoursDaysAndDates() {
        val now = 1_780_000_000_000L
        assertEquals("No records", RelativeTimeFormatter.format(0L, now))
        assertEquals("Unrecorded", RelativeTimeFormatter.format(-5L, now, emptyLabel = "Unrecorded"))
        assertEquals("Just now", RelativeTimeFormatter.format(now + 5_000L, now))
        assertEquals("Just now", RelativeTimeFormatter.format(now - 59_999L, now))
        assertEquals("1m ago", RelativeTimeFormatter.format(now - 60_000L, now))
        assertEquals("59m ago", RelativeTimeFormatter.format(now - 59 * 60_000L, now))
        assertEquals("1h ago", RelativeTimeFormatter.format(now - 60 * 60_000L, now))
        assertEquals("23h ago", RelativeTimeFormatter.format(now - 23 * 60 * 60_000L, now))
        assertEquals("1d ago", RelativeTimeFormatter.format(now - 24 * 60 * 60_000L, now))
        assertEquals("6d ago", RelativeTimeFormatter.format(now - 6 * 24 * 60 * 60_000L, now))

        val sevenDaysAgo = now - 7 * 24 * 60 * 60_000L
        val expected = SimpleDateFormat("MMM d, HH:mm", Locale.ENGLISH).format(Date(sevenDaysAgo))
        assertEquals(expected, RelativeTimeFormatter.format(sevenDaysAgo, now))

        val zh = Locale.SIMPLIFIED_CHINESE
        assertEquals("尚无记录", RelativeTimeFormatter.format(0L, now, locale = zh))
        assertEquals("1 分钟前", RelativeTimeFormatter.format(now - 60_000L, now, locale = zh))

        val ru = Locale.forLanguageTag("ru")
        assertEquals("Нет данных", RelativeTimeFormatter.format(0L, now, locale = ru))
        assertEquals("Только что", RelativeTimeFormatter.format(now - 1_000L, now, locale = ru))
        assertEquals("1 минуту назад", RelativeTimeFormatter.format(now - 60_000L, now, locale = ru))
        assertEquals("2 минуты назад", RelativeTimeFormatter.format(now - 2 * 60_000L, now, locale = ru))
        assertEquals("5 минут назад", RelativeTimeFormatter.format(now - 5 * 60_000L, now, locale = ru))
        assertEquals("1 час назад", RelativeTimeFormatter.format(now - 60 * 60_000L, now, locale = ru))
        assertEquals("2 дня назад", RelativeTimeFormatter.format(now - 2 * 24 * 60 * 60_000L, now, locale = ru))
    }

    @Test
    fun summarizeRuleChipsReflectsDefaultAndCustomFields() {
        val defaultChips = summarizeRuleChips(AppRule(), otpOnly = false)
        assertEquals(
            listOf(
                RuleChipSpec("Follow global", highlighted = false, warning = false),
                RuleChipSpec("Normal priority", highlighted = false, warning = false),
            ),
            defaultChips,
        )

        val customRule = AppRule(
            ttlMinutes = 10,
            priority = 1,
            contentMode = AppRule.CONTENT_HIDE,
            maxBodyChars = 120,
            includeKeywords = "验证码, 登录",
            excludeKeywords = "广告",
            recordHistory = false,
        )
        val customChips = summarizeRuleChips(customRule, otpOnly = true)
        assertEquals(
            listOf(
                RuleChipSpec("10 min capsule", highlighted = true),
                RuleChipSpec("High priority", highlighted = true),
                RuleChipSpec("OTP only", highlighted = true),
                RuleChipSpec("Always hide", highlighted = true),
                RuleChipSpec("Max 120 chars", highlighted = true),
                RuleChipSpec("Keywords +2/-1", highlighted = true),
                RuleChipSpec("No history", highlighted = false, warning = true),
            ),
            customChips,
        )

        val ruChips = summarizeRuleChips(customRule, otpOnly = true, locale = Locale.forLanguageTag("ru"))
        assertTrue(ruChips.any { it.label == "Капсула 10 мин" && it.highlighted })
        assertTrue(ruChips.any { it.label == "Высокий приоритет" && it.highlighted })
        assertTrue(ruChips.any { it.label == "Без истории" && it.warning })
    }

    @Test
    fun summarizeRuleChipsDistinguishesIncludeOnlyAndExcludeOnlyKeywords() {
        val includeOnly = summarizeRuleChips(
            AppRule(priority = -1, contentMode = AppRule.CONTENT_SHOW, includeKeywords = "登录"),
            otpOnly = false,
        )
        assertTrue(includeOnly.any { it.label == "Low priority" && it.highlighted })
        assertTrue(includeOnly.any { it.label == "Always show" && it.highlighted })
        assertTrue(includeOnly.any { it.label == "Include 1" && it.highlighted })
        assertFalse(includeOnly.any { it.warning })

        val excludeOnly = summarizeRuleChips(
            AppRule(excludeKeywords = "广告, 营销"),
            otpOnly = false,
        )
        assertTrue(excludeOnly.any { it.label == "Exclude 2" && it.highlighted })
    }

    @Test
    fun summarizeRuleInlineFormatsDefaultAndCustomizedCombinations() {
        assertEquals("Default rules · Tap to tune", summarizeRuleInline(AppRule(), otpOnly = false))
        assertEquals("默认规则 · 点击配置", summarizeRuleInline(AppRule(), otpOnly = false, locale = Locale.SIMPLIFIED_CHINESE))
        assertEquals("По умолчанию · Настроить", summarizeRuleInline(AppRule(), otpOnly = false, locale = Locale.forLanguageTag("ru")))

        assertEquals(
            "OTP only · 10 min · High priority · Always hide · Max 120 · +2/-1 words · No history",
            summarizeRuleInline(
                AppRule(
                    ttlMinutes = 10,
                    priority = 1,
                    contentMode = AppRule.CONTENT_HIDE,
                    maxBodyChars = 120,
                    includeKeywords = "验证码, 登录",
                    excludeKeywords = "广告",
                    recordHistory = false,
                ),
                otpOnly = true,
            ),
        )

        assertEquals(
            "Low priority · Always show · +1 words",
            summarizeRuleInline(
                AppRule(priority = -1, contentMode = AppRule.CONTENT_SHOW, includeKeywords = "登录"),
                otpOnly = false,
            ),
        )
        assertEquals(
            "-2 words",
            summarizeRuleInline(
                AppRule(excludeKeywords = "广告, 营销"),
                otpOnly = false,
            ),
        )
    }

    @Test
    fun resolveAppIconBitmapDimensionsHandlesSquareNonSquareAndClamping() {
        assertEquals(160 to 160, resolveAppIconBitmapDimensions(0, 0))
        assertEquals(160 to 160, resolveAppIconBitmapDimensions(-1, 96))
        assertEquals(160 to 160, resolveAppIconBitmapDimensions(432, 432))
        assertEquals(160 to 80, resolveAppIconBitmapDimensions(320, 160))
        assertEquals(80 to 160, resolveAppIconBitmapDimensions(120, 240))
        assertEquals(64 to 64, resolveAppIconBitmapDimensions(128, 128, targetSizePx = 32))
        assertEquals(256 to 256, resolveAppIconBitmapDimensions(128, 128, targetSizePx = 512))
    }

    @Test
    fun splitFormattedAroundNumberSplitsEnglishChineseAndRussianPlurals() {
        assertEquals("" to " permissions pending", splitFormattedAroundNumber("3 permissions pending", 3L))
        assertEquals("尚有 " to " 项权限待授权", splitFormattedAroundNumber("尚有 3 项权限待授权", 3L))
        assertEquals("Ожидает прав: " to "", splitFormattedAroundNumber("Ожидает прав: 3", 3L))
        assertEquals("● Запись · " to " записей", splitFormattedAroundNumber("● Запись · 25 записей", 25L))
        assertEquals("" to "No number here", splitFormattedAroundNumber("No number here", 5L))
    }

    @Test
    fun splitFormattedAroundNumberHandlesNonLatinNumeralsAndRepeatedValues() {
        // Arabic-Indic digits
        assertEquals("" to " أذونات معلقة", splitFormattedAroundNumber("٣ أذونات معلقة", 3L))
        assertEquals("متبقي " to " رسالة", splitFormattedAroundNumber("متبقي ٢٥ رسالة", 25L))
        // Persian / Extended Arabic-Indic digits
        assertEquals("" to " دقیقه", splitFormattedAroundNumber("۳ دقیقه", 3L))
        // Devanagari digits
        assertEquals("" to " अनुमतियाँ", splitFormattedAroundNumber("३ अनुमतियाँ", 3L))
        // Unicode minus sign
        assertEquals("" to " min", splitFormattedAroundNumber("\u22125 min", -5L))
        // Repeated number picks trailing token
        assertEquals("25 of " to " items", splitFormattedAroundNumber("25 of 25 items", 25L))
    }

    @Test
    fun appIconCacheNegativeCachesMissingPackagesAndClampsSizeKeys() {
        AppIconCache.clearForTest()
        try {
            assertNull(AppIconCache.getEntry("com.uninstalled.pkg", 120))
            AppIconCache.putMissing("com.uninstalled.pkg", 120)
            assertEquals(AppIconCacheEntry.Missing, AppIconCache.getEntry("com.uninstalled.pkg", 120))
            assertNull(AppIconCache.get("com.uninstalled.pkg", 120))
            // Different target sizes use distinct cache keys while clamping out-of-range sizes
            assertEquals("com.example.app@64", AppIconCache.key("com.example.app", 32))
            assertEquals("com.example.app@256", AppIconCache.key("com.example.app", 512))
            assertNull(AppIconCache.getEntry("com.uninstalled.pkg", 200))
            // LRU eviction keeps cache bounded and retains recently accessed entries
            for (i in 1..130) {
                AppIconCache.putMissing("com.evict.pkg$i", 120)
                if (i == 60) {
                    // Touch pkg1 so it stays ahead of pkg2 in LRU order
                    assertEquals(AppIconCacheEntry.Missing, AppIconCache.getEntry("com.evict.pkg1", 120))
                }
            }
            assertEquals(AppIconCacheEntry.Missing, AppIconCache.getEntry("com.evict.pkg1", 120))
            assertNull(AppIconCache.getEntry("com.evict.pkg2", 120))
        } finally {
            AppIconCache.clearForTest()
        }
    }

    @Test
    fun oemHintStringResourcesAreDistinctPerVendor() {
        val resources = DeviceOemHint.entries.map(::oemHintStringRes).toSet()
        assertEquals(DeviceOemHint.entries.size, resources.size)
    }
}
