package io.github.venompool888.fluidcapsule.integration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.util.Locale

class SpeedtestTextParserTest {
    @Test fun parsesEnglishMetricsAcrossNodes() {
        val result = SpeedtestTextParser.parse(
            listOf("PING", "12", "DOWNLOAD Mbps", "318.45", "UPLOAD Mbps", "48.2"),
        )
        assertNotNull(result)
        assertEquals(12.0, result!!.pingMs!!, 0.001)
        assertEquals(318.45, result.downloadMbps!!, 0.001)
        assertEquals(48.2, result.uploadMbps!!, 0.001)
        assertEquals(100, result.progress)
        assertEquals("↓ 318.45 Mbps · ↑ 48.2 Mbps · Ping 12 ms", result.completedNotificationBody())
        assertEquals("↓318.45 ↑48.2", result.completedNotificationShortText())
    }

    @Test fun parsesChineseInlineMetrics() {
        val result = SpeedtestTextParser.parse(listOf("延迟 8 ms", "下载 95.6 Mbps"))!!
        assertEquals("↓ 95.6", result.shortText)
        assertEquals(66, result.progress)
    }

    @Test fun compactsRealCompletedNotificationLayout() {
        val result = SpeedtestTextParser.parse(
            "Test Complete\nDownload 406 Mbps\nUpload 32.2 Mbps".lines(),
        )!!
        assertEquals("↓ 406 Mbps · ↑ 32.2 Mbps", result.completedNotificationBody())
        assertEquals("↓406 ↑32.2", result.completedNotificationShortText())
    }

    @Test fun parsesRussianMetricsAndFormatsAllThreeLocales() {
        val result = SpeedtestTextParser.parse(
            listOf("Пинг", "9", "Скачивание Мбит/с", "210.5", "Отдача Мбит/с", "55.0"),
        )!!
        assertEquals(9.0, result.pingMs!!, 0.001)
        assertEquals(210.5, result.downloadMbps!!, 0.001)
        assertEquals(55.0, result.uploadMbps!!, 0.001)
        assertEquals(
            "Пинг 9 мс · Скачивание 210.5 Мбит/с · Отдача 55 Мбит/с",
            result.body(Locale.forLanguageTag("ru")),
        )
        assertEquals(
            "Ping 9 ms · 下载 210.5 Mbps · 上传 55 Mbps",
            result.body(Locale.SIMPLIFIED_CHINESE),
        )
        assertEquals(
            "Ping 9 ms · Download 210.5 Mbps · Upload 55 Mbps",
            result.body(Locale.ENGLISH),
        )
        assertEquals("Готово", SpeedtestSnapshot(null, null, null).completedNotificationShortText(Locale.forLanguageTag("ru")))
    }

    @Test fun parsesCommaDecimalsPreservesUnitsAndSupportsNonEnglishLabels() {
        val gbpsAndKbps = SpeedtestTextParser.parse(
            listOf("Ping 4 ms", "Download 1,25 Gbps", "Upload 850 Kbps"),
        )!!
        assertEquals(4.0, gbpsAndKbps.pingMs!!, 0.001)
        assertEquals(1250.0, gbpsAndKbps.downloadMbps!!, 0.001)
        assertEquals(0.85, gbpsAndKbps.uploadMbps!!, 0.001)
        assertEquals(SpeedUnit.GBPS, gbpsAndKbps.downloadUnit)
        assertEquals(SpeedUnit.KBPS, gbpsAndKbps.uploadUnit)
        assertEquals("↓ 1.25 Gbps · ↑ 850 Kbps · Ping 4 ms", gbpsAndKbps.completedNotificationBody())
        assertEquals("↓1.25G ↑850K", gbpsAndKbps.completedNotificationShortText())

        // Uppercase Cyrillic and comma decimals.
        val ruUpper = SpeedtestTextParser.parse(
            listOf("ПИНГ", "7", "СКАЧИВАНИЕ Гбит/с", "1,5", "ОТДАЧА Кбит/с", "750"),
        )!!
        assertEquals(7.0, ruUpper.pingMs!!, 0.001)
        assertEquals(1500.0, ruUpper.downloadMbps!!, 0.001)
        assertEquals(0.75, ruUpper.uploadMbps!!, 0.001)
        assertEquals(
            "Пинг 7 мс · Скачивание 1.5 Гбит/с · Отдача 750 Кбит/с",
            ruUpper.body(Locale.forLanguageTag("ru")),
        )
        assertEquals(
            "↓ 1.5 Гбит/с · ↑ 750 Кбит/с · Пинг 7 мс",
            ruUpper.completedNotificationBody(Locale.forLanguageTag("ru")),
        )

        // Traditional Chinese & Spanish/French support.
        val zhTrad = SpeedtestTextParser.parse(listOf("延遲 11 ms", "下載 320.5 Mbps", "上傳 64 Mbps"))!!
        assertEquals(11.0, zhTrad.pingMs!!, 0.001)
        assertEquals(320.5, zhTrad.downloadMbps!!, 0.001)
        assertEquals(64.0, zhTrad.uploadMbps!!, 0.001)

        val spanish = SpeedtestTextParser.parse(listOf("Latencia 14 ms", "Descarga 180,25 Mbps", "Subida 40,5 Mbps"))!!
        assertEquals(180.25, spanish.downloadMbps!!, 0.001)
        assertEquals(40.5, spanish.uploadMbps!!, 0.001)

        // Does not steal unit from a neighboring metric label.
        val mixedNodes = SpeedtestTextParser.parse(listOf("Download", "100", "Upload Gbps", "1.2"))!!
        assertEquals(100.0, mixedNodes.downloadMbps!!, 0.001)
        assertEquals(SpeedUnit.MBPS, mixedNodes.downloadUnit)
        assertEquals(1200.0, mixedNodes.uploadMbps!!, 0.001)
        assertEquals(SpeedUnit.GBPS, mixedNodes.uploadUnit)
    }
}
