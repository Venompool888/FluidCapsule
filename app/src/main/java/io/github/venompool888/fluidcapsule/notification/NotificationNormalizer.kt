package io.github.venompool888.fluidcapsule.notification

import android.app.Notification
import android.os.Build
import android.os.Parcelable
import android.service.notification.StatusBarNotification

object NotificationNormalizer {
    fun normalize(sbn: StatusBarNotification): NormalizedNotification {
        val notification = sbn.notification
        val extras = notification.extras
        val parts = linkedSetOf<String>()

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val regularText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val infoText = extras.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString()?.trim().orEmpty()
        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.map { it.toString().trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

        val hasProgressExtra = extras.containsKey(Notification.EXTRA_PROGRESS) ||
            extras.containsKey(Notification.EXTRA_PROGRESS_MAX) ||
            extras.containsKey(Notification.EXTRA_PROGRESS_INDETERMINATE)
        val rawProgress = extras.getInt(Notification.EXTRA_PROGRESS, 0)
        val rawProgressMax = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val rawIndeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        val hasProgress = hasProgressExtra && (rawProgressMax > 0 || rawIndeterminate)

        add(parts, title)
        add(parts, regularText)
        add(parts, bigText)
        textLines.forEach { add(parts, it) }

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
        val messages = messageObjects.mapNotNull {
            it.text?.toString()?.trim()?.takeIf(String::isNotEmpty)
        }
        messages.forEach { add(parts, it) }
        val senderIcon = if (Build.VERSION.SDK_INT >= 28) {
            // Do not borrow an older sender’s avatar when the latest sender has none.
            messageObjects.lastOrNull()?.senderPerson?.icon
        } else {
            null
        }

        val primaryText = messages.lastOrNull()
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
            progress = rawProgress,
            progressMax = rawProgressMax,
            progressIndeterminate = rawIndeterminate,
            hasProgress = hasProgress,
            category = notification.category.orEmpty(),
        )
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
