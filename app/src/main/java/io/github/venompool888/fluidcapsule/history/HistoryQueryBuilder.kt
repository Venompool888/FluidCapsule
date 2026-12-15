package io.github.venompool888.fluidcapsule.history

import io.github.venompool888.fluidcapsule.parser.OtpParseResult
import io.github.venompool888.fluidcapsule.parser.OtpParser
import io.github.venompool888.fluidcapsule.rules.RulePack
import io.github.venompool888.fluidcapsule.settings.HistoryRetentionPolicy
import io.github.venompool888.fluidcapsule.settings.HistoryRetentionUnit
import java.util.Locale

data class HistoryPage(
    val entries: List<NotificationHistoryEntry>,
    val hasMore: Boolean,
    val totalMatching: Long,
) {
    val nextBeforeCapturedAt: Long?
        get() = entries.lastOrNull()?.capturedAtMillis?.takeIf { hasMore }

    val nextBeforeId: Long?
        get() = entries.lastOrNull()?.id?.takeIf { hasMore }
}

internal data class CompiledHistoryFilter(
    val whereClause: String?,
    val args: Array<String>?,
)

/**
 * Pure-JVM SQL query builder for FTS5 trigram search, safe LIKE fallback, and keyset cursor
 * pagination so every query shape and escaping rule is directly unit-testable.
 */
internal object HistoryQueryBuilder {
    const val TABLE_HISTORY = "notification_history"
    const val TABLE_HISTORY_FTS = "notification_history_fts"
    const val MIN_TRIGRAM_CODE_POINTS = 3
    const val ORDER_BY_CAPTURED_DESC = "captured_at DESC, id DESC"

    /**
     * Escapes an arbitrary user query as a literal FTS5 phrase (`"..."`) for the `trigram`
     * tokenizer, preventing FTS5 operator/syntax injection (`AND`, `OR`, `NOT`, `*`, `:`, `^`, etc.).
     * Returns `null` when the query has fewer than 3 Unicode code points (since SQLite FTS5
     * `trigram` cannot index 1-2 character substrings and must fall back to `LIKE`).
     */
    fun buildFts5TrigramQuery(rawQuery: String): String? {
        val cleaned = rawQuery.replace("\u0000", "").trim()
        if (cleaned.isEmpty()) return null
        if (cleaned.codePointCount(0, cleaned.length) < MIN_TRIGRAM_CODE_POINTS) return null
        val escaped = cleaned.replace("\"", "\"\"")
        return "\"$escaped\""
    }

    fun escapeLikePattern(rawQuery: String): String =
        rawQuery.trim()
            .lowercase(Locale.ROOT)
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")

    fun buildFilter(
        query: String = "",
        sourcePackage: String? = null,
        decisionFilter: String? = null,
        hasOtpOnly: Boolean = false,
        beforeCapturedAt: Long? = null,
        beforeId: Long? = null,
        useFts5: Boolean = true,
    ): CompiledHistoryFilter {
        val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()

        val trimmedPackage = sourcePackage?.trim()?.takeIf { it.isNotEmpty() }
        if (trimmedPackage != null) {
            clauses += "package_name = ?"
            args += trimmedPackage
        }

        val trimmedDecision = decisionFilter?.trim()?.takeIf { it.isNotEmpty() }
        if (trimmedDecision != null) {
            clauses += "decision = ?"
            args += trimmedDecision
        }

        if (hasOtpOnly) {
            clauses += "has_otp = 1"
        }

        val trimmedQuery = query.replace("\u0000", "").trim()
        if (trimmedQuery.isNotEmpty()) {
            val ftsExpr = if (useFts5) buildFts5TrigramQuery(trimmedQuery) else null
            if (ftsExpr != null) {
                clauses += "id IN (SELECT rowid FROM $TABLE_HISTORY_FTS WHERE $TABLE_HISTORY_FTS MATCH ?)"
                args += ftsExpr
            } else {
                val pattern = "%${escapeLikePattern(trimmedQuery)}%"
                clauses += "(LOWER(app_label) LIKE ? ESCAPE '\\' OR " +
                    "LOWER(package_name) LIKE ? ESCAPE '\\' OR " +
                    "LOWER(title) LIKE ? ESCAPE '\\' OR " +
                    "LOWER(primary_text) LIKE ? ESCAPE '\\' OR " +
                    "LOWER(combined_text) LIKE ? ESCAPE '\\')"
                repeat(5) { args += pattern }
            }
        }

        if (beforeCapturedAt != null) {
            if (beforeId != null) {
                clauses += "(captured_at < ? OR (captured_at = ? AND id < ?))"
                args += beforeCapturedAt.toString()
                args += beforeCapturedAt.toString()
                args += beforeId.toString()
            } else {
                clauses += "captured_at < ?"
                args += beforeCapturedAt.toString()
            }
        }

        val whereClause = clauses.takeIf { it.isNotEmpty() }?.joinToString(" AND ")
        val selectionArgs = args.takeIf { it.isNotEmpty() }?.toTypedArray()
        return CompiledHistoryFilter(whereClause, selectionArgs)
    }

    /** Extracts a persisted OTP code at capture/import/migration time so search avoids re-running regex. */
    fun extractPersistedOtpCode(
        title: String,
        primaryText: String,
        combinedText: String,
        rulePack: RulePack = RulePack.EMPTY,
    ): String? {
        val primary = primaryText.ifBlank { combinedText }
        if (primary.isNotBlank()) {
            val primaryResult = OtpParser.parse(primary, rulePack)
            if (primaryResult is OtpParseResult.Success) return primaryResult.code
        }
        if (title.isNotBlank()) {
            val withTitle = if (primary.isNotBlank()) "$title\n$primary" else title
            val titleResult = OtpParser.parse(withTitle, rulePack)
            if (titleResult is OtpParseResult.Success) return titleResult.code
        }
        if (combinedText.isNotBlank() && combinedText != primary) {
            val fallback = OtpParser.parse(combinedText, rulePack)
            if (fallback is OtpParseResult.Success) return fallback.code
        }
        return null
    }
}

/**
 * Throttles automatic retention purges to at most once per [intervalMillis] (default 30 min)
 * unless the active retention policy changes, the clock moves backwards, or a purge is forced.
 */
internal class RetentionPurgeThrottle(
    private val intervalMillis: Long = DEFAULT_INTERVAL_MILLIS,
) {
    private var lastPurgeAtMillis: Long = Long.MIN_VALUE
    private var lastPolicy: HistoryRetentionPolicy? = null

    init {
        require(intervalMillis > 0L) { "intervalMillis must be positive" }
    }

    fun shouldRun(policy: HistoryRetentionPolicy, nowMillis: Long, force: Boolean = false): Boolean {
        if (policy.unit == HistoryRetentionUnit.FOREVER) return false
        if (force) return true
        val previousPolicy = lastPolicy ?: return true
        if (previousPolicy != policy) return true
        if (lastPurgeAtMillis == Long.MIN_VALUE) return true
        if (nowMillis < lastPurgeAtMillis) return true
        return (nowMillis - lastPurgeAtMillis) >= intervalMillis
    }

    fun recordRun(policy: HistoryRetentionPolicy, nowMillis: Long) {
        lastPolicy = policy
        lastPurgeAtMillis = nowMillis
    }

    fun invalidate() {
        lastPolicy = null
        lastPurgeAtMillis = Long.MIN_VALUE
    }

    companion object {
        const val DEFAULT_INTERVAL_MILLIS = 30L * 60L * 1000L
    }
}
