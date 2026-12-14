package io.github.venompool888.fluidcapsule.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class HistoryRetentionPolicyTest {
    private val utc = ZoneId.of("UTC")

    @Test
    fun legacyDaysMigrateWithoutOldThirtyDayClamp() {
        assertEquals(
            HistoryRetentionPolicy(45, HistoryRetentionUnit.DAYS),
            HistoryRetentionPolicy.fromStored(7, null, legacyDays = 45),
        )
    }

    @Test
    fun monthRetentionUsesCalendarMonths() {
        val now = Instant.parse("2026-03-31T12:00:00Z").toEpochMilli()
        val cutoff = HistoryRetentionPolicy(1, HistoryRetentionUnit.MONTHS)
            .cutoffMillis(now, utc)

        assertEquals(Instant.parse("2026-02-28T12:00:00Z").toEpochMilli(), cutoff)
    }

    @Test
    fun yearRetentionHandlesLeapDay() {
        val now = Instant.parse("2028-02-29T12:00:00Z").toEpochMilli()
        val cutoff = HistoryRetentionPolicy(1, HistoryRetentionUnit.YEARS)
            .cutoffMillis(now, utc)

        assertEquals(Instant.parse("2027-02-28T12:00:00Z").toEpochMilli(), cutoff)
    }

    @Test
    fun foreverRetentionHasNoCutoff() {
        assertNull(HistoryRetentionPolicy(0, HistoryRetentionUnit.FOREVER).cutoffMillis())
    }

    @Test
    fun invalidStoredValuesAreNormalized() {
        assertEquals(
            HistoryRetentionPolicy(999, HistoryRetentionUnit.YEARS),
            HistoryRetentionPolicy.fromStored(5_000, "years"),
        )
        assertEquals(
            HistoryRetentionPolicy(0, HistoryRetentionUnit.FOREVER),
            HistoryRetentionPolicy.fromStored(12, "forever"),
        )
    }

    @Test
    fun localizedAndBilingualLabelsMatchEnZhRu() {
        val days7 = HistoryRetentionPolicy(7, HistoryRetentionUnit.DAYS)
        val day1 = HistoryRetentionPolicy(1, HistoryRetentionUnit.DAYS)
        val days2 = HistoryRetentionPolicy(2, HistoryRetentionUnit.DAYS)
        val months3 = HistoryRetentionPolicy(3, HistoryRetentionUnit.MONTHS)
        val years5 = HistoryRetentionPolicy(5, HistoryRetentionUnit.YEARS)
        val forever = HistoryRetentionPolicy(0, HistoryRetentionUnit.FOREVER)

        assertEquals("1 day", day1.localizedLabel(Locale.ENGLISH))
        assertEquals("7 days", days7.localizedLabel(Locale.ENGLISH))
        assertEquals("Forever", forever.localizedLabel(Locale.ENGLISH))

        assertEquals("7 天", days7.localizedLabel(Locale.SIMPLIFIED_CHINESE))
        assertEquals("3 个月", months3.localizedLabel(Locale.SIMPLIFIED_CHINESE))
        assertEquals("永久保存", forever.localizedLabel(Locale.SIMPLIFIED_CHINESE))

        val ru = Locale.forLanguageTag("ru")
        assertEquals("1 день", day1.localizedLabel(ru))
        assertEquals("2 дня", days2.localizedLabel(ru))
        assertEquals("7 дней", days7.localizedLabel(ru))
        assertEquals("3 месяца", months3.localizedLabel(ru))
        assertEquals("5 лет", years5.localizedLabel(ru))
        assertEquals("Бессрочно", forever.localizedLabel(ru))

        assertEquals("7 天 / 7 days", days7.bilingualLabel())
        assertEquals("永久保存 / Forever", forever.bilingualLabel())
    }
}
