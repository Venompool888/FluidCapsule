package io.github.venompool888.fluidcapsule.notification

internal data class FormattedMessageDisplay(
    val body: String,
    val expandedBody: String?,
)

/** Builds collapsed and expanded notification bodies without altering OTP extraction input. */
internal object MessageDisplayFormatter {
    const val MAX_CHIP_CHARS = 7

    fun format(
        messageTexts: List<String>,
        primaryText: String,
        combinedText: String,
        appLabel: String,
        displayTitle: String,
        maxChars: Int,
        locale: java.util.Locale = java.util.Locale.ENGLISH,
    ): String = formatDisplay(
        messageTexts = messageTexts,
        primaryText = primaryText,
        combinedText = combinedText,
        appLabel = appLabel,
        displayTitle = displayTitle,
        maxChars = maxChars,
        locale = locale,
    ).body

    fun formatDisplay(
        messageTexts: List<String>,
        primaryText: String,
        combinedText: String,
        appLabel: String,
        displayTitle: String,
        maxChars: Int,
        locale: java.util.Locale = java.util.Locale.ENGLISH,
    ): FormattedMessageDisplay {
        val safeMaxChars = maxChars.coerceAtLeast(0)
        val visibleMessages = (messageTexts.ifEmpty { listOf(primaryText) })
            .map(String::trim)
            .filter { text ->
                text.isNotEmpty() &&
                    !text.equals(appLabel, ignoreCase = true) &&
                    !text.equals(displayTitle, ignoreCase = true)
            }

        if (visibleMessages.isNotEmpty()) {
            val singleLineBody = visibleMessages
                .map(::collapseLineBreaks)
                .joinToString(" · ")
                .take(safeMaxChars)
            val expanded = when {
                visibleMessages.size > 1 -> visibleMessages
                    .map(::normalizeMultiline)
                    .joinToString("\n")
                    .take(safeMaxChars)
                visibleMessages.single().contains('\n') || visibleMessages.single().contains('\r') ->
                    normalizeMultiline(visibleMessages.single()).take(safeMaxChars)
                else -> null
            }
            return FormattedMessageDisplay(
                body = singleLineBody,
                expandedBody = expanded?.takeIf { it.isNotBlank() && it != singleLineBody },
            )
        }

        val fallbackLines = combinedText.lineSequence()
            .map(String::trim)
            .filter { text ->
                text.isNotEmpty() &&
                    !text.equals(appLabel, ignoreCase = true) &&
                    !text.equals(displayTitle, ignoreCase = true)
            }
            .toList()
        val defaultFallback = when (locale.language) {
            "zh" -> "有新通知"
            "ru" -> "Новое уведомление"
            else -> "New notification"
        }
        val body = (fallbackLines.firstOrNull() ?: defaultFallback).take(safeMaxChars)
        val expanded = if (fallbackLines.size > 1) {
            fallbackLines.joinToString("\n").take(safeMaxChars)
        } else {
            null
        }
        return FormattedMessageDisplay(
            body = body,
            expandedBody = expanded?.takeIf { it.isNotBlank() && it != body },
        )
    }

    fun compactChipText(text: String, maxChars: Int = MAX_CHIP_CHARS): String {
        val limit = maxChars.coerceAtLeast(0)
        if (limit == 0) return ""
        val collapsed = collapseLineBreaks(text.trim())
        if (collapsed.length <= limit) return collapsed
        var end = limit
        if (end > 0 && Character.isHighSurrogate(collapsed[end - 1])) {
            end -= 1
        }
        return collapsed.substring(0, end).trimEnd()
    }

    fun singleLineBody(text: String, maxChars: Int): String =
        collapseLineBreaks(text.trim()).take(maxChars.coerceAtLeast(0))

    fun multilineExpandedBody(text: String, maxChars: Int): String? {
        val trimmed = text.trim()
        if (!trimmed.contains('\n') && !trimmed.contains('\r')) return null
        val normalized = normalizeMultiline(trimmed).take(maxChars.coerceAtLeast(0))
        val collapsed = singleLineBody(trimmed, maxChars)
        return normalized.takeIf { it.isNotBlank() && it != collapsed }
    }

    private fun collapseLineBreaks(text: String): String =
        text.replace(LINE_BREAKS, " ").trim()

    private fun normalizeMultiline(text: String): String =
        text.lineSequence()
            .map(String::trim)
            .filter(String::isNotEmpty)
            .joinToString("\n")

    private val LINE_BREAKS = Regex("\\s*[\\r\\n]+\\s*")
}
