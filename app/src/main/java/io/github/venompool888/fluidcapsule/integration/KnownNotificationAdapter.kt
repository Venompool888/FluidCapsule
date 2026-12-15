package io.github.venompool888.fluidcapsule.integration

import android.content.Context
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.core.CapsuleAction
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.core.CapsulePrivacy
import io.github.venompool888.fluidcapsule.notification.MessageDisplayFormatter
import io.github.venompool888.fluidcapsule.notification.NormalizedNotification
import io.github.venompool888.fluidcapsule.settings.AppLocaleBucket
import io.github.venompool888.fluidcapsule.settings.AppRule
import io.github.venompool888.fluidcapsule.settings.activeLocale
import io.github.venompool888.fluidcapsule.settings.appLocaleBucket

object KnownNotificationAdapter {
    fun adapt(
        context: Context,
        notification: NormalizedNotification,
        showContent: Boolean,
        now: Long,
    ): KnownNotificationDecision? {
        val locale = context.activeLocale()
        if (notification.packageName == SpeedtestTextParser.SPEEDTEST_PACKAGE) {
            return adaptCompletedSpeedtest(notification, showContent, now, locale)
        }
        val stage = NotificationStageClassifier.classify(
            notification.packageName,
            notification.combinedText,
            locale,
        ) ?: return null
        if (stage.suppress) return KnownNotificationDecision.Suppress

        val appLabel = runCatching {
            context.packageManager.getApplicationLabel(
                context.packageManager.getApplicationInfo(notification.packageName, 0),
            ).toString()
        }.getOrDefault(notification.packageName)
        val ttl = when {
            stage.terminal -> 60_000L
            notification.packageName == NotificationStageClassifier.LOCALSEND_PACKAGE -> 5 * 60_000L
            else -> 20 * 60_000L
        }
        val title = when (notification.packageName) {
            NotificationStageClassifier.LOCALSEND_PACKAGE -> "LocalSend"
            NotificationStageClassifier.MEITUAN_PACKAGE -> context.getString(R.string.known_meituan_title)
            else -> appLabel
        }
        val rawBody = notification.primaryText.trim()
            .ifEmpty { notification.combinedText.lineSequence().firstOrNull().orEmpty() }
            .ifEmpty { stage.label }
        val body = MessageDisplayFormatter.singleLineBody(rawBody, 220).ifEmpty { stage.label }
        val expandedBody = MessageDisplayFormatter.multilineExpandedBody(rawBody, 220)

        return KnownNotificationDecision.Publish(
            CapsuleEvent(
                sourcePackage = notification.packageName,
                sourceLabel = appLabel,
                sourceSmallIcon = notification.smallIcon,
                sourceLargeIcon = notification.preferredLargeIcon,
                eventId = notification.notificationKey,
                kind = CapsuleKind.CUSTOM,
                title = title,
                shortText = MessageDisplayFormatter.compactChipText(stage.label),
                body = body,
                action = notification.contentIntent?.let(CapsuleAction::OpenOriginal) ?: CapsuleAction.None,
                privacy = if (showContent) CapsulePrivacy.SHOW_FULL else CapsulePrivacy.HIDE_SENSITIVE,
                createdAtMillis = now,
                expiresAtMillis = now + ttl,
                dedupeKey = notification.notificationKey,
                progress = stage.progress,
                progressIndeterminate = stage.indeterminate,
                accentColor = notification.accentColor,
                expandedBody = expandedBody,
                sourcePostedAtMillis = notification.postedAtMillis,
            ),
        )
    }

    internal fun applyAppRule(
        event: CapsuleEvent,
        appRule: AppRule,
        nowMillis: Long,
    ): CapsuleEvent {
        // Preserve KnownNotificationAdapter's stage-specific TTL (e.g. 60s terminal, 20m active)
        // unless the user explicitly configured a per-app ttlMinutes override (> 0).
        val resolvedExpiresAt = if (appRule.ttlMinutes > 0) {
            nowMillis + appRule.ttlMinutes * 60_000L
        } else {
            event.expiresAtMillis
        }
        return event.copy(
            expiresAtMillis = resolvedExpiresAt,
            body = event.body.take(appRule.maxBodyChars),
            expandedBody = event.expandedBody?.take(appRule.maxBodyChars),
            priorityAdjustment = appRule.priority,
        )
    }

    private fun adaptCompletedSpeedtest(
        notification: NormalizedNotification,
        showContent: Boolean,
        now: Long,
        locale: java.util.Locale,
    ): KnownNotificationDecision? {
        val snapshot = SpeedtestTextParser.parse(notification.combinedText.lines()) ?: return null
        if (snapshot.downloadMbps == null && snapshot.uploadMbps == null) return null
        val fallbackTitle = when (locale.appLocaleBucket()) {
            AppLocaleBucket.ZH -> "测速完成"
            AppLocaleBucket.RU -> "Тест завершён"
            AppLocaleBucket.EN -> "Test Complete"
        }
        return KnownNotificationDecision.Publish(
            CapsuleEvent(
                sourcePackage = notification.packageName,
                sourceLabel = "Speedtest",
                sourceSmallIcon = notification.smallIcon,
                sourceLargeIcon = notification.largeIcon,
                eventId = notification.notificationKey,
                kind = CapsuleKind.NOTIFICATION,
                title = notification.title.ifBlank { fallbackTitle },
                shortText = MessageDisplayFormatter.compactChipText(snapshot.completedNotificationShortText(locale)),
                body = snapshot.completedNotificationBody(locale),
                action = notification.contentIntent?.let(CapsuleAction::OpenOriginal) ?: CapsuleAction.None,
                privacy = if (showContent) CapsulePrivacy.SHOW_FULL else CapsulePrivacy.HIDE_SENSITIVE,
                createdAtMillis = now,
                expiresAtMillis = now + 5 * 60_000L,
                dedupeKey = notification.notificationKey,
                accentColor = notification.accentColor,
                sourcePostedAtMillis = notification.postedAtMillis,
            ),
        )
    }
}

sealed interface KnownNotificationDecision {
    data class Publish(val event: CapsuleEvent) : KnownNotificationDecision
    data object Suppress : KnownNotificationDecision
}
