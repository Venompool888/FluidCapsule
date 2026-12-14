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
        return when {
            containsAny(
                normalized,
                "failed", "error", "cancelled", "canceled",
                "失败", "错误", "已取消",
                "ошибка", "сбой", "отменено", "не удалось",
            ) -> NotificationStage(
                label = when (bucket) {
                    AppLocaleBucket.ZH -> "传输失败"
                    AppLocaleBucket.RU -> "Сбой"
                    AppLocaleBucket.EN -> "Failed"
                },
                progress = percent,
                terminal = true,
            )
            containsAny(
                normalized,
                "completed", "complete", "finished", "received",
                "成功", "已完成", "接收完成",
                "завершено", "завершена", "получено", "получена", "отправлено", "отправлена", "готово",
            ) -> NotificationStage(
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
            containsAny(
                normalized,
                "incoming", "receive request", "accept",
                "传入", "接收请求", "是否接收",
                "входящий", "принять", "запрос",
            ) -> NotificationStage(
                label = when (bucket) {
                    AppLocaleBucket.ZH -> "接收请求"
                    AppLocaleBucket.RU -> "Приём"
                    AppLocaleBucket.EN -> "Accept?"
                },
                progress = 0,
                terminal = false,
            )
            containsAny(
                normalized,
                "sending", "receiving", "transferring",
                "发送中", "接收中", "传输中",
                "отправка", "получение", "передача",
            ) -> NotificationStage(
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
        if (containsAny(
                normalized,
                "优惠", "红包", "领券", "限时", "特价", "秒杀", "满减", "推荐", "活动", "会员", "签到", "抽奖", "福利", "免单",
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
}

data class NotificationStage(
    val label: String,
    val progress: Int?,
    val terminal: Boolean,
    val indeterminate: Boolean = false,
    val suppress: Boolean = false,
)
