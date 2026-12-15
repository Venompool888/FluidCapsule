package io.github.venompool888.fluidcapsule.parser

import io.github.venompool888.fluidcapsule.rules.RulePack
import java.net.URI
import java.util.regex.Pattern

data class VerificationLinkRequest(val url: String?)

/** Recognizes an unfinished verification action, then binds at most one nearby web URL. */
object VerificationLinkParser {
    private val requestPatterns = listOf(
        Regex(
            "\\b(?:verify|confirm|activate)\\s+(?:your\\s+|the\\s+)?" +
                "(?:email(?:\\s+address)?|account|identity|phone(?:\\s+number)?|" +
                "mobile(?:\\s+number)?|work\\s+rights|right\\s+to\\s+work|registration)\\b",
            RegexOption.IGNORE_CASE,
        ),
        Regex(
            "\\b(?:click|tap|follow|open|visit)\\b[^.!?\\n]{0,80}?\\b(?:link|button)\\b" +
                "[^.!?\\n]{0,40}?\\b(?:verify|confirm|activate)\\b",
            RegexOption.IGNORE_CASE,
        ),
        Regex(
            "(?:请|請)?(?:点击|點擊|打开|打開|访问|訪問)[^。！？\\n]{0,30}?" +
                "(?:链接|連結|网址|網址)[^。！？\\n]{0,30}?(?:验证|驗證|确认|確認|激活|啟用)",
        ),
        Regex(
            "(?:请|請)?(?:点击|點擊|打开|打開|访问|訪問)\\s*https?://[A-Za-z0-9\\-._~:/?#@!$&()*+,;=%]+\\s*" +
                "(?:以|来|來|完成|进行|進行)?(?:您的|你的)?(?:邮箱|郵箱|電子郵件|账户|帳戶|账号|賬號|身份|手机号|手機號)?" +
                "(?:验证|驗證|确认|確認|激活|啟用|登录|登入|(?:重置|重設)(?:您的|你的)?(?:密码|密碼))",
            RegexOption.IGNORE_CASE,
        ),
        Regex(
            "(?:验证|驗證|确认|確認|激活|啟用)(?:您的|你的)?" +
                "(?:邮箱|郵箱|電子郵件|账户|帳戶|账号|賬號|身份|手机号|手機號)",
        ),
        Regex(
            "\\b(?:click|tap|follow|open|use)\\b[^.!?\\n]{0,80}?\\b(?:link|button)\\b" +
                "(?:\\s+(?:below|above|here))?\\s+(?:to|in\\s+order\\s+to)\\s+" +
                "(?:(?:finish|complete)\\s+)?(?:sign(?:ing)?|log(?:ging)?)\\s+in\\b",
            RegexOption.IGNORE_CASE,
        ),
        Regex(
            "\\b(?:magic|one[-\\s]*time|secure)\\s+(?:sign[-\\s]*in|log[-\\s]*in|login)\\s+link\\b",
            RegexOption.IGNORE_CASE,
        ),
        Regex(
            "\\b(?:click|tap|follow|open|use)\\b[^.!?\\n]{0,80}?\\b(?:link|button)\\b" +
                "(?:\\s+(?:below|above|here))?\\s+(?:to|in\\s+order\\s+to)\\s+" +
                "reset\\s+(?:your\\s+)?(?:[A-Za-z0-9]+\\s+){0,2}password\\b",
            RegexOption.IGNORE_CASE,
        ),
        Regex(
            "\\breset\\s+(?:your\\s+)?(?:[A-Za-z0-9]+\\s+){0,2}password\\b" +
                "[^.!?\\n]{0,40}?\\b(?:via|using|with)\\s+(?:the\\s+|this\\s+)?link\\b",
            RegexOption.IGNORE_CASE,
        ),
        Regex(
            "(?:请|請)?(?:点击|點擊|打开|打開|通过|通過)[^。！？\\n]{0,30}?" +
                "(?:链接|連結|按钮|按鈕)[^。！？\\n]{0,30}?" +
                "(?:(?:完成)?(?:登录|登入)|(?:重置|重設)(?:您的|你的)?(?:密码|密碼))",
        ),
        Pattern.compile(
            "(?:подтвердит[еь]|подтверждени[ея]|активируйт[еь]|активаци[яи])\\s+(?:ваш[а-я]*\\s+)?" +
                "(?:email|e-mail|эл\\.?\\s*почт[уы]|почт[уы]|аккаунт|уч[её]тн(?:ую|ой)\\s+запис[ьи]|личност[ьи]|номер(?:\\s+телефона)?|регистраци[юи])",
            Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
        ).toRegex(),
        Pattern.compile(
            "(?:перейдите|нажмите|откройте)[^.!?\\n]{0,60}?(?:ссылк[уеи]|кнопк[уе])[^.!?\\n]{0,50}?" +
                "(?:подтверд|активир|войти|входа|сброс[а-я]*\\s+парол)",
            Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
        ).toRegex(),
        Pattern.compile(
            "сброс(?:ить|а)?\\s+(?:ваш\\s+)?парол[ья][^.!?\n]{0,40}?ссылк[уеи]",
            Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
        ).toRegex(),
        Pattern.compile(
            "одноразов(?:ая|ой)\\s+ссылк[аи]\\s+для\\s+входа",
            Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
        ).toRegex(),
    )
    private const val MAX_INPUT_CHARS = 4096
    // Restrict URL matching to RFC 3986 ASCII characters so CJK/non-ASCII prose glued to a URL
    // (e.g. "请点击https://example.com/v完成验证") terminates the URL cleanly.
    private val urlPattern = Regex("https?://[A-Za-z0-9\\-._~:/?#@!$&()*+,;=%]+", RegexOption.IGNORE_CASE)
    private val unrelatedBridge = Pattern.compile(
        "\\b(?:privacy|policy|terms|unsubscribe|support|contact|track|guide|help|details|learn|read)\\b|" +
            "конфиденциальност|правил|отписат|поддержк|помощ|подробн|отслеживан|" +
            "隐私|隱私|退订|退訂|帮助|幫助|详情|詳情|指南|追踪|追蹤",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
    ).toRegex()
    private val sentenceBreak = Regex("[.!?。！？]")
    private val nonRequestLead = Pattern.compile(
        "(?:\\b(?:how\\s+to|learn\\s+(?:how\\s+)?to|guide\\s+to|steps\\s+to|" +
            "do\\s+not(?:\\s+(?:need|have)\\s+to)?|don't(?:\\s+(?:need|have)\\s+to)?|" +
            "no\\s+(?:longer\\s+)?(?:need|have)\\s+to|" +
            "never(?:\\s+ask\\s+you\\s+to)?|" +
            "(?:need|use)\\s+(?:your\\s+|a\\s+)?(?:second\\s+factor|authenticator|passkey|security\\s+key|device|fingerprint|face|biometrics?)\\s+to|" +
            "(?:bring|show|present|provide)\\s+(?:a\\s+|your\\s+)?(?:government[-\\s]+issued\\s+)?(?:photo\\s+)?(?:id|document|passport|licen[cs]e)\\s+to|" +
            "if\\s+(?:this\\s+was(?:n't|\\s+not)\\s+you|you\\s+did(?:n't|\\s+not)\\s+request\\s+this)|" +
            "already|previously)\\b[,:\\s]*(?:(?:please|you\\s+(?:can|may|should)|quickly|easily)\\s+)*|" +
            "(?:как|инструкци[яи]|руководств[оа]|не\\s+(?:нужно|требуется|обязательно|нажимайте|переходите|подтверждайте|активируйте)|уже\\s+подтвержд[её]н\\S*)\\s*[,:\\s]*|" +
            "(?:如何|怎样|怎樣|教程|指南|(?:无需|無需|不必|不用|请勿|請勿|不要)(?:再|重复|重複|随意|隨意)?|(?:已完成|已经|已經|已)(?:成功|完成)?))\\s*$",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
    ).toRegex()
    private val promoMarketingRegex = Pattern.compile(
        "\\b(?:promo(?:tion|tional)?|coupon|voucher|discount|cashback|sale|deal|offer|reward|free\\s+shipping|%\\s*off|black\\s+friday|cyber\\s+monday)\\b|" +
            "优惠|優惠|红包|紅包|领券|領券|限时|限時|特价|特價|秒杀|秒殺|满减|滿減|抽奖|抽獎|福利|免单|免單|促销|促銷|折扣|代金券|优惠券|優惠券|立减|好礼|好禮|" +
            "скидк|промокод|акци[яию]|распродаж|бонус|кэшбэк|кешбэк|купон|подарок|выгод",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
    ).toRegex()
    private val verificationHostLabels = setOf(
        "auth", "login", "signin", "sso", "verify", "confirm", "account", "accounts",
        "id", "identity", "oauth", "passport", "security",
    )
    private val verificationPathOrQueryRegex = Regex(
        "/(?:verify|verification|confirm|confirmation|activate|activation|auth|authorize|login|signin|sign-in|magic|reset|password|change-password|recover|validate|otp|email-confirm|confirm-email)(?:[/?#_-]|$)|" +
            "(?:^|[?&])(?:token|verify|confirm|code|ticket|oobcode|magic)=",
        RegexOption.IGNORE_CASE,
    )

    fun parse(text: String, rules: RulePack = RulePack.EMPTY): VerificationLinkRequest? {
        val bounded = text.trim().take(MAX_INPUT_CHARS)
        if (bounded.isEmpty()) return null
        if (rules.linkExclusions.any { bounded.contains(it.phrase, ignoreCase = true) }) return null
        val requests = (requestPatterns.flatMap { it.findAll(bounded).map { match -> match.range }.toList() } +
            rules.verificationRequests.flatMap { rule -> literalRanges(bounded, rule.phrase) })
            .filter { range ->
                val lead = sentenceLeadBefore(bounded, range.first)
                !nonRequestLead.containsMatchIn(lead)
            }
        if (requests.isEmpty()) return null

        val matchingUrls = urlPattern.findAll(bounded)
            .mapNotNull { match ->
                val url = match.value.trimEnd('.', ',', ';', ':', '!', '?', ')')
                val uri = runCatching { URI(url) }.getOrNull() ?: return@mapNotNull null
                if (uri.scheme?.lowercase() !in setOf("http", "https") || uri.host.isNullOrBlank() ||
                    uri.userInfo != null
                ) return@mapNotNull null
                if (requests.none { request -> isBoundToRequest(bounded, request, match.range) }) {
                    return@mapNotNull null
                }
                url to uri
            }
            .distinctBy { it.first }
            .toList()

        val selectedUrl = when (matchingUrls.size) {
            0 -> null
            1 -> matchingUrls.single().first
            else -> matchingUrls
                .filter { (_, uri) -> hasVerificationSignal(uri) }
                .singleOrNull()
                ?.first
        }

        // Do not promote URL-less generic marketing/promo notices into priority-90 VERIFICATION.
        if (selectedUrl == null && promoMarketingRegex.containsMatchIn(bounded)) {
            return null
        }

        return VerificationLinkRequest(selectedUrl)
    }

    private fun sentenceLeadBefore(text: String, index: Int): String {
        val minStart = (index - 100).coerceAtLeast(0)
        var start = index
        while (start > minStart) {
            val c = text[start - 1]
            if (c == '.' || c == '!' || c == '?' || c == '。' || c == '！' || c == '？' || c == '\n') break
            start--
        }
        return text.substring(start, index)
    }

    private fun hasVerificationSignal(uri: URI): Boolean {
        val hostLabels = uri.host.orEmpty().lowercase().split('.')
        if (hostLabels.any { it in verificationHostLabels }) return true
        val pathAndQuery = buildString {
            append(uri.rawPath.orEmpty())
            uri.rawQuery?.let {
                append('?')
                append(it)
            }
        }
        return verificationPathOrQueryRegex.containsMatchIn(pathAndQuery)
    }

    private fun isBoundToRequest(text: String, request: IntRange, url: IntRange): Boolean {
        val gap = when {
            url.first > request.last -> text.substring(request.last + 1, url.first)
            request.first > url.last -> text.substring(url.last + 1, request.first)
            else -> ""
        }
        val proseBetween = urlPattern.replace(gap, "")
        return gap.length <= 180 &&
            !sentenceBreak.containsMatchIn(proseBetween) &&
            !unrelatedBridge.containsMatchIn(proseBetween)
    }

    private fun literalRanges(text: String, phrase: String): List<IntRange> {
        val ranges = mutableListOf<IntRange>()
        var from = 0
        while (from < text.length) {
            val index = text.indexOf(phrase, from, ignoreCase = true)
            if (index < 0) break
            ranges += index until index + phrase.length
            from = index + phrase.length
        }
        return ranges
    }
}
