package io.github.venompool888.fluidcapsule.settings

import androidx.compose.runtime.Immutable
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

enum class HistoryRetentionUnit(
    val storageValue: String,
) {
    DAYS("days"),
    MONTHS("months"),
    YEARS("years"),
    FOREVER("forever"),
    ;

    companion object {
        fun fromStorageValue(value: String?): HistoryRetentionUnit? =
            entries.firstOrNull { it.storageValue == value?.trim()?.lowercase() }
    }
}

@Immutable
data class HistoryRetentionPolicy(
    val value: Int,
    val unit: HistoryRetentionUnit,
) {
    init {
        if (unit == HistoryRetentionUnit.FOREVER) {
            require(value == 0) { "Forever retention must use value 0" }
        } else {
            require(value in MIN_VALUE..MAX_VALUE) { "Retention value must be 1..999" }
        }
    }

    fun cutoffMillis(
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        if (unit == HistoryRetentionUnit.FOREVER) return null
        val now = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val cutoff = when (unit) {
            HistoryRetentionUnit.DAYS -> now.minusDays(value.toLong())
            HistoryRetentionUnit.MONTHS -> now.minusMonths(value.toLong())
            HistoryRetentionUnit.YEARS -> now.minusYears(value.toLong())
            HistoryRetentionUnit.FOREVER -> return null
        }
        return cutoff.toInstant().toEpochMilli()
    }

    fun bilingualLabel(): String = when (unit) {
        HistoryRetentionUnit.DAYS -> "$value 天 / $value days"
        HistoryRetentionUnit.MONTHS -> "$value 个月 / $value months"
        HistoryRetentionUnit.YEARS -> "$value 年 / $value years"
        HistoryRetentionUnit.FOREVER -> "永久保存 / Forever"
    }

    fun localizedLabel(locale: Locale = Locale.ENGLISH): String = when (locale.appLocaleBucket()) {
        AppLocaleBucket.ZH -> when (unit) {
            HistoryRetentionUnit.DAYS -> "$value 天"
            HistoryRetentionUnit.MONTHS -> "$value 个月"
            HistoryRetentionUnit.YEARS -> "$value 年"
            HistoryRetentionUnit.FOREVER -> "永久保存"
        }
        AppLocaleBucket.RU -> when (unit) {
            HistoryRetentionUnit.DAYS -> "$value ${pickRussianPlural(value.toLong(), "день", "дня", "дней")}"
            HistoryRetentionUnit.MONTHS -> "$value ${pickRussianPlural(value.toLong(), "месяц", "месяца", "месяцев")}"
            HistoryRetentionUnit.YEARS -> "$value ${pickRussianPlural(value.toLong(), "год", "года", "лет")}"
            HistoryRetentionUnit.FOREVER -> "Бессрочно"
        }
        AppLocaleBucket.EN -> when (unit) {
            HistoryRetentionUnit.DAYS -> if (value == 1) "1 day" else "$value days"
            HistoryRetentionUnit.MONTHS -> if (value == 1) "1 month" else "$value months"
            HistoryRetentionUnit.YEARS -> if (value == 1) "1 year" else "$value years"
            HistoryRetentionUnit.FOREVER -> "Forever"
        }
    }

    companion object {
        const val MIN_VALUE = 1
        const val MAX_VALUE = 999
        val DEFAULT = HistoryRetentionPolicy(7, HistoryRetentionUnit.DAYS)

        fun fromStored(
            value: Int,
            unitValue: String?,
            legacyDays: Int = DEFAULT.value,
        ): HistoryRetentionPolicy {
            val unit = HistoryRetentionUnit.fromStorageValue(unitValue)
                ?: return HistoryRetentionPolicy(
                    legacyDays.coerceIn(MIN_VALUE, MAX_VALUE),
                    HistoryRetentionUnit.DAYS,
                )
            return if (unit == HistoryRetentionUnit.FOREVER) {
                HistoryRetentionPolicy(0, unit)
            } else {
                HistoryRetentionPolicy(value.coerceIn(MIN_VALUE, MAX_VALUE), unit)
            }
        }
    }
}
