package io.github.venompool888.fluidcapsule.integration

import java.util.Locale
import java.util.regex.Pattern

enum class SpeedUnit(
    val enLabel: String,
    val ruLabel: String,
    val compactSuffix: String,
    val toMbpsFactor: Double,
) {
    KBPS("Kbps", "Кбит/с", "K", 0.001),
    MBPS("Mbps", "Мбит/с", "", 1.0),
    GBPS("Gbps", "Гбит/с", "G", 1_000.0),
}

object SpeedtestTextParser {
    const val SPEEDTEST_PACKAGE = "org.zwanoo.android.speedtest"

    private data class MetricPattern(
        val label: String,
        val inlineRegex: Regex,
    )

    private data class SpeedSample(
        val mbps: Double,
        val unit: SpeedUnit,
    )

    private const val NUMBER_PATTERN = "([0-9]+(?:[.,][0-9]+)?)"
    private const val UNIT_PATTERN =
        "(?:\\s*(Gbps|Mbps|Kbps|Гбит/с|Мбит/с|Кбит/с|Gb/s|Mb/s|Kb/s)(?![A-Za-zА-Яа-яЁё]))?"

    private val PING_PATTERNS = compilePatterns(
        listOf("idle ping", "ping", "延迟", "延时", "延遲", "пинг", "задержка", "latence", "latenz", "latencia", "レイテンシ"),
    )
    private val DOWNLOAD_PATTERNS = compilePatterns(
        listOf("download", "下载", "下載", "скачивание", "загрузка", "получение", "téléchargement", "descarga", "ダウンロード"),
    )
    private val UPLOAD_PATTERNS = compilePatterns(
        listOf("upload", "上传", "上傳", "отдача", "выгрузка", "téléversement", "subida", "アップロード"),
    )
    private val NUMBER = Regex(NUMBER_PATTERN)
    private val UNIT_REGEX = Pattern.compile(
        "(Gbps|Mbps|Kbps|Гбит/с|Мбит/с|Кбит/с|Gb/s|Mb/s|Kb/s)(?![A-Za-zА-Яа-яЁё])",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
    ).toRegex()
    private val STANDALONE_UNIT_REGEX = Pattern.compile(
        "^\\s*(Gbps|Mbps|Kbps|Гбит/с|Мбит/с|Кбит/с|Gb/s|Mb/s|Kb/s)\\s*$",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
    ).toRegex()

    fun parse(rawTexts: List<String>): SpeedtestSnapshot? {
        val texts = rawTexts.map(String::trim).filter(String::isNotEmpty).distinct()
        if (texts.isEmpty()) return null
        val joined = texts.joinToString(" | ")
        val ping = findScalarMetric(texts, joined, PING_PATTERNS)
        val download = findSpeedMetric(texts, joined, DOWNLOAD_PATTERNS)
        val upload = findSpeedMetric(texts, joined, UPLOAD_PATTERNS)
        if (ping == null && download == null && upload == null) return null
        return SpeedtestSnapshot(
            pingMs = ping,
            downloadMbps = download?.mbps,
            uploadMbps = upload?.mbps,
            downloadUnit = download?.unit ?: SpeedUnit.MBPS,
            uploadUnit = upload?.unit ?: SpeedUnit.MBPS,
        )
    }

    private fun compilePatterns(labels: List<String>): List<MetricPattern> = labels.map { label ->
        MetricPattern(
            label = label,
            inlineRegex = Pattern.compile(
                "${Pattern.quote(label)}[^0-9|]{0,24}$NUMBER_PATTERN$UNIT_PATTERN",
                Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
            ).toRegex(),
        )
    }

    private fun findScalarMetric(
        texts: List<String>,
        joined: String,
        patterns: List<MetricPattern>,
    ): Double? {
        patterns.forEach { pattern ->
            pattern.inlineRegex.find(joined)?.let { match ->
                parseDecimal(match.groupValues[1])?.let { return it }
            }
            val index = texts.indexOfFirst { it.contains(pattern.label, ignoreCase = true) }
            if (index >= 0) {
                texts.drop(index + 1).take(3).forEach { candidate ->
                    NUMBER.find(candidate)?.value?.let(::parseDecimal)?.let { return it }
                }
            }
        }
        return null
    }

    private fun findSpeedMetric(
        texts: List<String>,
        joined: String,
        patterns: List<MetricPattern>,
    ): SpeedSample? {
        patterns.forEach { pattern ->
            pattern.inlineRegex.find(joined)?.let { match ->
                val rawValue = parseDecimal(match.groupValues[1]) ?: return@let
                val unit = parseUnit(match.groupValues.getOrNull(2))
                    ?: detectUnit(match.value)
                    ?: SpeedUnit.MBPS
                return SpeedSample(mbps = rawValue * unit.toMbpsFactor, unit = unit)
            }
            val index = texts.indexOfFirst { it.contains(pattern.label, ignoreCase = true) }
            if (index >= 0) {
                val labelUnit = detectUnit(texts[index])
                val window = texts.drop(index + 1).take(3)
                window.forEachIndexed { offset, candidate ->
                    val numberMatch = NUMBER.find(candidate) ?: return@forEachIndexed
                    val rawValue = parseDecimal(numberMatch.value) ?: return@forEachIndexed
                    val nextStandaloneUnit = window.getOrNull(offset + 1)
                        ?.takeIf { STANDALONE_UNIT_REGEX.matches(it) }
                        ?.let(::detectUnit)
                    val candidateUnit = detectUnit(candidate)
                        ?: nextStandaloneUnit
                        ?: labelUnit
                        ?: SpeedUnit.MBPS
                    return SpeedSample(mbps = rawValue * candidateUnit.toMbpsFactor, unit = candidateUnit)
                }
            }
        }
        return null
    }

    private fun parseDecimal(raw: String): Double? =
        raw.trim().replace(',', '.').toDoubleOrNull()

    private fun detectUnit(text: String): SpeedUnit? =
        UNIT_REGEX.find(text)?.groupValues?.get(1)?.let(::parseUnit)

    private fun parseUnit(raw: String?): SpeedUnit? {
        val normalized = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when (normalized) {
            "gbps", "gb/s", "гбит/с" -> SpeedUnit.GBPS
            "mbps", "mb/s", "мбит/с" -> SpeedUnit.MBPS
            "kbps", "kb/s", "кбит/с" -> SpeedUnit.KBPS
            else -> null
        }
    }
}

data class SpeedtestSnapshot(
    val pingMs: Double?,
    val downloadMbps: Double?,
    val uploadMbps: Double?,
    val downloadUnit: SpeedUnit = SpeedUnit.MBPS,
    val uploadUnit: SpeedUnit = SpeedUnit.MBPS,
) {
    val progress: Int
        get() = when {
            uploadMbps != null -> 100
            downloadMbps != null -> 66
            pingMs != null -> 33
            else -> 0
        }

    val shortText: String
        get() = shortText(Locale.ENGLISH)

    fun shortText(locale: Locale): String = when {
        uploadMbps != null -> "↑ ${formatCompactSpeed(uploadMbps, uploadUnit)}"
        downloadMbps != null -> "↓ ${formatCompactSpeed(downloadMbps, downloadUnit)}"
        pingMs != null -> "${format(pingMs)} ms"
        else -> when (locale.language) {
            "zh" -> "测速中"
            "ru" -> "Тест"
            else -> "Testing"
        }
    }

    fun body(locale: Locale = Locale.ENGLISH): String = buildList {
        when (locale.language) {
            "zh" -> {
                pingMs?.let { add("Ping ${format(it)} ms") }
                downloadMbps?.let { add("下载 ${formatSpeedWithUnit(it, downloadUnit, locale)}") }
                uploadMbps?.let { add("上传 ${formatSpeedWithUnit(it, uploadUnit, locale)}") }
            }
            "ru" -> {
                pingMs?.let { add("Пинг ${format(it)} мс") }
                downloadMbps?.let { add("Скачивание ${formatSpeedWithUnit(it, downloadUnit, locale)}") }
                uploadMbps?.let { add("Отдача ${formatSpeedWithUnit(it, uploadUnit, locale)}") }
            }
            else -> {
                pingMs?.let { add("Ping ${format(it)} ms") }
                downloadMbps?.let { add("Download ${formatSpeedWithUnit(it, downloadUnit, locale)}") }
                uploadMbps?.let { add("Upload ${formatSpeedWithUnit(it, uploadUnit, locale)}") }
            }
        }
    }.joinToString(" · ")

    fun completedNotificationBody(locale: Locale = Locale.ENGLISH): String = buildList {
        downloadMbps?.let { add("↓ ${formatSpeedWithUnit(it, downloadUnit, locale)}") }
        uploadMbps?.let { add("↑ ${formatSpeedWithUnit(it, uploadUnit, locale)}") }
        pingMs?.let {
            val pingLabel = if (locale.language == "ru") "Пинг ${format(it)} мс" else "Ping ${format(it)} ms"
            add(pingLabel)
        }
    }.joinToString(" · ")

    fun completedNotificationShortText(locale: Locale = Locale.ENGLISH): String = buildList {
        downloadMbps?.let { add("↓${formatCompactSpeed(it, downloadUnit)}") }
        uploadMbps?.let { add("↑${formatCompactSpeed(it, uploadUnit)}") }
    }.joinToString(" ").ifEmpty {
        when (locale.language) {
            "zh" -> "完成"
            "ru" -> "Готово"
            else -> "Done"
        }
    }

    private fun formatCompactSpeed(mbps: Double, unit: SpeedUnit): String {
        val displayValue = mbps / unit.toMbpsFactor
        return "${format(displayValue)}${unit.compactSuffix}"
    }

    private fun formatSpeedWithUnit(mbps: Double, unit: SpeedUnit, locale: Locale): String {
        val displayValue = mbps / unit.toMbpsFactor
        val unitLabel = if (locale.language == "ru") unit.ruLabel else unit.enLabel
        return "${format(displayValue)} $unitLabel"
    }

    private fun format(value: Double): String = if (value % 1.0 == 0.0) {
        value.toInt().toString()
    } else {
        "%.2f".format(Locale.US, value).trimEnd('0').trimEnd('.')
    }
}
