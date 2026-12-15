package io.github.venompool888.fluidcapsule.sync

import android.content.Context
import android.graphics.drawable.Icon
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.core.CapsuleAction
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.core.CapsulePrivacy
import io.github.venompool888.fluidcapsule.history.NotificationHistoryStore
import io.github.venompool888.fluidcapsule.notification.MessageDisplayFormatter
import io.github.venompool888.fluidcapsule.notification.NormalizedNotification
import io.github.venompool888.fluidcapsule.parser.OtpParseResult
import io.github.venompool888.fluidcapsule.parser.OtpParser
import io.github.venompool888.fluidcapsule.parser.OtpPresentationFormatter
import io.github.venompool888.fluidcapsule.publisher.PublisherRouter
import io.github.venompool888.fluidcapsule.rules.RulePack
import io.github.venompool888.fluidcapsule.rules.RuleRuntime
import io.github.venompool888.fluidcapsule.settings.AppLocaleBucket
import io.github.venompool888.fluidcapsule.settings.AppRule
import io.github.venompool888.fluidcapsule.settings.AppRuleStore
import io.github.venompool888.fluidcapsule.settings.NotificationWhitelist
import io.github.venompool888.fluidcapsule.settings.UserSettings
import io.github.venompool888.fluidcapsule.settings.activeLocale
import io.github.venompool888.fluidcapsule.settings.appLocaleBucket
import org.json.JSONObject
import java.util.Locale

data class SyncedSmsDisplay(
    val packageName: String,
    val sourceName: String,
    val now: Long,
    val showOtpDirectly: Boolean,
    val otpTtlOverride: Int = 0,
    val plainTtlMinutes: Int = 5,
    val priority: Int = 0,
    val showContent: Boolean = true,
    val sourceSmallIcon: Icon? = null,
    val locale: Locale = Locale.ENGLISH,
    val appRule: AppRule = AppRule(),
    val otpOnly: Boolean = false,
)

internal sealed interface SyncedSmsDecision {
    data object Ignore : SyncedSmsDecision
    data class Filtered(
        val notificationKey: String,
        val sourceLabel: String,
        val address: String,
        val body: String,
        val postedAtMillis: Long,
        val decision: String,
        val detail: String,
    ) : SyncedSmsDecision

    data class Publish(
        val event: CapsuleEvent,
        val address: String,
        val body: String,
        val postedAtMillis: Long,
        val decisionDetail: String,
    ) : SyncedSmsDecision
}

object SyncedSmsPublisher {
    const val MAX_OTP_AGE_MILLIS = 15 * 60_000L
    const val MAX_FUTURE_SKEW_MILLIS = 5 * 60_000L
    private const val MAX_LINE_NUMBER_CHARS = 64

    fun publish(context: Context, eventId: String, sourceName: String, payload: JSONObject): Boolean {
        val appRule = AppRuleStore.get(context, context.packageName)
        val otpOnly = NotificationWhitelist.isOtpOnly(context, context.packageName)
        val display = SyncedSmsDisplay(
            packageName = context.packageName,
            sourceName = sourceName,
            now = System.currentTimeMillis(),
            showOtpDirectly = UserSettings.showOtpDirectly(context),
            otpTtlOverride = appRule.ttlMinutes,
            plainTtlMinutes = AppRuleStore.effectiveTtlMinutes(context, context.packageName),
            priority = appRule.priority,
            showContent = AppRuleStore.showContent(context, context.packageName),
            sourceSmallIcon = Icon.createWithResource(context, R.drawable.ic_message),
            locale = context.activeLocale(),
            appRule = appRule,
            otpOnly = otpOnly,
        )
        val decision = evaluate(eventId, payload, RuleRuntime.current(context), display)
        val shouldRecordHistory =
            UserSettings.notificationHistoryEnabled(context) && appRule.recordHistory
        return when (decision) {
            SyncedSmsDecision.Ignore -> false
            is SyncedSmsDecision.Filtered -> {
                if (shouldRecordHistory) {
                    recordHistorySafe(
                        context = context,
                        notificationKey = decision.notificationKey,
                        sourceLabel = decision.sourceLabel,
                        address = decision.address,
                        body = decision.body,
                        postedAtMillis = decision.postedAtMillis,
                        decision = decision.decision,
                        detail = decision.detail,
                    )
                }
                false
            }
            is SyncedSmsDecision.Publish -> {
                if (shouldRecordHistory) {
                    recordHistorySafe(
                        context = context,
                        notificationKey = decision.event.eventId,
                        sourceLabel = decision.event.sourceLabel.orEmpty(),
                        address = decision.address,
                        body = decision.body,
                        postedAtMillis = decision.postedAtMillis,
                        decision = "PUBLISHED",
                        detail = decision.decisionDetail,
                    )
                }
                PublisherRouter.publish(context, decision.event)
                true
            }
        }
    }

    /** No Android services are accessed here; sent SMS and commands never produce events. */
    fun capsule(eventId: String, payload: JSONObject, rules: RulePack, display: SyncedSmsDisplay): CapsuleEvent? =
        (evaluate(eventId, payload, rules, display) as? SyncedSmsDecision.Publish)?.event

    internal fun evaluate(
        eventId: String,
        payload: JSONObject,
        rules: RulePack,
        display: SyncedSmsDisplay,
    ): SyncedSmsDecision {
        if (payload.optString("kind") != "sms" || payload.optInt("type") != 1) {
            return SyncedSmsDecision.Ignore
        }
        val address = payload.getString("address").trim()
        val body = payload.getString("body").trim()
        val bucket = display.locale.appLocaleBucket()
        require(address.isNotEmpty() && address.length <= 512 && body.length <= 60_000) {
            when (bucket) {
                AppLocaleBucket.ZH -> "同步短信内容无效"
                AppLocaleBucket.RU -> "Некорректное содержимое синхронизированного SMS"
                AppLocaleBucket.EN -> "Invalid synced SMS content"
            }
        }
        val sourceLabel = formatSourceLabel(display.sourceName, payload, bucket)
        val notificationKey = "sync:$eventId"
        val rawTimestamp = payload.optLong("timestamp", 0L)
        val postedAtMillis = if (rawTimestamp > 0L && rawTimestamp <= display.now + MAX_FUTURE_SKEW_MILLIS) {
            rawTimestamp
        } else {
            display.now
        }

        // 1. Apply per-app include/exclude keyword rules across sender and body.
        val ruleMatch = display.appRule.matches("$address\n$body", display.locale)
        if (!ruleMatch.matches) {
            return SyncedSmsDecision.Filtered(
                notificationKey = notificationKey,
                sourceLabel = sourceLabel,
                address = address,
                body = body,
                postedAtMillis = postedAtMillis,
                decision = "FILTERED",
                detail = ruleMatch.detail,
            )
        }

        val otp = OtpParser.parse(body, rules) as? OtpParseResult.Success

        // 2. Reject stale or future-skewed OTP replays (> 15 min old).
        if (otp != null && rawTimestamp > 0L) {
            val ageMillis = display.now - rawTimestamp
            if (ageMillis > MAX_OTP_AGE_MILLIS || rawTimestamp - display.now > MAX_FUTURE_SKEW_MILLIS) {
                val detail = when (bucket) {
                    AppLocaleBucket.ZH -> "已抑制过期验证码短信重放"
                    AppLocaleBucket.RU -> "Устаревший код подтверждения отклонён"
                    AppLocaleBucket.EN -> "Suppressed stale OTP replay"
                }
                return SyncedSmsDecision.Filtered(
                    notificationKey = notificationKey,
                    sourceLabel = sourceLabel,
                    address = address,
                    body = body,
                    postedAtMillis = postedAtMillis,
                    decision = "SKIPPED",
                    detail = detail,
                )
            }
        }

        // 3. Honor otpOnly setting for synced SMS.
        if (display.otpOnly && otp == null) {
            val detail = when (bucket) {
                AppLocaleBucket.ZH -> "已启用仅验证码模式，忽略普通短信"
                AppLocaleBucket.RU -> "Включён режим только кодов подтверждения"
                AppLocaleBucket.EN -> "OTP-only mode enabled; ordinary SMS skipped"
            }
            return SyncedSmsDecision.Filtered(
                notificationKey = notificationKey,
                sourceLabel = sourceLabel,
                address = address,
                body = body,
                postedAtMillis = postedAtMillis,
                decision = "FILTERED",
                detail = detail,
            )
        }

        val ttl = if (otp != null) {
            display.otpTtlOverride.takeIf { it > 0 } ?: otp.validForMinutes?.coerceIn(1, 30) ?: 5
        } else {
            display.plainTtlMinutes.takeIf { it > 0 } ?: 5
        }
        val maxBodyChars = display.appRule.maxBodyChars.coerceIn(20, 500)
        val singleLineBody = MessageDisplayFormatter.singleLineBody(body, maxBodyChars)
        val expandedBody = if (otp == null) {
            MessageDisplayFormatter.multilineExpandedBody(body, maxBodyChars)
        } else {
            null
        }
        val event = CapsuleEvent(
            sourcePackage = display.packageName,
            sourceLabel = sourceLabel,
            sourceSmallIcon = display.sourceSmallIcon,
            eventId = notificationKey,
            kind = if (otp != null) CapsuleKind.OTP else CapsuleKind.NOTIFICATION,
            title = if (otp != null) OtpPresentationFormatter.format(sourceLabel, address, display.locale).title else address,
            // The status-bar chip shows the body only when content may be shown; otherwise the
            // sender, like whitelisted app notifications, which put their title there.
            shortText = otp?.code ?: MessageDisplayFormatter.compactChipText(
                if (display.showContent) singleLineBody else address,
            ),
            body = if (otp != null) {
                when (bucket) {
                    AppLocaleBucket.ZH -> otp.validForMinutes?.let { "$it 分钟内有效 · 点击复制" } ?: "点击复制"
                    AppLocaleBucket.RU -> otp.validForMinutes?.let { "Действует $it мин · Нажмите" } ?: "Нажмите"
                    AppLocaleBucket.EN -> otp.validForMinutes?.let { "Valid $it min · Tap to copy" } ?: "Tap to copy"
                }
            } else {
                singleLineBody
            },
            action = otp?.let { CapsuleAction.CopySensitiveText(it.code) } ?: CapsuleAction.None,
            // Same privacy as notifications from whitelisted apps: OTPs follow "show code directly",
            // other SMS follow the content setting.
            privacy = when {
                otp != null -> if (display.showOtpDirectly) CapsulePrivacy.SHOW_FULL else CapsulePrivacy.HIDE_SENSITIVE
                display.showContent -> CapsulePrivacy.SHOW_FULL
                else -> CapsulePrivacy.HIDE_SENSITIVE
            },
            createdAtMillis = display.now,
            expiresAtMillis = display.now + ttl * 60_000L,
            dedupeKey = otp?.let { "sms-otp:${it.code}" } ?: notificationKey,
            priorityAdjustment = display.priority,
            expandedBody = expandedBody,
            sourcePostedAtMillis = postedAtMillis,
        )
        val publishedDetail = when {
            otp != null -> when (bucket) {
                AppLocaleBucket.ZH -> "云同步验证码已发布"
                AppLocaleBucket.RU -> "Синхронизированный код опубликован"
                AppLocaleBucket.EN -> "Synced OTP published"
            }
            else -> when (bucket) {
                AppLocaleBucket.ZH -> "云同步短信已发布"
                AppLocaleBucket.RU -> "Синхронизированное SMS опубликовано"
                AppLocaleBucket.EN -> "Synced SMS published"
            }
        }
        return SyncedSmsDecision.Publish(
            event = event,
            address = address,
            body = body,
            postedAtMillis = postedAtMillis,
            decisionDetail = publishedDetail,
        )
    }

    internal fun formatSourceLabel(
        sourceName: String,
        payload: JSONObject,
        bucket: AppLocaleBucket,
    ): String {
        val base = when (bucket) {
            AppLocaleBucket.ZH -> "短信 · $sourceName"
            AppLocaleBucket.RU, AppLocaleBucket.EN -> "SMS · $sourceName"
        }
        val simSlot = payload.optInt("simSlot", -1).takeIf { it > 0 }
        val lineNumber = payload.optString("lineNumber", "")
            .trim()
            .takeIf { it.isNotEmpty() && it.length <= MAX_LINE_NUMBER_CHARS }
        return buildString {
            append(base)
            if (simSlot != null) {
                append(" · SIM ")
                append(simSlot)
            }
            if (lineNumber != null) {
                append(" · ")
                append(lineNumber)
            }
        }
    }

    private fun recordHistorySafe(
        context: Context,
        notificationKey: String,
        sourceLabel: String,
        address: String,
        body: String,
        postedAtMillis: Long,
        decision: String,
        detail: String,
    ) {
        runCatching {
            val normalized = NormalizedNotification(
                packageName = context.packageName,
                notificationKey = notificationKey,
                title = address,
                primaryText = body,
                messageTexts = listOf(body),
                combinedText = "$address\n$body",
                postedAtMillis = postedAtMillis,
                contentIntent = null,
                smallIcon = null,
                largeIcon = null,
                senderIcon = null,
                actions = emptyList(),
                isGroupSummary = false,
                isOngoing = false,
                channelId = "sms_sync",
                subText = sourceLabel,
            )
            NotificationHistoryStore.record(context, normalized)
            NotificationHistoryStore.updateDecision(context, notificationKey, decision, detail)
        }
    }
}
