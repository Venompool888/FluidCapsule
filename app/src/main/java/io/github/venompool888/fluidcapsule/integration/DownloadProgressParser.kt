package io.github.venompool888.fluidcapsule.integration

import android.app.Notification
import io.github.venompool888.fluidcapsule.core.DownloadStatus
import io.github.venompool888.fluidcapsule.notification.NormalizedNotification
import java.util.Locale
import java.util.regex.Pattern
import kotlin.math.roundToInt

data class ParsedDownloadProgress(
    val status: DownloadStatus,
    val fraction: Float?,
    val percent: Int?,
    val downloadedBytes: Long?,
    val totalBytes: Long?,
    val explicitEtaSeconds: Long?,
    val indeterminate: Boolean,
    val itemLabel: String?,
)

object DownloadProgressParser {
    const val DOWNLOAD_MANAGER_PACKAGE = "com.android.providers.downloads"
    const val GOOGLE_DRIVE_PACKAGE = "com.google.android.apps.docs"

    fun parse(
        notification: NormalizedNotification,
        wasTracked: Boolean,
    ): ParsedDownloadProgress? {
        if (notification.isGroupSummary) return null
        if (notification.packageName in KNOWN_NON_DOWNLOAD_PACKAGES) return null
        if (notification.category in EXCLUDED_CATEGORIES) return null

        val allText = listOf(
            notification.title,
            notification.primaryText,
            notification.combinedText,
            notification.subText,
            notification.infoText,
        ).filter { it.isNotBlank() }.joinToString("\n")
        val byteSearchText = listOf(
            notification.primaryText,
            notification.infoText,
            notification.subText,
            notification.combinedText,
        ).filter { it.isNotBlank() }.joinToString("\n")
        val nonTitleByteSearchText = listOf(
            notification.primaryText,
            notification.infoText,
            notification.subText,
        ).filter { it.isNotBlank() }.joinToString("\n")
        val lower = allText.lowercase()

        val hasDownloadKeyword = containsAny(lower, DOWNLOAD_KEYWORDS)
        val hasUploadKeyword = containsAny(lower, UPLOAD_KEYWORDS)
        if (hasUploadKeyword && !hasDownloadKeyword) return null

        val isDownloadManager = notification.packageName == DOWNLOAD_MANAGER_PACKAGE

        if (!notification.hasProgress) {
            if (!wasTracked) return null
            val hasTerminalCompletion = containsAny(lower, TERMINAL_COMPLETION_KEYWORDS)
            val hasParticipleCompletion = containsAny(lower, PARTICIPLE_COMPLETION_KEYWORDS)
            val status = when {
                containsAny(lower, FAILURE_KEYWORDS) -> DownloadStatus.FAILED
                hasTerminalCompletion || (hasParticipleCompletion && !notification.isOngoing) ->
                    DownloadStatus.COMPLETED
                else -> return null
            }
            val bytes = parseByteProgress(byteSearchText, nonTitleByteSearchText)
            val itemLabel = extractItemLabel(notification, status)
            return ParsedDownloadProgress(
                status = status,
                fraction = if (status == DownloadStatus.COMPLETED) 1f else null,
                percent = if (status == DownloadStatus.COMPLETED) 100 else null,
                downloadedBytes = bytes?.downloadedBytes,
                totalBytes = bytes?.totalBytes,
                explicitEtaSeconds = null,
                indeterminate = false,
                itemLabel = itemLabel,
            )
        }

        val bytes = parseByteProgress(byteSearchText, nonTitleByteSearchText)
        val explicitEta = parseExplicitEtaSeconds(allText)
        val channelMentionsDownload = notification.channelId.contains("download", ignoreCase = true)
        val isBrowserOrDownloader = notification.packageName in BROWSER_OR_DOWNLOADER_PACKAGES
        val isLikelyDownload = isDownloadManager ||
            hasDownloadKeyword ||
            channelMentionsDownload ||
            (isBrowserOrDownloader && (bytes != null || explicitEta != null))
        if (!isLikelyDownload) return null

        val rawFraction = when {
            !notification.progressIndeterminate && notification.progressMax > 0 ->
                (notification.progress.toDouble() / notification.progressMax.toDouble())
                    .toFloat()
                    .coerceIn(0f, 1f)
            bytes != null && bytes.downloadedBytes != null && bytes.totalBytes != null && bytes.totalBytes > 0L ->
                (bytes.downloadedBytes.toDouble() / bytes.totalBytes.toDouble())
                    .toFloat()
                    .coerceIn(0f, 1f)
            else -> PERCENT_REGEX.find(lower)?.groupValues?.get(1)?.toIntOrNull()
                ?.coerceIn(0, 100)
                ?.let { it / 100f }
        }

        // Bare participle words ("downloaded" / "已下载" / "скачано") frequently appear in active
        // progress strings like "已下载 45 MB / 100 MB" or "20% downloaded". Never classify those
        // as COMPLETED while the download is ongoing or incomplete (< 0.999f).
        val hasTerminalCompletion = containsAny(lower, TERMINAL_COMPLETION_KEYWORDS)
        val hasParticipleCompletion = containsAny(lower, PARTICIPLE_COMPLETION_KEYWORDS)
        val isCompleted = hasTerminalCompletion ||
            (hasParticipleCompletion && !notification.isOngoing && (rawFraction == null || rawFraction >= 0.999f))
        val status = when {
            containsAny(lower, FAILURE_KEYWORDS) -> DownloadStatus.FAILED
            isCompleted -> DownloadStatus.COMPLETED
            else -> DownloadStatus.ACTIVE
        }
        val fraction = if (status == DownloadStatus.COMPLETED) 1f else rawFraction
        val percent = when {
            status == DownloadStatus.COMPLETED -> 100
            fraction != null -> (fraction * 100f).roundToInt().coerceIn(0, 100)
            else -> null
        }
        val indeterminate = status == DownloadStatus.ACTIVE &&
            notification.progressIndeterminate &&
            fraction == null

        return ParsedDownloadProgress(
            status = status,
            fraction = fraction,
            percent = percent,
            downloadedBytes = bytes?.downloadedBytes,
            totalBytes = bytes?.totalBytes,
            explicitEtaSeconds = explicitEta,
            indeterminate = indeterminate,
            itemLabel = extractItemLabel(notification, status),
        )
    }

    internal fun parseByteProgress(
        text: String,
        singleSizeFallbackText: String = text,
    ): ByteProgressMatch? {
        if (text.isBlank()) return null

        PAIR_WITH_BOTH_UNITS.find(text)?.let { match ->
            val downloaded = toBytes(match.groupValues[1], match.groupValues[2])
            val total = toBytes(match.groupValues[3], match.groupValues[4])
            if (downloaded != null && total != null && total > 0L) {
                return ByteProgressMatch(
                    downloadedBytes = downloaded.coerceAtMost(total),
                    totalBytes = total,
                )
            }
        }

        PAIR_WITH_TRAILING_UNIT.find(text)?.let { match ->
            val unit = match.groupValues[3]
            val downloaded = toBytes(match.groupValues[1], unit)
            val total = toBytes(match.groupValues[2], unit)
            if (downloaded != null && total != null && total > 0L) {
                return ByteProgressMatch(
                    downloadedBytes = downloaded.coerceAtMost(total),
                    totalBytes = total,
                )
            }
        }

        if (singleSizeFallbackText.isNotBlank()) {
            SINGLE_SIZE_IN_DOWNLOAD.find(singleSizeFallbackText)?.let { match ->
                val downloaded = toBytes(match.groupValues[1], match.groupValues[2])
                if (downloaded != null && downloaded > 0L) {
                    return ByteProgressMatch(downloadedBytes = downloaded, totalBytes = null)
                }
            }
        }

        return null
    }

    internal fun parseExplicitEtaSeconds(text: String): Long? {
        if (text.isBlank()) return null
        firstPositiveDurationSeconds(ENGLISH_ETA_REGEX, text)?.let { return it }
        firstPositiveDurationSeconds(CHINESE_ETA_REGEX, text)?.let { return it }
        firstPositiveDurationSeconds(RUSSIAN_ETA_PREFIX_REGEX, text)?.let { return it }
        firstPositiveDurationSeconds(RUSSIAN_ETA_SUFFIX_REGEX, text)?.let { return it }
        return null
    }

    private fun firstPositiveDurationSeconds(regex: Regex, text: String): Long? {
        for (match in regex.findAll(text)) {
            val hours = match.groupValues[1].toLongOrNull() ?: 0L
            val mins = match.groupValues[2].toLongOrNull() ?: 0L
            val secs = match.groupValues[3].toLongOrNull() ?: 0L
            if (hours > 0L || mins > 0L || secs > 0L) {
                return hours * 3600L + mins * 60L + secs
            }
        }
        return null
    }

    private fun extractItemLabel(
        notification: NormalizedNotification,
        status: DownloadStatus,
    ): String? {
        val candidates = listOf(
            notification.title,
            notification.primaryText,
        ).map { it.trim() }.filter { it.isNotEmpty() && !EMAIL_REGEX.matches(it) }
        val first = candidates.firstOrNull() ?: return null
        if (status != DownloadStatus.ACTIVE && first.length <= 40) return first
        return first.take(80)
    }

    private fun toBytes(rawNumber: String, rawUnit: String): Long? {
        val normalized = normalizeNumber(rawNumber).toDoubleOrNull() ?: return null
        if (normalized < 0.0) return null
        val multiplier = when (rawUnit.uppercase(Locale.ROOT)) {
            "B", "Б" -> 1.0
            "K", "KB", "К", "КБ" -> 1_000.0
            "KIB", "КИБ" -> 1_024.0
            "M", "MB", "М", "МБ" -> 1_000_000.0
            "MIB", "МИБ" -> 1_048_576.0
            "G", "GB", "Г", "ГБ" -> 1_000_000_000.0
            "GIB", "ГИБ" -> 1_073_741_824.0
            "T", "TB", "Т", "ТБ" -> 1_000_000_000_000.0
            "TIB", "ТИБ" -> 1_099_511_627_776.0
            else -> return null
        }
        return (normalized * multiplier).toLong()
    }

    private fun normalizeNumber(raw: String): String {
        val trimmed = raw.trim()
        return if (',' in trimmed && '.' !in trimmed) {
            val parts = trimmed.split(',')
            if (parts.size == 2 && parts[1].length <= 2) {
                "${parts[0]}.${parts[1]}"
            } else {
                trimmed.replace(",", "")
            }
        } else {
            trimmed.replace(",", "")
        }
    }

    private fun containsAny(text: String, needles: Set<String>): Boolean =
        needles.any(text::contains)

    internal data class ByteProgressMatch(
        val downloadedBytes: Long?,
        val totalBytes: Long?,
    )

    private val KNOWN_NON_DOWNLOAD_PACKAGES = setOf(
        NotificationStageClassifier.LOCALSEND_PACKAGE,
        NotificationStageClassifier.MEITUAN_PACKAGE,
        SpeedtestTextParser.SPEEDTEST_PACKAGE,
    )

    private val BROWSER_OR_DOWNLOADER_PACKAGES = setOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.sec.android.app.sbrowser",
        "org.mozilla.firefox",
        "com.microsoft.emmx",
        "com.brave.browser",
        "com.opera.browser",
        "com.UCMobile",
        "com.quark.browser",
        "idm.internet.download.manager",
        "idm.internet.download.manager.plus",
    )

    private val EXCLUDED_CATEGORIES = setOf(
        Notification.CATEGORY_TRANSPORT,
        Notification.CATEGORY_CALL,
        Notification.CATEGORY_ALARM,
        Notification.CATEGORY_STOPWATCH,
        Notification.CATEGORY_NAVIGATION,
        Notification.CATEGORY_WORKOUT,
        Notification.CATEGORY_LOCATION_SHARING,
        Notification.CATEGORY_REMINDER,
        Notification.CATEGORY_EVENT,
    )

    private val DOWNLOAD_KEYWORDS = setOf(
        "downloading",
        "download",
        "downloaded",
        "making available offline",
        "正在下载",
        "下载中",
        "下载",
        "已下载",
        "离线保存",
        "скачивание",
        "скачивается",
        "загрузка",
        "загружается",
        "скачано",
        "офлайн-доступ",
    )

    private val UPLOAD_KEYWORDS = setOf(
        "uploading",
        "uploaded",
        "upload complete",
        "正在上传",
        "上传中",
        "上传完成",
        "已上传",
        "отправка",
        "выгрузка",
        "выгружается",
        "отправлено",
        "выгружено",
    )

    private val TERMINAL_COMPLETION_KEYWORDS = setOf(
        "download complete",
        "download completed",
        "download finished",
        "made available offline",
        "下载完成",
        "下载成功",
        "已离线保存",
        "скачивание завершено",
        "загрузка завершена",
        "файл скачан",
        "доступно офлайн",
    )

    private val PARTICIPLE_COMPLETION_KEYWORDS = setOf(
        "downloaded",
        "已下载",
        "скачано",
    )

    private val FAILURE_KEYWORDS = setOf(
        "download failed",
        "download unsuccessful",
        "failed to download",
        "cancelled",
        "canceled",
        "下载失败",
        "下载已取消",
        "下载出错",
        "ошибка загрузки",
        "ошибка скачивания",
        "не удалось скачать",
        "не удалось загрузить",
        "скачивание отменено",
        "загрузка отменена",
        "отменено",
    )

    private val PERCENT_REGEX = Regex("(\\d{1,3})\\s*%")
    private val EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

    private val PAIR_WITH_BOTH_UNITS = Pattern.compile(
        "(\\d+(?:[.,]\\d+)?)\\s*(KiB|MiB|GiB|TiB|KB|MB|GB|TB|КиБ|МиБ|ГиБ|ТиБ|КБ|МБ|ГБ|ТБ|B|K|M|G|Б|К|М|Г)(?![a-zA-Zа-яА-ЯёЁ])\\s*(?:/|of|共|из)\\s*(\\d+(?:[.,]\\d+)?)\\s*(KiB|MiB|GiB|TiB|KB|MB|GB|TB|КиБ|МиБ|ГиБ|ТиБ|КБ|МБ|ГБ|ТБ|B|K|M|G|Б|К|М|Г)(?![a-zA-Zа-яА-ЯёЁ])",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
    ).toRegex()

    private val PAIR_WITH_TRAILING_UNIT = Pattern.compile(
        "(\\d+(?:[.,]\\d+)?)\\s*/\\s*(\\d+(?:[.,]\\d+)?)\\s*(KiB|MiB|GiB|TiB|KB|MB|GB|TB|КиБ|МиБ|ГиБ|ТиБ|КБ|МБ|ГБ|ТБ|B|Б)(?![a-zA-Zа-яА-ЯёЁ])",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
    ).toRegex()

    private val SINGLE_SIZE_IN_DOWNLOAD = Pattern.compile(
        "(?:^|[\\s·•(])(\\d+(?:[.,]\\d+)?)\\s*(KiB|MiB|GiB|TiB|KB|MB|GB|TB|КиБ|МиБ|ГиБ|ТиБ|КБ|МБ|ГБ|ТБ)(?![a-zA-Zа-яА-ЯёЁ0-9._-])",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
    ).toRegex()

    private val ENGLISH_ETA_REGEX = Regex(
        "(?:(\\d+)\\s*(?:hours?|hrs?|hr|h)\\b[,\\s]*)?(?:(\\d+)\\s*(?:minutes?|mins?|min|m)\\b[,\\s]*)?(?:(\\d+)\\s*(?:seconds?|secs?|sec|s)\\b)?\\s*(?:left|remaining)\\b",
        RegexOption.IGNORE_CASE,
    )

    private val CHINESE_ETA_REGEX = Regex(
        "(?:剩余|还剩|约)\\s*(?:(\\d+)\\s*(?:小时|时)[\\s,]*)?(?:(\\d+)\\s*(?:分钟|分)[\\s,]*)?(?:(\\d+)\\s*(?:秒钟|秒))?",
    )

    private val RUSSIAN_ETA_PREFIX_REGEX = Pattern.compile(
        "(?:осталось|осталась|остался|примерно)\\s+(?:(\\d+)\\s*(?:ч(?:ас(?:ов|а)?)?)(?![a-zA-Zа-яА-ЯёЁ])\\.?[\\s,]*)?(?:(\\d+)\\s*(?:мин(?:ут[аы]?)?|м)(?![a-zA-Zа-яА-ЯёЁ])\\.?[\\s,]*)?(?:(\\d+)\\s*(?:сек(?:унд[аы]?)?|с)(?![a-zA-Zа-яА-ЯёЁ])\\.?)?",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
    ).toRegex()

    private val RUSSIAN_ETA_SUFFIX_REGEX = Pattern.compile(
        "(?:(\\d+)\\s*(?:ч(?:ас(?:ов|а)?)?)(?![a-zA-Zа-яА-ЯёЁ])\\.?[\\s,]*)?(?:(\\d+)\\s*(?:мин(?:ут[аы]?)?|м)(?![a-zA-Zа-яА-ЯёЁ])\\.?[\\s,]*)?(?:(\\d+)\\s*(?:сек(?:унд[аы]?)?|с)(?![a-zA-Zа-яА-ЯёЁ])\\.?)?\\s*(?:осталось|осталась|остался)(?![a-zA-Zа-яА-ЯёЁ])",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
    ).toRegex()
}
