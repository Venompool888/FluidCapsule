package io.github.venompool888.fluidcapsule.parser

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class OtpPresentationTest {
    @Test
    fun showsSourceAppAndSender() {
        val result = OtpPresentationFormatter.format("Telegram", "开源软件")

        assertEquals("Code · 开源软件", result.title)
        assertEquals("Telegram", result.sourceLabel)

        val ruResult = OtpPresentationFormatter.format("Telegram", "Банк", Locale.forLanguageTag("ru"))
        assertEquals("Код · Банк", ruResult.title)

        val zhResult = OtpPresentationFormatter.format("Telegram", "开源软件", Locale.SIMPLIFIED_CHINESE)
        assertEquals("验证码 · 开源软件", zhResult.title)
    }

    @Test
    fun avoidsRepeatingAppNameAsSender() {
        val result = OtpPresentationFormatter.format("QQ", "QQ")

        assertEquals("Verification code", result.title)
        assertEquals("QQ", result.sourceLabel)

        val ruResult = OtpPresentationFormatter.format("Telegram", "Telegram", Locale.forLanguageTag("ru"))
        assertEquals("Код подтверждения", ruResult.title)
    }

    @Test
    fun fallsBackForMissingLabels() {
        val result = OtpPresentationFormatter.format(" ", " ")

        assertEquals("Verification code", result.title)
        assertEquals("Unknown app", result.sourceLabel)

        val ruResult = OtpPresentationFormatter.format(" ", " ", Locale.forLanguageTag("ru"))
        assertEquals("Код подтверждения", ruResult.title)
        assertEquals("Неизвестное приложение", ruResult.sourceLabel)

        val zhResult = OtpPresentationFormatter.format(" ", " ", Locale.SIMPLIFIED_CHINESE)
        assertEquals("验证码", zhResult.title)
        assertEquals("未知应用", zhResult.sourceLabel)
    }
}
