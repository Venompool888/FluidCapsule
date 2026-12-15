package io.github.venompool888.fluidcapsule.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmailAppClassifierTest {
    @Test
    fun `recognizes known email packages`() {
        assertTrue(EmailAppClassifier.isEmailApp("com.google.android.gm", emptySet()))
        assertTrue(EmailAppClassifier.isEmailApp("com.microsoft.office.outlook", emptySet()))
        assertTrue(EmailAppClassifier.isEmailApp("ch.protonmail.android", emptySet()))
        assertTrue(EmailAppClassifier.isEmailApp("net.thunderbird.android", emptySet()))
        assertTrue(EmailAppClassifier.isEmailApp("com.fsck.k9", emptySet()))
        assertTrue(EmailAppClassifier.isEmailApp("ru.yandex.mail", emptySet()))
        assertTrue(EmailAppClassifier.isEmailApp("ru.mail.mailapp", emptySet()))
        assertTrue(EmailAppClassifier.isEmailApp("com.readdle.spark", emptySet()))
        assertTrue(EmailAppClassifier.isEmailApp("eu.faircode.email", emptySet()))
        assertTrue(EmailAppClassifier.isEmailApp("com.fastmail.app", emptySet()))
    }

    @Test
    fun `recognizes apps that handle mailto links`() {
        assertTrue(
            EmailAppClassifier.isEmailApp(
                "example.custom.mail",
                setOf("example.custom.mail"),
            ),
        )
    }

    @Test
    fun `does not classify unrelated apps as email`() {
        assertFalse(EmailAppClassifier.isEmailApp("example.chat", emptySet()))
    }
}
