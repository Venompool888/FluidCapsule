package io.github.venompool888.fluidcapsule.integration

import io.github.venompool888.fluidcapsule.core.CapsuleAction
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.core.CapsulePrivacy
import io.github.venompool888.fluidcapsule.settings.AppRule
import org.junit.Assert.assertEquals
import org.junit.Test

class KnownNotificationAdapterTest {
    @Test
    fun applyAppRulePreservesStageSpecificTtlUnlessExplicitlyOverridden() {
        val now = 100_000L
        val terminalEvent = CapsuleEvent(
            sourcePackage = NotificationStageClassifier.MEITUAN_PACKAGE,
            eventId = "meituan-done",
            kind = CapsuleKind.CUSTOM,
            title = "美团",
            shortText = "已送达",
            body = "您的外卖已送达，祝您用餐愉快！",
            expandedBody = "第一行\n第二行详情很长的内容",
            action = CapsuleAction.None,
            privacy = CapsulePrivacy.SHOW_FULL,
            createdAtMillis = now,
            expiresAtMillis = now + 60_000L, // 60s terminal TTL
            dedupeKey = "meituan-done",
        )
        val activeDelivery = terminalEvent.copy(
            eventId = "meituan-active",
            expiresAtMillis = now + 20 * 60_000L, // 20m active delivery TTL
        )

        val defaultRule = AppRule(ttlMinutes = 0, priority = 1, maxBodyChars = 8)
        val preservedTerminal = KnownNotificationAdapter.applyAppRule(terminalEvent, defaultRule, now)
        assertEquals(now + 60_000L, preservedTerminal.expiresAtMillis)
        assertEquals("您的外卖已送达，", preservedTerminal.body)
        assertEquals(1, preservedTerminal.priorityAdjustment)

        val preservedActive = KnownNotificationAdapter.applyAppRule(activeDelivery, defaultRule, now)
        assertEquals(now + 20 * 60_000L, preservedActive.expiresAtMillis)

        // Explicit per-app ttlMinutes > 0 overrides stage-specific TTL.
        val overrideRule = AppRule(ttlMinutes = 12, priority = -1, maxBodyChars = 220)
        val overridden = KnownNotificationAdapter.applyAppRule(terminalEvent, overrideRule, now)
        assertEquals(now + 12 * 60_000L, overridden.expiresAtMillis)
        assertEquals(-1, overridden.priorityAdjustment)
    }
}
