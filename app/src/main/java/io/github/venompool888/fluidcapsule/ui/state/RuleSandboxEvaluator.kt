package io.github.venompool888.fluidcapsule.ui.state

import android.content.Context
import androidx.compose.runtime.Immutable
import io.github.venompool888.fluidcapsule.parser.OtpParseResult
import io.github.venompool888.fluidcapsule.parser.OtpParser
import io.github.venompool888.fluidcapsule.parser.VerificationLinkParser
import io.github.venompool888.fluidcapsule.rules.RulePack
import io.github.venompool888.fluidcapsule.rules.RuleRuntime
import io.github.venompool888.fluidcapsule.settings.AppLocaleBucket
import io.github.venompool888.fluidcapsule.settings.AppRule
import io.github.venompool888.fluidcapsule.settings.activeLocale
import io.github.venompool888.fluidcapsule.settings.appLocaleBucket
import java.util.Locale

@Immutable
sealed interface SandboxResult {
    val message: String

    data class MatchedOtp(
        val code: String,
        val confidence: Int,
        val validForMinutes: Int?,
        override val message: String,
    ) : SandboxResult

    data class MatchedVerificationLink(
        val url: String?,
        override val message: String,
    ) : SandboxResult

    data class MatchedWhitelist(
        val previewText: String,
        val maxBodyChars: Int,
        val truncated: Boolean,
        override val message: String,
    ) : SandboxResult

    data class BlockedByExcludeKeyword(
        val keyword: String,
        override val message: String,
    ) : SandboxResult

    data class BlockedByIncludeKeyword(
        override val message: String,
    ) : SandboxResult

    data class SkippedNotOtp(
        val ambiguousCandidates: Int? = null,
        override val message: String,
    ) : SandboxResult

    data class EmptyInput(
        override val message: String = "Enter sample notification text",
    ) : SandboxResult
}

object RuleSandboxEvaluator {
    val DEFAULT_SAMPLES: List<Pair<String, String>>
        get() = defaultSamples(Locale.ENGLISH)

    fun defaultSamples(locale: Locale = Locale.ENGLISH): List<Pair<String, String>> =
        when (locale.appLocaleBucket()) {
            AppLocaleBucket.ZH -> listOf(
                "银行验证码" to "【招商银行】您的验证码是 739201，5分钟内有效。",
                "广告推送" to "【限时红包】周末立减 50 元优惠券已发放，点击抢购",
                "普通通知" to "您的外卖骑手已到楼下，请准备取餐。",
            )
            AppLocaleBucket.RU -> listOf(
                "Код банка" to "СберБанк: код подтверждения 739201, действует 5 минут.",
                "Реклама" to "Скидка 500 ₽ по акции только в эти выходные, успейте заказать!",
                "Обычное" to "Курьер с вашим заказом уже подъехал и ждёт у подъезда.",
            )
            AppLocaleBucket.EN -> listOf(
                "Bank OTP" to "Chase Bank: Your verification code is 739201, valid for 5 minutes.",
                "Promo alert" to "[Weekend Deal] Get $50 off your next order, tap to claim!",
                "Normal alert" to "Your delivery driver has arrived downstairs with your order.",
            )
        }

    fun evaluate(
        context: Context,
        sampleText: String,
        rule: AppRule,
        otpOnly: Boolean,
    ): SandboxResult = evaluate(
        sampleText = sampleText,
        rule = rule,
        otpOnly = otpOnly,
        rulePack = runCatching { RuleRuntime.current(context) }.getOrDefault(RulePack.EMPTY),
        locale = context.activeLocale(),
    )

    fun evaluate(
        sampleText: String,
        rule: AppRule,
        otpOnly: Boolean,
        rulePack: RulePack = RulePack.EMPTY,
        locale: Locale = Locale.ENGLISH,
    ): SandboxResult {
        val bucket = locale.appLocaleBucket()
        val trimmed = sampleText.trim()
        if (trimmed.isEmpty()) {
            return SandboxResult.EmptyInput(
                message = when (bucket) {
                    AppLocaleBucket.ZH -> "请输入一段测试通知正文"
                    AppLocaleBucket.RU -> "Введите пример текста уведомления"
                    AppLocaleBucket.EN -> "Enter sample notification text"
                },
            )
        }

        val ruleMatch = rule.matches(trimmed, locale)
        if (!ruleMatch.matches) {
            val normalized = trimmed.lowercase()
            val matchedExclude = AppRule.keywordList(rule.excludeKeywords)
                .firstOrNull { it.lowercase() in normalized }
            return if (matchedExclude != null) {
                SandboxResult.BlockedByExcludeKeyword(
                    keyword = matchedExclude,
                    message = when (bucket) {
                        AppLocaleBucket.ZH -> "将被拦截：命中排除关键词「$matchedExclude」"
                        AppLocaleBucket.RU -> "Будет заблокировано: стоп-слово «$matchedExclude»"
                        AppLocaleBucket.EN -> "Blocked: matched exclude keyword \"$matchedExclude\""
                    },
                )
            } else {
                SandboxResult.BlockedByIncludeKeyword(
                    message = when (bucket) {
                        AppLocaleBucket.ZH -> "将被拦截：${ruleMatch.detail}"
                        AppLocaleBucket.RU -> "Будет заблокировано: ${ruleMatch.detail}"
                        AppLocaleBucket.EN -> "Blocked: ${ruleMatch.detail}"
                    },
                )
            }
        }

        val otpResult = OtpParser.parse(trimmed, rulePack)
        if (otpResult is OtpParseResult.Success) {
            val prio = priorityLabel(rule.priority, locale)
            return SandboxResult.MatchedOtp(
                code = otpResult.code,
                confidence = otpResult.confidence,
                validForMinutes = otpResult.validForMinutes,
                message = when (bucket) {
                    AppLocaleBucket.ZH -> "命中验证码胶囊：提取到「${otpResult.code}」（优先级 $prio）"
                    AppLocaleBucket.RU -> "Найдена капсула кода: «${otpResult.code}» (приоритет: $prio)"
                    AppLocaleBucket.EN -> "Matched OTP capsule: extracted \"${otpResult.code}\" ($prio priority)"
                },
            )
        }

        val verificationRequest = VerificationLinkParser.parse(trimmed, rulePack)
        if (verificationRequest != null) {
            return SandboxResult.MatchedVerificationLink(
                url = verificationRequest.url,
                message = if (verificationRequest.url != null) {
                    when (bucket) {
                        AppLocaleBucket.ZH -> "命中验证链接胶囊：将提供快捷打开验证链接"
                        AppLocaleBucket.RU -> "Найдена ссылка подтверждения: появится кнопка быстрого перехода"
                        AppLocaleBucket.EN -> "Matched verification link capsule: quick-open link button shown"
                    }
                } else {
                    when (bucket) {
                        AppLocaleBucket.ZH -> "命中验证请求胶囊：无直达链接时将跳转原通知"
                        AppLocaleBucket.RU -> "Найден запрос подтверждения: без прямой ссылки откроет исходное уведомление"
                        AppLocaleBucket.EN -> "Matched verification alert: opens original notification when no link is found"
                    }
                },
            )
        }

        if (otpOnly) {
            val ambiguousCount = (otpResult as? OtpParseResult.Ambiguous)?.candidateCount
            return SandboxResult.SkippedNotOtp(
                ambiguousCandidates = ambiguousCount,
                message = if (ambiguousCount != null) {
                    when (bucket) {
                        AppLocaleBucket.ZH -> "将被跳过：存在 $ambiguousCount 个候选数字无法唯一确认，且已开启「仅在识别到验证码时展示」"
                        AppLocaleBucket.RU -> "Пропущено: найдено $ambiguousCount неоднозначных чисел, включён режим «Только коды»"
                        AppLocaleBucket.EN -> "Skipped: $ambiguousCount ambiguous candidate numbers in \"OTP & Verification Only\" mode"
                    }
                } else {
                    when (bucket) {
                        AppLocaleBucket.ZH -> "将被跳过：未识别到验证码，且已开启「仅在识别到验证码时展示」"
                        AppLocaleBucket.RU -> "Пропущено: код не найден, включён режим «Только коды»"
                        AppLocaleBucket.EN -> "Skipped: no OTP detected in \"OTP & Verification Only\" mode"
                    }
                },
            )
        }

        val truncated = trimmed.length > rule.maxBodyChars
        val preview = trimmed.take(rule.maxBodyChars)
        return SandboxResult.MatchedWhitelist(
            previewText = preview,
            maxBodyChars = rule.maxBodyChars,
            truncated = truncated,
            message = if (truncated) {
                when (bucket) {
                    AppLocaleBucket.ZH -> "将作为白名单胶囊展示（正文超过 ${rule.maxBodyChars} 字，将截断）"
                    AppLocaleBucket.RU -> "Будет показана обычная капсула (текст длиннее ${rule.maxBodyChars} симв., обрежется)"
                    AppLocaleBucket.EN -> "Shown as whitelisted capsule (exceeds ${rule.maxBodyChars} chars; will truncate)"
                }
            } else {
                when (bucket) {
                    AppLocaleBucket.ZH -> "将作为白名单胶囊展示（最长截断 ${rule.maxBodyChars} 字）"
                    AppLocaleBucket.RU -> "Будет показана обычная капсула (лимит ${rule.maxBodyChars} симв.)"
                    AppLocaleBucket.EN -> "Shown as whitelisted capsule (max ${rule.maxBodyChars} chars)"
                }
            },
        )
    }

    private fun priorityLabel(priority: Int, locale: Locale): String = when (locale.appLocaleBucket()) {
        AppLocaleBucket.ZH -> when (priority.coerceIn(-1, 1)) {
            -1 -> "低"
            1 -> "高"
            else -> "普通"
        }
        AppLocaleBucket.RU -> when (priority.coerceIn(-1, 1)) {
            -1 -> "низкий"
            1 -> "высокий"
            else -> "обычный"
        }
        AppLocaleBucket.EN -> when (priority.coerceIn(-1, 1)) {
            -1 -> "Low"
            1 -> "High"
            else -> "Normal"
        }
    }
}
