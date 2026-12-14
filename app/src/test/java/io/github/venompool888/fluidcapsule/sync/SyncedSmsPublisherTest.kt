package io.github.venompool888.fluidcapsule.sync

import io.github.venompool888.fluidcapsule.core.CapsuleAction
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.core.CapsulePrivacy
import io.github.venompool888.fluidcapsule.rules.RulePack
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class SyncedSmsPublisherTest {
    private val display = SyncedSmsDisplay("our.package", "Pixel", 1_000L, false)
    private fun sms(body: String) = JSONObject().put("kind", "sms").put("type", 1).put("address", " +614123 ").put("body", body)

    @Test fun incomingOtpUsesPresentationPrivacyValidityAndSharedDedupe() {
        val event = SyncedSmsPublisher.capsule("source:123", sms("您的验证码为 482913，3 分钟内有效"), RulePack.EMPTY, display)!!
        assertEquals(CapsuleKind.OTP, event.kind)
        assertEquals("sync:source:123", event.eventId)
        assertEquals("our.package", event.sourcePackage)
        assertEquals("SMS · Pixel", event.sourceLabel)
        assertEquals("Code · +614123", event.title)
        assertEquals("482913", event.shortText)
        assertEquals("Valid 3 min · Tap to copy", event.body)
        assertEquals(CapsuleAction.CopySensitiveText("482913"), event.action)
        assertEquals(CapsulePrivacy.HIDE_SENSITIVE, event.privacy)
        assertEquals(181_000L, event.expiresAtMillis)
        assertEquals("sms-otp:482913", event.dedupeKey)

        val zhEvent = SyncedSmsPublisher.capsule(
            "source:123-zh",
            sms("您的验证码为 482913，3 分钟内有效"),
            RulePack.EMPTY,
            display.copy(locale = Locale.SIMPLIFIED_CHINESE),
        )!!
        assertEquals("短信 · Pixel", zhEvent.sourceLabel)
        assertEquals("验证码 · +614123", zhEvent.title)
        assertEquals("3 分钟内有效 · 点击复制", zhEvent.body)

        val ruEvent = SyncedSmsPublisher.capsule(
            "source:123-ru",
            sms("Код подтверждения: 482913. Действует 5 минут."),
            RulePack.EMPTY,
            display.copy(locale = Locale.forLanguageTag("ru")),
        )!!
        assertEquals("SMS · Pixel", ruEvent.sourceLabel)
        assertEquals("Код · +614123", ruEvent.title)
        assertEquals("482913", ruEvent.shortText)
        assertEquals("Действует 5 мин · Нажмите", ruEvent.body)
    }

    @Test fun otpWithoutValidityUsesFiveMinutesAndCanShowDirectly() {
        val event = SyncedSmsPublisher.capsule("source:123", sms("Your verification code is 482913"), RulePack.EMPTY,
            display.copy(showOtpDirectly = true))!!
        assertEquals("Tap to copy", event.body)
        assertEquals(301_000L, event.expiresAtMillis)
        assertEquals(CapsulePrivacy.SHOW_FULL, event.privacy)
        val overridden = SyncedSmsPublisher.capsule("source:124", sms("验证码 482913，3 分钟内有效"), RulePack.EMPTY,
            display.copy(otpTtlOverride = 7))!!
        assertEquals(421_000L, overridden.expiresAtMillis)
    }

    @Test fun ordinarySmsUsesTrimmedBodyFullPrivacyNoActionAndNotificationTtl() {
        val event = SyncedSmsPublisher.capsule("source:123", sms("  下午见面  \n"), RulePack.EMPTY, display.copy(plainTtlMinutes = 8))!!
        assertEquals(CapsuleKind.NOTIFICATION, event.kind)
        assertEquals("+614123", event.title)
        assertEquals("下午见面", event.shortText)
        assertEquals("下午见面", event.body)
        assertEquals(CapsuleAction.None, event.action)
        assertEquals(CapsulePrivacy.SHOW_FULL, event.privacy)
        assertEquals(481_000L, event.expiresAtMillis)
        assertEquals("sync:source:123", event.dedupeKey)
    }

    @Test fun ordinarySmsFallsBackToFiveMinutesWhenNoTtlIsAvailable() {
        val event = SyncedSmsPublisher.capsule("source:123", sms("下午见面"), RulePack.EMPTY,
            display.copy(plainTtlMinutes = 0))!!
        assertEquals(301_000L, event.expiresAtMillis)
        assertEquals(CapsuleKind.NOTIFICATION, event.kind)
    }

    @Test fun ignoresSentSmsRemoteSendCommandsAndUnknownKindsEvenWithOtp() {
        assertNull(SyncedSmsPublisher.capsule("sent", sms("验证码 482913").put("type", 2), RulePack.EMPTY, display))
        assertNull(SyncedSmsPublisher.capsule("command", JSONObject().put("kind", "send_sms"), RulePack.EMPTY, display))
        assertNull(SyncedSmsPublisher.capsule("other", sms("验证码 482913").put("kind", "mms"), RulePack.EMPTY, display))
        assertNull(SyncedSmsPublisher.capsule("missing", sms("验证码 482913").removeType(), RulePack.EMPTY, display))
    }

    private fun JSONObject.removeType(): JSONObject = apply { remove("type") }

    @Test fun ordinarySmsFollowsTheContentSettingButOtpDoesNot() {
        val hidden = display.copy(showContent = false)
        val plain = SyncedSmsPublisher.capsule("source:130", sms("下午见面"), RulePack.EMPTY, hidden)!!
        assertEquals(CapsulePrivacy.HIDE_SENSITIVE, plain.privacy)
        // The status-bar chip shows the sender, never the body, while content is hidden.
        assertEquals("+614123", plain.shortText)
        assertEquals(CapsulePrivacy.SHOW_FULL, SyncedSmsPublisher.capsule("source:131",
            sms("Your verification code is 482913"), RulePack.EMPTY, hidden.copy(showOtpDirectly = true))!!.privacy)
    }

    @Test fun longAndMultilineOrdinarySmsUseConciseChipAndExpandedBody() {
        val longSms = SyncedSmsPublisher.capsule(
            "source:132",
            sms("第一行通知内容较长\n第二行补充说明"),
            RulePack.EMPTY,
            display,
        )!!
        assertEquals("第一行通知内容", longSms.shortText)
        assertEquals("第一行通知内容较长 第二行补充说明", longSms.body)
        assertEquals("第一行通知内容较长\n第二行补充说明", longSms.expandedBody)
        assertEquals(display.now, longSms.sourcePostedAtMillis)
    }
}
