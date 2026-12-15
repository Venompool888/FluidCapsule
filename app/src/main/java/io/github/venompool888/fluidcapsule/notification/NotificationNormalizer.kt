package io.github.venompool888.fluidcapsule.notification

import android.app.Notification
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.service.notification.StatusBarNotification

object NotificationNormalizer {
    private const val EXTRA_PROGRESS_SEGMENTS = "android.progressSegments"
    private const val KEY_SEGMENT_LENGTH = "length"
    private const val DEFAULT_PROGRESS_STYLE_MAX = 100
    private val PROGRESS_STYLE_TEMPLATES = setOf(
        "android.app.Notification\$ProgressStyle",
        "androidx.core.app.NotificationCompat\$ProgressStyle",
    )

    internal data class ProgressSpec(
        val progress: Int,
        val progressMax: Int,
        val progressIndeterminate: Boolean,
        val hasProgress: Boolean,
    )

    internal data class MessagingContent(
        val title: String,
        val messageTexts: List<String>,
        val latestMessageText: String?,
    )

    fun normalize(sbn: StatusBarNotification): NormalizedNotification {
        val notification = sbn.notification
        val extras = notification.extras
        val parts = linkedSetOf<String>()

        val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
            ?.toString()
            ?.trim()
            .orEmpty()
        val isGroupConversation = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)
        val regularText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val infoText = extras.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString()?.trim().orEmpty()
        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.map { it.toString().trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

        val segmentLengths = extractProgressSegmentLengths(extras)
        val progressSpec = resolveProgressSpec(
            hasProgressKey = extras.containsKey(Notification.EXTRA_PROGRESS),
            hasProgressMaxKey = extras.containsKey(Notification.EXTRA_PROGRESS_MAX),
            hasIndeterminateKey = extras.containsKey(Notification.EXTRA_PROGRESS_INDETERMINATE),
            rawProgress = extras.getInt(Notification.EXTRA_PROGRESS, 0),
            rawProgressMax = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0),
            rawIndeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false),
            template = extras.getString(Notification.EXTRA_TEMPLATE).orEmpty(),
            segmentLengths = segmentLengths,
        )

        val messageBundles = if (Build.VERSION.SDK_INT >= 33) {
            extras.getParcelableArray(Notification.EXTRA_MESSAGES, Parcelable::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        }
        val messageObjects = if (messageBundles != null) {
            @Suppress("DEPRECATION")
            Notification.MessagingStyle.Message
                .getMessagesFromBundleArray(messageBundles as Array<Parcelable>)
        } else {
            emptyList()
        }
        val rawMessagePairs = messageObjects.mapNotNull { message ->
            val text = message.text?.toString()?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
            val senderName = if (Build.VERSION.SDK_INT >= 28) {
                message.senderPerson?.name?.toString()?.trim()?.takeIf(String::isNotEmpty)
            } else {
                null
            }
            senderName to text
        }
        val messaging = formatMessagingContent(
            title = rawTitle,
            conversationTitle = conversationTitle,
            isGroupConversation = isGroupConversation,
            messages = rawMessagePairs,
        )
        val title = messaging.title
        val messages = messaging.messageTexts

        add(parts, title)
        if (rawTitle.isNotEmpty() && !rawTitle.equals(title, ignoreCase = true)) {
            add(parts, rawTitle)
        }
        add(parts, regularText)
        add(parts, bigText)
        textLines.forEach { add(parts, it) }
        messages.forEach { add(parts, it) }

        val senderIcon = if (Build.VERSION.SDK_INT >= 28) {
            // Do not borrow an older sender’s avatar when the latest sender has none.
            messageObjects.lastOrNull()?.senderPerson?.icon
        } else {
            null
        }

        val primaryText = messaging.latestMessageText
            ?: bigText.takeIf { it.isNotEmpty() }
            ?: textLines.lastOrNull()
            ?: regularText

        return NormalizedNotification(
            packageName = sbn.packageName,
            notificationKey = sbn.key,
            title = title,
            primaryText = primaryText,
            messageTexts = messages,
            combinedText = parts.joinToString("\n"),
            postedAtMillis = sbn.postTime,
            contentIntent = notification.contentIntent,
            smallIcon = notification.smallIcon,
            largeIcon = notification.getLargeIcon(),
            senderIcon = senderIcon,
            actions = notification.actions?.toList().orEmpty(),
            isGroupSummary = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            isOngoing = sbn.isOngoing,
            channelId = notification.channelId.orEmpty(),
            accentColor = extractAccentColor(notification.color),
            subText = subText,
            infoText = infoText,
            progress = progressSpec.progress,
            progressMax = progressSpec.progressMax,
            progressIndeterminate = progressSpec.progressIndeterminate,
            hasProgress = progressSpec.hasProgress,
            category = notification.category.orEmpty(),
        )
    }

    internal fun buildParseText(title: String, primaryText: String): String {
        val cleanTitle = title.trim()
        val cleanPrimary = primaryText.trim()
        return when {
            cleanTitle.isEmpty() -> cleanPrimary
            cleanPrimary.isEmpty() -> cleanTitle
            cleanPrimary.equals(cleanTitle, ignoreCase = true) -> cleanPrimary
            else -> "$cleanTitle\n$cleanPrimary"
        }
    }

    internal fun formatMessagingContent(
        title: String,
        conversationTitle: String,
        isGroupConversation: Boolean,
        messages: List<Pair<String?, String>>,
    ): MessagingContent {
        val cleanTitle = title.trim()
        val cleanConversationTitle = conversationTitle.trim()
        val cleanMessages = messages.mapNotNull { (sender, text) ->
            val trimmedText = text.trim()
            if (trimmedText.isEmpty()) null else sender?.trim()?.takeIf(String::isNotEmpty) to trimmedText
        }
        val resolvedTitle = when {
            cleanConversationTitle.isNotEmpty() -> cleanConversationTitle
            cleanTitle.isNotEmpty() -> cleanTitle
            else -> cleanMessages.lastOrNull()?.first.orEmpty()
        }
        val distinctSenders = cleanMessages.mapNotNull { it.first }.distinct()
        val isGroup = isGroupConversation || distinctSenders.size > 1
        val formattedMessages = cleanMessages.map { (sender, text) ->
            val shouldPrefixSender = sender != null &&
                (isGroup || !sender.equals(resolvedTitle, ignoreCase = true)) &&
                !text.startsWith("$sender:") &&
                !text.startsWith("$sender：")
            if (shouldPrefixSender) "$sender: $text" else text
        }
        return MessagingContent(
            title = resolvedTitle,
            messageTexts = formattedMessages,
            latestMessageText = formattedMessages.lastOrNull(),
        )
    }

    internal fun resolveProgressSpec(
        hasProgressKey: Boolean,
        hasProgressMaxKey: Boolean,
        hasIndeterminateKey: Boolean,
        rawProgress: Int,
        rawProgressMax: Int,
        rawIndeterminate: Boolean,
        template: String = "",
        segmentLengths: List<Int> = emptyList(),
    ): ProgressSpec {
        val isProgressStyle = template in PROGRESS_STYLE_TEMPLATES
        val segmentSum = segmentLengths
            .asSequence()
            .filter { it > 0 }
            .fold(0L) { acc, length -> (acc + length.toLong()).coerceAtMost(Int.MAX_VALUE.toLong()) }
            .toInt()
        val effectiveMax = when {
            rawProgressMax > 0 -> rawProgressMax
            segmentSum > 0 -> segmentSum
            isProgressStyle && hasProgressKey && !rawIndeterminate -> DEFAULT_PROGRESS_STYLE_MAX
            else -> 0
        }
        val hasProgressExtra = hasProgressKey ||
            hasProgressMaxKey ||
            hasIndeterminateKey ||
            segmentSum > 0 ||
            isProgressStyle
        val hasProgress = hasProgressExtra && (effectiveMax > 0 || rawIndeterminate)
        return ProgressSpec(
            progress = rawProgress,
            progressMax = effectiveMax,
            progressIndeterminate = rawIndeterminate,
            hasProgress = hasProgress,
        )
    }

    private fun extractProgressSegmentLengths(extras: Bundle): List<Int> {
        val bundles = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                extras.getParcelableArrayList(EXTRA_PROGRESS_SEGMENTS, Bundle::class.java)
            } else {
                @Suppress("DEPRECATION")
                extras.getParcelableArrayList<Bundle>(EXTRA_PROGRESS_SEGMENTS)
            }
        }.getOrNull().orEmpty()
        if (bundles.isEmpty()) return emptyList()
        return bundles.mapNotNull { bundle ->
            val length = bundle.getInt(KEY_SEGMENT_LENGTH, 0)
            length.takeIf { it > 0 }
        }
    }

    internal fun extractAccentColor(color: Int): Int =
        if (color != Notification.COLOR_DEFAULT && color != 0) {
            color or OPAQUE_ALPHA_MASK
        } else {
            Notification.COLOR_DEFAULT
        }

    private const val OPAQUE_ALPHA_MASK: Int = 0xFF000000.toInt()

    private fun add(parts: MutableSet<String>, value: CharSequence?) {
        val normalized = value?.toString()?.trim().orEmpty()
        if (normalized.isNotEmpty()) parts += normalized
    }
}
