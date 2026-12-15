package io.github.venompool888.fluidcapsule.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationNormalizerTest {
    @Test
    fun preservesGroupSenderNamesAndConversationTitleWithoutDuplicatingOneToOneSender() {
        val group = NotificationNormalizer.formatMessagingContent(
            title = "Family Group: Alice",
            conversationTitle = "Family Group",
            isGroupConversation = true,
            messages = listOf(
                "Alice" to "On my way",
                "Bob" to "See you at 7",
            ),
        )
        assertEquals("Family Group", group.title)
        assertEquals(listOf("Alice: On my way", "Bob: See you at 7"), group.messageTexts)
        assertEquals("Bob: See you at 7", group.latestMessageText)

        // Does not double-prefix if the app already included "Sender: ".
        val alreadyPrefixed = NotificationNormalizer.formatMessagingContent(
            title = "Team",
            conversationTitle = "Team",
            isGroupConversation = true,
            messages = listOf("Alice" to "Alice: Shipped!"),
        )
        assertEquals(listOf("Alice: Shipped!"), alreadyPrefixed.messageTexts)

        // 1:1 conversation where sender matches title does not add redundant prefix.
        val direct = NotificationNormalizer.formatMessagingContent(
            title = "Elva",
            conversationTitle = "",
            isGroupConversation = false,
            messages = listOf("Elva" to "Literally us", "Elva" to "See you soon"),
        )
        assertEquals("Elva", direct.title)
        assertEquals(listOf("Literally us", "See you soon"), direct.messageTexts)
        assertEquals("See you soon", direct.latestMessageText)
    }

    @Test
    fun recognizesAndroid16ProgressStyleSegmentsWhenExtraProgressMaxIsAbsent() {
        val segmented = NotificationNormalizer.resolveProgressSpec(
            hasProgressKey = true,
            hasProgressMaxKey = false,
            hasIndeterminateKey = false,
            rawProgress = 45,
            rawProgressMax = 0,
            rawIndeterminate = false,
            template = "android.app.Notification\$ProgressStyle",
            segmentLengths = listOf(40, 60),
        )
        assertTrue(segmented.hasProgress)
        assertEquals(45, segmented.progress)
        assertEquals(100, segmented.progressMax)
        assertFalse(segmented.progressIndeterminate)

        // ProgressStyle with no segments falls back to Android 16's default max of 100.
        val defaultMaxProgressStyle = NotificationNormalizer.resolveProgressSpec(
            hasProgressKey = true,
            hasProgressMaxKey = false,
            hasIndeterminateKey = false,
            rawProgress = 72,
            rawProgressMax = 0,
            rawIndeterminate = false,
            template = "android.app.Notification\$ProgressStyle",
            segmentLengths = emptyList(),
        )
        assertTrue(defaultMaxProgressStyle.hasProgress)
        assertEquals(72, defaultMaxProgressStyle.progress)
        assertEquals(100, defaultMaxProgressStyle.progressMax)

        // Classic progress notification still uses EXTRA_PROGRESS_MAX when present.
        val classic = NotificationNormalizer.resolveProgressSpec(
            hasProgressKey = true,
            hasProgressMaxKey = true,
            hasIndeterminateKey = false,
            rawProgress = 500,
            rawProgressMax = 1000,
            rawIndeterminate = false,
        )
        assertTrue(classic.hasProgress)
        assertEquals(1000, classic.progressMax)

        // Ordinary notification with no progress extras or segments reports hasProgress = false.
        val plain = NotificationNormalizer.resolveProgressSpec(
            hasProgressKey = false,
            hasProgressMaxKey = false,
            hasIndeterminateKey = false,
            rawProgress = 0,
            rawProgressMax = 0,
            rawIndeterminate = false,
        )
        assertFalse(plain.hasProgress)
        assertEquals(0, plain.progressMax)
    }

    @Test
    fun buildParseTextCombinesTitleAndPrimaryTextWithoutDuplicatingIdenticalText() {
        assertEquals("验证码\n849201", NotificationNormalizer.buildParseText("验证码", "849201"))
        assertEquals("482913", NotificationNormalizer.buildParseText("", "482913"))
        assertEquals("Your code is 482913", NotificationNormalizer.buildParseText("Your code is 482913", ""))
        assertEquals("482913", NotificationNormalizer.buildParseText("482913", "482913"))
    }
}
