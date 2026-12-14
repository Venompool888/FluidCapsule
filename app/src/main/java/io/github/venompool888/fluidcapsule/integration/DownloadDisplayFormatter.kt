package io.github.venompool888.fluidcapsule.integration

import io.github.venompool888.fluidcapsule.core.CapsuleDownloadProgress
import io.github.venompool888.fluidcapsule.core.DownloadStatus
import io.github.venompool888.fluidcapsule.settings.AppLocaleBucket
import io.github.venompool888.fluidcapsule.settings.DownloadRingMode
import io.github.venompool888.fluidcapsule.settings.appLocaleBucket
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object DownloadDisplayFormatter {
    fun formatEtaCompact(
        etaSeconds: Long?,
        status: DownloadStatus,
        indeterminate: Boolean,
        locale: Locale = Locale.ENGLISH,
    ): String {
        val bucket = locale.appLocaleBucket()
        return when (status) {
            DownloadStatus.COMPLETED -> when (bucket) {
                AppLocaleBucket.ZH -> "已完成"
                AppLocaleBucket.RU -> "Готово"
                AppLocaleBucket.EN -> "Done"
            }
            DownloadStatus.FAILED -> when (bucket) {
                AppLocaleBucket.ZH -> "已失败"
                AppLocaleBucket.RU -> "Ошибка"
                AppLocaleBucket.EN -> "Failed"
            }
            DownloadStatus.ACTIVE -> when {
                etaSeconds == null -> if (indeterminate) {
                    when (bucket) {
                        AppLocaleBucket.ZH -> "下载中"
                        AppLocaleBucket.RU -> "Загрузка"
                        AppLocaleBucket.EN -> "Downloading"
                    }
                } else {
                    when (bucket) {
                        AppLocaleBucket.ZH -> "计算中"
                        AppLocaleBucket.RU -> "Расчёт"
                        AppLocaleBucket.EN -> "Calculating"
                    }
                }
                etaSeconds <= 0L -> when (bucket) {
                    AppLocaleBucket.ZH -> "即将完成"
                    AppLocaleBucket.RU -> "Почти готово"
                    AppLocaleBucket.EN -> "Almost done"
                }
                etaSeconds < 60L -> when (bucket) {
                    AppLocaleBucket.ZH -> "剩 ${etaSeconds}秒"
                    AppLocaleBucket.RU -> "Ост. ${etaSeconds} с"
                    AppLocaleBucket.EN -> "${etaSeconds}s left"
                }
                etaSeconds < 600L -> {
                    val mins = etaSeconds / 60L
                    val secs = etaSeconds % 60L
                    when (bucket) {
                        AppLocaleBucket.ZH -> if (secs > 0L) "剩 ${mins}分${secs}秒" else "剩 ${mins}分钟"
                        AppLocaleBucket.RU -> if (secs > 0L) "Ост. ${mins} м ${secs} с" else "Ост. ${mins} мин"
                        AppLocaleBucket.EN -> if (secs > 0L) "${mins}m ${secs}s left" else "${mins}m left"
                    }
                }
                etaSeconds < 3600L -> {
                    val mins = etaSeconds / 60L
                    when (bucket) {
                        AppLocaleBucket.ZH -> "剩 ${mins}分钟"
                        AppLocaleBucket.RU -> "Ост. ${mins} мин"
                        AppLocaleBucket.EN -> "${mins}m left"
                    }
                }
                else -> {
                    val hours = etaSeconds / 3600L
                    val mins = (etaSeconds % 3600L) / 60L
                    when (bucket) {
                        AppLocaleBucket.ZH -> if (mins > 0L) "剩 ${hours}时${mins}分" else "剩 ${hours}小时"
                        AppLocaleBucket.RU -> if (mins > 0L) "Ост. ${hours} ч ${mins} м" else "Ост. ${hours} ч"
                        AppLocaleBucket.EN -> if (mins > 0L) "${hours}h ${mins}m left" else "${hours}h left"
                    }
                }
            }
        }
    }

    fun formatRingCenter(
        progress: CapsuleDownloadProgress,
        mode: DownloadRingMode,
    ): String {
        when (progress.status) {
            DownloadStatus.COMPLETED -> return "✓"
            DownloadStatus.FAILED -> return "!"
            DownloadStatus.ACTIVE -> Unit
        }
        if (mode == DownloadRingMode.SIZE) {
            val bytesToShow = progress.downloadedBytes ?: run {
                val total = progress.totalBytes
                val fraction = progress.fraction
                if (total != null && total > 0L && fraction != null) {
                    (total.toDouble() * fraction.toDouble()).roundToLong()
                } else {
                    null
                }
            }
            if (bytesToShow != null && bytesToShow >= 0L) {
                return formatCompactBytes(bytesToShow)
            }
        }
        val pct = progress.percent ?: progress.fraction?.let { (it * 100f).roundToInt().coerceIn(0, 100) }
        return if (pct != null) "$pct%" else "…"
    }

    fun formatCompactBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1_000L -> "${safe}B"
            safe < 1_000_000L -> "${(safe / 1_000.0).roundToInt().coerceAtLeast(1)}K"
            safe < 1_000_000_000L -> {
                val mb = safe / 1_000_000.0
                if (mb < 10.0) "${formatOneDecimalTrim(mb)}M" else "${mb.roundToInt()}M"
            }
            else -> {
                val gb = safe / 1_000_000_000.0
                if (gb < 10.0) "${formatOneDecimalTrim(gb)}G" else "${gb.roundToInt()}G"
            }
        }
    }

    fun formatReadableBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1_000L -> "$safe B"
            safe < 1_000_000L -> "${(safe / 1_000.0).roundToInt().coerceAtLeast(1)} KB"
            safe < 1_000_000_000L -> {
                val mb = safe / 1_000_000.0
                if (mb < 100.0) "${formatOneDecimalTrim(mb)} MB" else "${mb.roundToInt()} MB"
            }
            else -> {
                val gb = safe / 1_000_000_000.0
                "${String.format(Locale.ROOT, "%.2f", gb).trimEnd('0').trimEnd('.')} GB"
            }
        }
    }

    fun formatSizeSummary(
        downloadedBytes: Long?,
        totalBytes: Long?,
        locale: Locale = Locale.ENGLISH,
    ): String? = when {
        downloadedBytes != null && totalBytes != null && totalBytes > 0L ->
            "${formatReadableBytes(downloadedBytes)} / ${formatReadableBytes(totalBytes)}"
        downloadedBytes != null && downloadedBytes > 0L -> when (locale.appLocaleBucket()) {
            AppLocaleBucket.ZH -> "已下载 ${formatReadableBytes(downloadedBytes)}"
            AppLocaleBucket.RU -> "Скачано ${formatReadableBytes(downloadedBytes)}"
            AppLocaleBucket.EN -> "${formatReadableBytes(downloadedBytes)} downloaded"
        }
        else -> null
    }

    fun formatCompactSizeSummary(downloadedBytes: Long?, totalBytes: Long?): String? = when {
        downloadedBytes != null && totalBytes != null && totalBytes > 0L ->
            "${formatCompactBytes(downloadedBytes)}/${formatCompactBytes(totalBytes)}"
        downloadedBytes != null && downloadedBytes > 0L ->
            formatCompactBytes(downloadedBytes)
        else -> null
    }

    fun formatShortChipText(
        progress: CapsuleDownloadProgress,
        mode: DownloadRingMode,
        indeterminate: Boolean,
        locale: Locale = Locale.ENGLISH,
    ): String {
        val bucket = locale.appLocaleBucket()
        when (progress.status) {
            DownloadStatus.COMPLETED -> return when (bucket) {
                AppLocaleBucket.ZH -> "下载完成"
                AppLocaleBucket.RU -> "Готово"
                AppLocaleBucket.EN -> "Done"
            }
            DownloadStatus.FAILED -> return when (bucket) {
                AppLocaleBucket.ZH -> "下载失败"
                AppLocaleBucket.RU -> "Ошибка"
                AppLocaleBucket.EN -> "Failed"
            }
            DownloadStatus.ACTIVE -> Unit
        }
        if (mode == DownloadRingMode.SIZE && progress.downloadedBytes != null) {
            return formatCompactBytes(progress.downloadedBytes).take(7)
        }
        val pct = progress.percent
        if (pct != null) {
            return "$pct%"
        }
        val eta = formatEtaCompact(progress.etaSeconds, progress.status, indeterminate, locale)
        val compactEta = eta.replace(" ", "")
        return if (compactEta.length <= 7) compactEta else when (bucket) {
            AppLocaleBucket.ZH -> "下载中"
            AppLocaleBucket.RU -> "Загр."
            AppLocaleBucket.EN -> "Loading"
        }
    }

    private fun formatOneDecimalTrim(value: Double): String {
        val rounded = (value * 10.0).roundToInt() / 10.0
        return if (rounded % 1.0 == 0.0) {
            rounded.toInt().toString()
        } else {
            String.format(Locale.ROOT, "%.1f", rounded)
        }
    }
}
