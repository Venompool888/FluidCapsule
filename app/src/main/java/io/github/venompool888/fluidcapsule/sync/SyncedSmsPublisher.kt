package io.github.venompool888.fluidcapsule.sync

import android.content.Context
import android.graphics.drawable.Icon
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.core.CapsuleAction
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.core.CapsulePrivacy
import io.github.venompool888.fluidcapsule.notification.MessageDisplayFormatter
import io.github.venompool888.fluidcapsule.parser.OtpParseResult
import io.github.venompool888.fluidcapsule.parser.OtpParser
import io.github.venompool888.fluidcapsule.parser.OtpPresentationFormatter
import io.github.venompool888.fluidcapsule.publisher.PublisherRouter
import io.github.venompool888.fluidcapsule.rules.RulePack
import io.github.venompool888.fluidcapsule.rules.RuleRuntime
import io.github.venompool888.fluidcapsule.settings.AppLocaleBucket
import io.github.venompool888.fluidcapsule.settings.AppRuleStore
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
)

object SyncedSmsPublisher {
    fun publish(context: Context, eventId: String, sourceName: String, payload: JSONObject): Boolean {
        val appRule = AppRuleStore.get(context, context.packageName)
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
        )
        val event = capsule(eventId, payload, RuleRuntime.current(context), display) ?: return false
        PublisherRouter.publish(context, event)
        return true
    }

    /** No Android services are accessed here; sent SMS and commands never produce events. */
    fun capsule(eventId: String, payload: JSONObject, rules: RulePack, display: SyncedSmsDisplay): CapsuleEvent? {
        if (payload.optString("kind") != "sms" || payload.optInt("type") != 1) return null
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
        val sourceLabel = when (bucket) {
            AppLocaleBucket.ZH -> "短信 · ${display.sourceName}"
            AppLocaleBucket.RU, AppLocaleBucket.EN -> "SMS · ${display.sourceName}"
        }
        val otp = OtpParser.parse(body, rules) as? OtpParseResult.Success
        val ttl = if (otp != null) {
            display.otpTtlOverride.takeIf { it > 0 } ?: otp.validForMinutes?.coerceIn(1, 30) ?: 5
        } else display.plainTtlMinutes.takeIf { it > 0 } ?: 5
        val singleLineBody = MessageDisplayFormatter.singleLineBody(body, body.length)
        val expandedBody = if (otp == null) {
            MessageDisplayFormatter.multilineExpandedBody(body, body.length)
        } else {
            null
        }
        return CapsuleEvent(
            sourcePackage = display.packageName,
            sourceLabel = sourceLabel,
            sourceSmallIcon = display.sourceSmallIcon,
            eventId = "sync:$eventId",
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
            dedupeKey = otp?.let { "sms-otp:${it.code}" } ?: "sync:$eventId",
            priorityAdjustment = display.priority,
            expandedBody = expandedBody,
            sourcePostedAtMillis = display.now,
        )
    }
}
