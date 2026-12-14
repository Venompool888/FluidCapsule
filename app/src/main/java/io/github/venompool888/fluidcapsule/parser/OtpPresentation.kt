package io.github.venompool888.fluidcapsule.parser

data class OtpPresentation(
    val title: String,
    val sourceLabel: String,
)

object OtpPresentationFormatter {
    private const val MAX_SENDER_LENGTH = 36

    fun format(
        appLabel: String,
        notificationTitle: String,
        locale: java.util.Locale = java.util.Locale.ENGLISH,
    ): OtpPresentation {
        val unknownApp = when (locale.language) {
            "zh" -> "未知应用"
            "ru" -> "Неизвестное приложение"
            else -> "Unknown app"
        }
        val normalizedAppLabel = appLabel.trim().ifEmpty { unknownApp }
        val sender = notificationTitle.trim()
            .takeIf {
                it.isNotEmpty() &&
                    !it.equals(normalizedAppLabel, ignoreCase = true)
            }
            ?.take(MAX_SENDER_LENGTH)
        val baseTitle = when (locale.language) {
            "zh" -> "验证码"
            "ru" -> "Код подтверждения"
            else -> "Verification code"
        }
        val shortPrefix = when (locale.language) {
            "zh" -> "验证码"
            "ru" -> "Код"
            else -> "Code"
        }
        return OtpPresentation(
            title = sender?.let { "$shortPrefix · $it" } ?: baseTitle,
            sourceLabel = normalizedAppLabel,
        )
    }
}
