package io.github.venompool888.fluidcapsule.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MessageDisplayFormatterTest {
    @Test
    fun showsAllMessagesFromOneMessagingStyleNotificationInOrder() {
        assertEquals(
            "Literally us · 🥹 🥹 🥹 🥹 🥹 🥹",
            format(
                messageTexts = listOf(
                    "Literally us",
                    "🥹 🥹 🥹 🥹 🥹 🥹",
                ),
                primaryText = "🥹 🥹 🥹 🥹 🥹 🥹",
            ),
        )
    }

    @Test
    fun keepsRepeatedMessagesBecauseTheyRepresentSeparateIncomingMessages() {
        assertEquals(
            "hello · hello",
            format(messageTexts = listOf("hello", "hello"), primaryText = "hello"),
        )
    }

    @Test
    fun fallsBackToPrimaryTextForNonMessagingNotifications() {
        assertEquals(
            "Download complete",
            format(messageTexts = emptyList(), primaryText = "Download complete"),
        )
    }

    @Test
    fun producesSingleLineBodyAndNewlineExpandedBodyForMultipleMessages() {
        val display = MessageDisplayFormatter.formatDisplay(
            messageTexts = listOf("第一条消息", "第二条消息", "第三条消息"),
            primaryText = "第三条消息",
            combinedText = "微信\n张三\n第三条消息",
            appLabel = "微信",
            displayTitle = "张三",
            maxChars = 220,
        )
        assertEquals("第一条消息 · 第二条消息 · 第三条消息", display.body)
        assertEquals("第一条消息\n第二条消息\n第三条消息", display.expandedBody)
    }

    @Test
    fun collapsesMultilinePrimaryTextForCollapsedBodyAndPreservesLinesForExpandedBody() {
        val display = MessageDisplayFormatter.formatDisplay(
            messageTexts = emptyList(),
            primaryText = "第一行摘要\n第二行详情",
            combinedText = "App\nTitle\n第一行摘要\n第二行详情",
            appLabel = "App",
            displayTitle = "Title",
            maxChars = 220,
        )
        assertEquals("第一行摘要 第二行详情", display.body)
        assertEquals("第一行摘要\n第二行详情", display.expandedBody)
    }

    @Test
    fun leavesExpandedBodyNullForSingleLineShortMessage() {
        val display = MessageDisplayFormatter.formatDisplay(
            messageTexts = emptyList(),
            primaryText = "晚上一起吃饭吗",
            combinedText = "微信\nElva\n晚上一起吃饭吗",
            appLabel = "微信",
            displayTitle = "Elva",
            maxChars = 220,
        )
        assertEquals("晚上一起吃饭吗", display.body)
        assertNull(display.expandedBody)
    }

    @Test
    fun compactChipTextTrimsCollapsesAndLimitsToSevenChars() {
        assertEquals("1234567", MessageDisplayFormatter.compactChipText("  1234567890  "))
        assertEquals("Line1 L", MessageDisplayFormatter.compactChipText("Line1\nLine2"))
        assertEquals("Elva", MessageDisplayFormatter.compactChipText("Elva"))
        // Must never split a UTF-16 surrogate pair at the 7-char boundary.
        val emojiChip = MessageDisplayFormatter.compactChipText("abcde\uD83D\uDE00\uD83D\uDE00")
        assertEquals("abcde\uD83D\uDE00", emojiChip)
        val cutAtSurrogate = MessageDisplayFormatter.compactChipText("abcdef\uD83D\uDE00")
        assertEquals("abcdef", cutAtSurrogate)
    }

    private fun format(messageTexts: List<String>, primaryText: String): String =
        MessageDisplayFormatter.format(
            messageTexts = messageTexts,
            primaryText = primaryText,
            combinedText = "WhatsApp\nElva\n$primaryText",
            appLabel = "WhatsApp",
            displayTitle = "Elva",
            maxChars = 220,
        )
}
