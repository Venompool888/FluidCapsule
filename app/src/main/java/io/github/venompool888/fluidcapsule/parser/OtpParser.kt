package io.github.venompool888.fluidcapsule.parser

import io.github.venompool888.fluidcapsule.rules.CodePosition
import io.github.venompool888.fluidcapsule.rules.RulePack
import java.util.regex.Pattern

sealed interface OtpParseResult {
    data class Success(
        val code: String,
        val confidence: Int,
        val validForMinutes: Int?,
    ) : OtpParseResult

    data class Ambiguous(val candidateCount: Int) : OtpParseResult
    data object None : OtpParseResult
}

object OtpParser {
    private val keywordRegex = Pattern.compile(
        "验证码|驗證碼|验证密码|驗證密碼|校验码|校驗碼|登录代码|登入代碼|登入代码|登錄代碼|动态(?:验证)?码|動態(?:驗證)?碼|" +
            "动态密码|動態密碼|一次性密码|一次性密碼|短信码|交易码|" +
            "Apple\\s*(?:账户|帳戶)\\s*(?:代码|代碼)|" +
            "(?:输入|輸入)\\s*(?:代码|代碼)(?=\\s*[0-9]{4,8}\\s*以(?:确认|確認).{0,32}(?:注册|註冊|登录|登入))|" +
            "(?<![а-яё])код(?:\\s*(?:подтверждения|доступа|входа|авторизации|безопасности|проверки|активации|сброса|для\\s+входа|из\\s+(?:смс|sms)))?|" +
            "проверочный\\s+код|одноразовый\\s+(?:код|пароль)|разовый\\s+(?:код|пароль)|" +
            "смс[-\\s]*код|секретный\\s+код|пароль\\s+(?:подтверждения|для\\s+входа|входа)|пин[-\\s]*код|" +
            "[0-9]+[-\\s]*значн(?:ый|ого)\\s+код|" +
            "\\botp\\b|verification\\s*(?:code|number)|verify\\s*code|passcode|" +
            "security\\s*code|secret\\s*code|login\\s*code|sign[-\\s]*in\\s*code|" +
            "authentication\\s*(?:code|number)|confirmation\\s*code|" +
            "(?:access|authorization|activation|unlock|recovery)\\s*code|" +
            "one[-\\s]*time\\s*(?:password|code)|temporary\\s*password|" +
            "[0-9]+[-\\s]*digit\\s*code|\\bpin(?:\\s*code)?\\b|pin\\s*码|" +
            "(?:delivery|verification|security|temporary)\\s*pin|" +
            "one[-\\s]*time\\s*pin|share\\s+(?:your\\s+)?pin|your\\s+pin|pin\\s+is|" +
            "your\\s+(?:login\\s+)?code|code\\s+is",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
    ).toRegex()
    private val distantExplicitCodeRegex = Regex(
        "[0-9]+[-\\s]*digit\\s*code",
        RegexOption.IGNORE_CASE,
    )
    private val numericSegmentRegex = Regex("^[0-9]{3}[- \\u00A0][0-9]{3}$")
    private val candidateRegex = Regex(
        "(?<![A-Za-z0-9])(" +
            "(?<![0-9][- \\u00A0])(?<![0-9-])[0-9]{3}[- \\u00A0][0-9]{3}(?![- \\u00A0][0-9])(?![0-9-])|" +
            "(?<![A-Za-z0-9-])[A-Z0-9]{3}-[A-Z0-9]{3}(?![A-Za-z0-9-])|" +
            "[0-9]{4,8}|" +
            "[A-Za-z0-9]{4,10}" +
            ")(?![A-Za-z0-9])",
    )
    private val nonOtpAlphanumericRegex = Regex(
        "^(?:[0-9]{1,2}(?:st|nd|rd|th)|[0-9]{1,4}(?:am|pm|hr|hrs|min|mins|sec|secs|day|days|wk|wks|mo|mos|yr|yrs|mb|gb|tb|kb|kg|km|cm|mm|px|ms|hz|fps))$",
        RegexOption.IGNORE_CASE,
    )
    private val validityRegex = Pattern.compile(
        "([0-9]{1,2})\\s*(?:分钟|min(?:ute)?s?|мин(?:ут[аы]?)?(?![а-яё]))",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
    ).toRegex()
    private val moneyPrefixRegex = Pattern.compile(
        "(?:[¥￥₽\$€£₹₩]|元|руб\\.?|рубл(?:я|ей|ь)?|金额|支付|支出|收入|余额|账单|" +
            "сумм[аы]|оплат[аы]|плат[её]ж|списани[ея]|пополнени[ея]|баланс|" +
            "\\b(?:price|amount|paid|payment|total|charge|charged|cost|usd|eur|gbp|aud|cad|nzd|sgd|hkd|jpy|cny|rmb|inr|krw))\\s*[:：]?\\s*[0-9,.]*$",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
    ).toRegex()
    private val moneySuffixRegex = Pattern.compile(
        "^[0-9,.]*\\s*(?:[¥￥₽\$€£₹₩]|元|руб\\.?|рубл(?:я|ей|ь)?|" +
            "\\b(?:rmb|cny|aud|usd|eur|gbp|cad|nzd|sgd|hkd|jpy|inr|krw)\\b)",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
    ).toRegex()
    private val moneyTermRegex = Pattern.compile(
        "[¥￥₽\$€£₹₩]|元|руб\\.?|рубл(?:я|ей|ь)?|金额|支付|支出|收入|余额|账单|" +
            "сумм[аы]|оплат[аы]|плат[её]ж|списани[ея]|пополнени[ея]|баланс|" +
            "\\b(?:price|amount|paid|payment|rmb|cny|aud|usd|eur|gbp|cad|nzd|sgd|hkd|jpy|inr|krw)\\b",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
    ).toRegex()
    private val nonAuthImmediatePrefixRegex = Pattern.compile(
        "(?:\\b(?:zip(?:\\s*code)?|post(?:al)?\\s*code|postcode|" +
            "error(?:\\s*code)?|fault(?:\\s*code)?|status\\s*code|exit\\s*code|" +
            "area\\s*code|country\\s*code|branch\\s*code|sort\\s*code|biller\\s*code|swift\\s*code|routing\\s*(?:number|code)|" +
            "(?:card|account|visa|mastercard|amex)\\s+ending(?:\\s+in)?|ending\\s+in|last\\s+(?:4|four)\\s+digits?|" +
            "promo(?:tional)?\\s*code|coupon\\s*code|discount\\s*code|voucher\\s*code|referral\\s*code|pickup\\s*code|" +
            "order\\s*(?:number|id|code|#)|tracking\\s*(?:number|code|#)|booking\\s*(?:number|code|ref)|reference\\s*(?:number|code|#))|" +
            "邮编|邮政编码|郵編|郵政編碼|错误码|错误代码|故障码|区号|尾号|卡号|后四位|取件码|提取码|核销码|优惠码|折扣码|兑换码|" +
            "код\\s+(?:ошибк[иа]|получени[яе](?:\\s+заказ[а]?)?|выдач[иа](?:\\s+заказ[а]?)?|подразделени[яе]|операци[ия]|терминал[а]?|скидк[иа]|акци[ия]|товар[а]?|заказ[а]?|отделени[яе]|страны|города|региона)|" +
            "(?:промо|штрих|qr)[-\\s]?код|почтов(?:ый|ого)?\\s+(?:индекс|код)|(?<![а-яё])индекс|" +
            "ошибк[аи](?:\\s*№)?|карт[аыуе]\\s*(?:№|#|\\*+|•+)|последни[ех]\\s+(?:4|четыре)\\s+цифр\\S*|" +
            "пункт\\s+выдач[иа]|номер\\s+(?:заказ[а]?|договор[а]?|сч[её]т[а]?|карт[ы]?|заявк[и]?|обращени[я]?|билет[а]?|рейс[а]?|посылк[и]?))" +
            "\\s*(?:is|was|are|=|[:：#№\\-•*]+)?\\s*$",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
    ).toRegex()
    private val timeOrDateRegex = Regex("(?:^|\\D)(?:20[0-9]{2}[-/.])?[01]?[0-9][-/.:][0-3]?[0-9](?:\\D|$)")
    private val contactContextRegex = Pattern.compile(
        "拨打|致电|联系客服|客服(?:电话|热线)?|热线|详询|咨询|发送至|回复至|" +
            "позвонит[еь]|звонит[еь]|телефон|горяч(?:ая|ей)\\s+лини[яи]|служба\\s+поддержки|поддержк[аи]|" +
            "call|contact|hotline|customer\\s*service",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
    ).toRegex()
    private val referenceContextRegex = Pattern.compile(
        "订单|订购|套餐|编号|流水号|参考号|快递|物流|运单|航班|预约|优惠|折扣|兑换|" +
            "заказ|доставк[аи]|посылк[аи]|трек[-\\s]?номер|отправлени[ея]|рейс|брон[ьи]|бронировани[ея]|" +
            "промо[-\\s]?код|скидк[аи]|купон|квитанци[яи]|договор|заявк[аи]|" +
            "order|reference|tracking|booking|flight|subscription|plan|promo|promotional|coupon|discount|voucher|redeem",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
    ).toRegex()
    private val secrecyRegex = Pattern.compile(
        "请勿(?:泄露|告知|分享|转发)|不要(?:泄露|分享|告诉)|切勿(?:泄露|告知)|" +
            "никому\\s+не\\s+(?:сообщайте|называйте|передавайте|показывайте|отправляйте)|" +
            "не\\s+(?:сообщайте|передавайте|делитесь|разглашайте)|" +
            "do\\s*not\\s*share|don't\\s*share|never\\s*share|keep\\s*(?:it\\s*)?secret",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
    ).toRegex()
    private val authContextRegex = Pattern.compile(
        "登录|登入|注册|重置|认证|验证身份|" +
            "вход|войти|авторизаци[яи]|регистраци[яи]|сброс|восстановлени[ея]|подтверждени[ея]|подтвердить|" +
            "login|log\\s*in|sign\\s*in|register|reset|authenticate|confirm",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
    ).toRegex()
    private val urlRegex = Regex("(?:https?://|www\\.)[A-Za-z0-9\\-._~:/?#@!$&()*+,;=%]+", RegexOption.IGNORE_CASE)
    private const val MAX_INPUT_CHARS = 4096

    fun parse(text: String, rules: RulePack = RulePack.EMPTY): OtpParseResult {
        val bounded = text.trim().take(MAX_INPUT_CHARS)
        if (bounded.isEmpty()) return OtpParseResult.None
        if (rules.otpExclusions.any { bounded.contains(it.phrase, ignoreCase = true) }) return OtpParseResult.None
        val result = parseWithScoring(bounded, rules)
        // Preserve an existing confident result or ambiguity. Explicit templates
        // fill wording gaps rather than overriding the scored parser's choice.
        return if (result == OtpParseResult.None) {
            ExplicitOtpTemplates.parse(bounded) ?: result
        } else {
            result
        }
    }

    private fun parseWithScoring(normalized: String, rules: RulePack): OtpParseResult {
        if (normalized.isEmpty()) return OtpParseResult.None

        val keywords = keywordRegex.findAll(normalized).map { KeywordHit(it.range, false) }.toList() +
            rules.otpKeywords.flatMap { rule -> literalRanges(normalized, rule.phrase).map { KeywordHit(it, true) } }
        val bindings = rules.otpBindings.flatMap { rule ->
            literalRanges(normalized, rule.phrase).map { rule to it }
        }
        if (keywords.isEmpty() && bindings.isEmpty()) return OtpParseResult.None

        // Hoist full-text regex scans outside the candidate loop so parsing stays O(N) on long inputs.
        val timeOrDateRanges = timeOrDateRegex.findAll(normalized).map { it.range }.toList()
        val urlRanges = urlRegex.findAll(normalized).map { it.range }.toList()
        val distantExplicitCodeRanges = distantExplicitCodeRegex.findAll(normalized).map { it.range }.toList()
        val contactRanges = contactContextRegex.findAll(normalized).map { it.range }.toList()

        val candidates = candidateRegex.findAll(normalized)
            .mapNotNull { match ->
                val rawCode = match.groupValues[1]
                val isNumericSegmented = numericSegmentRegex.matches(rawCode)
                val code = if (isNumericSegmented) rawCode.filter(Char::isDigit) else rawCode
                val eligibleShape = !nonOtpAlphanumericRegex.matches(code) && when {
                    isNumericSegmented -> true
                    rawCode.contains('-') -> rawCode.any(Char::isDigit) && rawCode.any(Char::isLetter)
                    else -> rawCode.all(Char::isDigit) || (rawCode.any(Char::isDigit) && rawCode.any(Char::isLetter))
                }
                if (!eligibleShape) return@mapNotNull null

                val eligibleBindings = bindings.filter { (rule, range) ->
                    minDistance(match.range, range) <= rule.maxDistance && when (rule.codePosition) {
                        CodePosition.AFTER -> match.range.first > range.last
                        CodePosition.BEFORE -> match.range.last < range.first
                    }
                }.map { KeywordHit(it.second, true) }
                val closestKeyword = (keywords + eligibleBindings)
                    .minByOrNull { keyword -> minDistance(match.range, keyword.range) }
                    ?: return@mapNotNull null
                val distance = minDistance(match.range, closestKeyword.range)
                val followsKeyword = match.range.first > closestKeyword.range.last
                val contextStart = (match.range.first - 24).coerceAtLeast(0)
                val contextEnd = (match.range.last + 25).coerceAtMost(normalized.length)
                val context = normalized.substring(contextStart, contextEnd)
                val localContextStart = (match.range.first - 10).coerceAtLeast(0)
                val localContextEnd = (match.range.last + 11).coerceAtMost(normalized.length)
                val localContext = normalized.substring(localContextStart, localContextEnd)
                val prefixContext = normalized.substring((match.range.first - 12).coerceAtLeast(0), match.range.first)
                val suffixContext = normalized.substring(
                    (match.range.last + 1).coerceAtMost(normalized.length),
                    (match.range.last + 13).coerceAtMost(normalized.length),
                )
                val immediatePrefix = normalized.substring((match.range.first - 36).coerceAtLeast(0), match.range.first)
                val overlapsTimeOrDate = timeOrDateRanges.any { match.range.overlaps(it) }
                val overlapsUrl = urlRanges.any { match.range.overlaps(it) }
                if (closestKeyword.remote &&
                    (moneyTermRegex.containsMatchIn(context) ||
                        referenceContextRegex.containsMatchIn(context) ||
                        contactContextRegex.containsMatchIn(localContext) ||
                        nonAuthImmediatePrefixRegex.containsMatchIn(immediatePrefix) ||
                        overlapsTimeOrDate ||
                        overlapsUrl)
                ) return@mapNotNull null
                var score = 25
                score += when {
                    followsKeyword && distance <= 4 -> 65
                    followsKeyword && distance <= 12 -> 55
                    followsKeyword && distance <= 24 -> 40
                    !followsKeyword && distance <= 4 -> 55
                    !followsKeyword && distance <= 12 -> 45
                    !followsKeyword && distance <= 24 -> 25
                    else -> 0
                }
                score += when {
                    code.length == 6 -> 15
                    code.length in 4..8 -> 8
                    else -> 5
                }
                if (code.any(Char::isLetter) && code.any(Char::isDigit)) score += 5
                val hasLetterHyphenPrefix = match.range.first >= 2 &&
                    normalized[match.range.first - 2].isLetter() &&
                    normalized[match.range.first - 1] == '-'
                if (hasLetterHyphenPrefix && distance <= 24) score += 10
                val explicitCodeDistance = distantExplicitCodeRanges
                    .minOfOrNull { range -> minDistance(match.range, range) }
                if (explicitCodeDistance != null && explicitCodeDistance <= 64 && distance > 24) {
                    score += 35
                }
                if (validityRegex.containsMatchIn(context)) score += 5
                if (secrecyRegex.containsMatchIn(context)) score += 8
                if (authContextRegex.containsMatchIn(context)) score += 5
                if (moneyPrefixRegex.containsMatchIn(prefixContext) ||
                    moneySuffixRegex.containsMatchIn(suffixContext)
                ) score -= 70
                if (nonAuthImmediatePrefixRegex.containsMatchIn(immediatePrefix)) score -= 90
                if (overlapsTimeOrDate) score -= 50
                val nearestContact = contactRanges
                    .minByOrNull { range -> minDistance(match.range, range) }
                val contactDistance = nearestContact?.let { minDistance(match.range, it) }
                val contactBeforeCandidate = nearestContact?.last?.let { it < match.range.first } == true
                if (nearestContact != null && contactDistance != null && contactDistance <= 24 &&
                    (contactBeforeCandidate || distance > 12)
                ) score -= 90
                if (referenceContextRegex.containsMatchIn(context)) score -= 60
                if (overlapsUrl) score -= 100
                if (code.toSet().size == 1) score -= 20
                Candidate(code, score.coerceIn(0, 100), match.range)
            }
            .groupBy { it.code }
            .values
            .map { matches ->
                // Email previews often repeat a numeric OTP before the actual
                // "one-time passcode" label. Keep its strongest occurrence.
                // Repeated mixed tokens may be product names (for example Life360).
                if (matches.first().code.all(Char::isDigit)) {
                    matches.maxBy { it.score }
                } else {
                    matches.first()
                }
            }
            .sortedByDescending { it.score }
            .toList()

        val best = candidates.firstOrNull() ?: return OtpParseResult.None
        if (best.score < 75) return OtpParseResult.None

        val second = candidates.getOrNull(1)
        if (second != null && second.score >= 75 && best.score - second.score < 15) {
            return OtpParseResult.Ambiguous(candidates.count { it.score >= 75 })
        }

        val validity = validityRegex.find(normalized)?.groupValues?.get(1)?.toIntOrNull()
        return OtpParseResult.Success(best.code, best.score, validity)
    }

    private fun minDistance(a: IntRange, b: IntRange): Int = when {
        a.last < b.first -> b.first - a.last
        b.last < a.first -> a.first - b.last
        else -> 0
    }

    private fun IntRange.overlaps(other: IntRange): Boolean = first <= other.last && other.first <= last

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

    private data class KeywordHit(val range: IntRange, val remote: Boolean)
    private data class Candidate(val code: String, val score: Int, val range: IntRange)
}
