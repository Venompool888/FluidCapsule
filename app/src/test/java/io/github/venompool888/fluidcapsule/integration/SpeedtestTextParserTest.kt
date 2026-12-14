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
}
