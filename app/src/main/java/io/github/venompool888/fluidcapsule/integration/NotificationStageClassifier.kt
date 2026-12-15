package io.github.venompool888.fluidcapsule.integration

import io.github.venompool888.fluidcapsule.settings.AppLocaleBucket
import io.github.venompool888.fluidcapsule.settings.appLocaleBucket
import java.util.Locale

object NotificationStageClassifier {
    const val LOCALSEND_PACKAGE = "org.localsend.localsend_app"
    const val MEITUAN_PACKAGE = "com.sankuai.meituan"

    fun classify(
        packageName: String,
        text: String,
        locale: Locale = Locale.ENGLISH,
    ): NotificationStage? = when (packageName) {
        LOCALSEND_PACKAGE -> classifyLocalSend(text, locale.appLocaleBucket())
        MEITUAN_PACKAGE -> classifyMeituan(text, locale.appLocaleBucket())
        else -> null
    }

    private fun classifyLocalSend(text: String, bucket: AppLocaleBucket): NotificationStage? {
        val normalized = text.lowercase()
        val percent = PERCENT.find(normalized)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(0, 100)
        // Strip filename tokens (e.g. "error_log.txt", "complete_guide.pdf", "失败记录.zip") so
        // filenames containing words like "error", "failed", or "complete" never misclassify an
        // active transfer as terminal Failed or Done.
        val statusText = FILENAME_TOKEN.replace(normalized, " ")
        val isActiveTransfer = LOCALSEND_ACTIVE_REGEX.containsMatchIn(statusText)
        val isFailed = LOCALSEND_FAILED_REGEX.containsMatchIn(statusText)
        val isCompleted = LOCALSEND_COMPLETED_REGEX.containsMatchIn(statusText)
        return when {
            isFailed -> NotificationStage(
                label = when (bucket) {
                    AppLocaleBucket.ZH -> "传输失败"
                    AppLocaleBucket.RU -> "Сбой"
                    AppLocaleBucket.EN -> "Failed"
                },
                progress = percent,
                terminal = true,
            )
            isCompleted && !(isActiveTransfer && percent != null && percent < 100) -> NotificationStage(
                label = when (bucket) {
                    AppLocaleBucket.ZH -> "传输完成"
                    AppLocaleBucket.RU -> "Готово"
                    AppLocaleBucket.EN -> "Done"
                },
                progress = 100,
                terminal = true,
            )
            percent != null -> NotificationStage(
                label = when (bucket) {
                    AppLocaleBucket.ZH -> "传输中 $percent%"
                    AppLocaleBucket.RU -> "Обмен $percent%"
                    AppLocaleBucket.EN -> "Sync $percent%"
                },
                progress = percent,
                terminal = false,
            )
            LOCALSEND_INCOMING_REGEX.containsMatchIn(statusText) -> NotificationStage(
                label = when (bucket) {
                    AppLocaleBucket.ZH -> "接收请求"
                    AppLocaleBucket.RU -> "Приём"
                    AppLocaleBucket.EN -> "Accept?"
                },
                progress = 0,
                terminal = false,
            )
            isActiveTransfer -> NotificationStage(
                label = when (bucket) {
                    AppLocaleBucket.ZH -> "传输中"
                    AppLocaleBucket.RU -> "Передача"
                    AppLocaleBucket.EN -> "Sending"
                },
                progress = null,
                terminal = false,
                indeterminate = true,
            )
            else -> null
        }
    }

    private fun classifyMeituan(text: String, bucket: AppLocaleBucket): NotificationStage? {
        val normalized = text.lowercase()
        val orderStage = when {
            containsAny(normalized, "已送达", "订单完成", "已完成") -> NotificationStage(
                label = when (bucket) {
                    AppLocaleBucket.ZH -> "已送达"
                    AppLocaleBucket.RU -> "Доставл"
                    AppLocaleBucket.EN -> "Arrived"
                },
                progress = 100,
                terminal = true,
            )
            containsAny(normalized, "配送中", "正在配送", "骑手已取", "送餐中") -> NotificationStage(
                label = when (bucket) {
                    AppLocaleBucket.ZH -> "配送中"
                    AppLocaleBucket.RU -> "В пути"
                    AppLocaleBucket.EN -> "On way"
                },
                progress = 72,
                terminal = false,
            )
            containsAny(normalized, "备餐", "制作中", "正在制作", "商家出餐") -> NotificationStage(
                label = when (bucket) {
                    AppLocaleBucket.ZH -> "商家制作中"
                    AppLocaleBucket.RU -> "Готовит"
                    AppLocaleBucket.EN -> "Cooking"
                },
                progress = 42,
                terminal = false,
            )
            containsAny(normalized, "商家已接单", "已接单") -> NotificationStage(
                label = when (bucket) {
                    AppLocaleBucket.ZH -> "商家已接单"
                    AppLocaleBucket.RU -> "Принят"
                    AppLocaleBucket.EN -> "Accepted"
                },
                progress = 18,
                terminal = false,
            )
            else -> null
        }
        if (orderStage != null) return orderStage
        // Transactional order/voucher/delivery notices (e.g. "会员套餐已核销", "您的外卖订单：会员套餐")
        // must never be suppressed as marketing spam.
        if (containsAny(
                normalized,
                "订单", "外卖", "骑手", "取餐", "送达", "退款", "核销",
                "已下单", "已支付", "待取餐", "出票", "确认收货", "餐品", "出餐",
            )
        ) {
            return null
        }
        if (containsAny(
                normalized,
                "优惠", "红包", "领券", "限时", "特价", "秒杀", "满减", "推荐", "活动",
                "开通会员", "续费会员", "会员专享", "会员日", "会员福利", "会员特权", "领会员",
                "签到", "抽奖", "福利", "免单",
            )
        ) {
            return NotificationStage(
                label = when (bucket) {
                    AppLocaleBucket.ZH -> "营销通知"
                    AppLocaleBucket.RU -> "Реклама"
                    AppLocaleBucket.EN -> "Promo"
                },
                progress = null,
                terminal = true,
                suppress = true,
            )
        }
        return null
    }

    private fun containsAny(text: String, vararg needles: String) = needles.any(text::contains)

    private val PERCENT = Regex("(\\d{1,3})\\s*%")
    private val FILENAME_TOKEN = Regex("[^\\s/\\\\:：,，;；()\\[\\]{}\"']+\\.[a-z0-9]{1,8}(?![a-z0-9_])")
    private val LOCALSEND_FAILED_REGEX = Regex(
        "\\b(?:failed|error|cancelled|canceled)\\b|" +
            "失败|错误|已取消|" +
            "(?<![а-яё])(?:ошибка|сбой|отменено|не\\s+удалось)(?![а-яё])",
    )
    private val LOCALSEND_COMPLETED_REGEX = Regex(
        "\\b(?:completed|complete|finished|received)\\b|" +
            "成功|已完成|接收完成|传输完成|发送完成|" +
            "(?<![а-яё])(?:завершено|завершена|получено|получена|отправлено|отправлена|готово)(?![а-яё])",
    )
    private val LOCALSEND_INCOMING_REGEX = Regex(
        "\\b(?:incoming|receive\\s+request|accept)\\b|" +
            "传入|接收请求|是否接收|" +
            "(?<![а-яё])(?:входящий|принять|запрос)(?![а-яё])",
    )
    private val LOCALSEND_ACTIVE_REGEX = Regex(
        "\\b(?:sending|receiving|transferring)\\b|" +
            "发送中|接收中|传输中|" +
            "(?<![а-яё])(?:отправка|получение|передача)(?![а-яё])",
    )
}

data class NotificationStage(
    val label: String,
    val progress: Int?,
    val terminal: Boolean,
    val indeterminate: Boolean = false,
    val suppress: Boolean = false,
)
