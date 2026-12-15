package io.github.venompool888.fluidcapsule.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppRuleTest {
    @Test fun includeAndExcludeKeywordsAreApplied() {
        val rule = AppRule(includeKeywords = "验证码, login", excludeKeywords = "广告")
        assertTrue(rule.matches("你的登录验证码是 482913").matches)
        assertFalse(rule.matches("普通邮件").matches)
        assertFalse(rule.matches("验证码广告").matches)
    }

    @Test fun parseRuleClampsBoundsAndRecoversFromMalformedJson() {
        assertEquals(AppRule(), AppRuleStore.parseRule(null))
        assertEquals(AppRule(), AppRuleStore.parseRule("not-json"))

        val parsed = AppRuleStore.parseRule(
            """{"ttlMinutes":99,"priority":5,"contentMode":"SHOW","maxBodyChars":999,"includeKeywords":"otp","excludeKeywords":"ad","recordHistory":false}""",
        )
        assertEquals(30, parsed.ttlMinutes)
        assertEquals(1, parsed.priority)
        assertEquals(AppRule.CONTENT_SHOW, parsed.contentMode)
        assertEquals(500, parsed.maxBodyChars)
        assertEquals("otp", parsed.includeKeywords)
        assertEquals("ad", parsed.excludeKeywords)
        assertFalse(parsed.recordHistory)

        val unknownMode = AppRuleStore.parseRule("""{"ttlMinutes":0,"priority":-9,"contentMode":"weird","maxBodyChars":5}""")
        assertEquals(0, unknownMode.ttlMinutes)
        assertEquals(-1, unknownMode.priority)
        assertEquals(AppRule.CONTENT_INHERIT, unknownMode.contentMode)
        assertEquals(20, unknownMode.maxBodyChars)
    }
}
