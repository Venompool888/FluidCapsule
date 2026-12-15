package io.github.venompool888.fluidcapsule.action

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OtpClipboardHelperTest {
    @Test
    fun acceptsStandardAndHyphenatedThreeThreeOtpFormats() {
        listOf(
            "482913",
            "1234",
            "90779837",
            "G482913",
            "A7K29Q",
            "A1B-2C3",
            "7AB-C4D",
            "123-456",
            "123456789012",
        ).forEach { otp ->
            assertTrue("Expected valid OTP: $otp", OtpClipboardHelper.isValidOtp(otp))
        }
    }

    @Test
    fun rejectsMalformedOrOutOfRangeValues() {
        listOf(
            null,
            "",
            "12",
            "123",
            "12-34",
            "123-4567",
            "1234-5678",
            "123--456",
            "123 456",
            "1234567890123",
            "123-45!",
        ).forEach { invalid ->
            assertFalse("Expected invalid OTP: $invalid", OtpClipboardHelper.isValidOtp(invalid))
        }
    }
}
