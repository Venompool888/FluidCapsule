package io.github.venompool888.fluidcapsule.history

import io.github.venompool888.fluidcapsule.settings.HistoryRetentionPolicy
import io.github.venompool888.fluidcapsule.settings.HistoryRetentionUnit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryQueryBuilderTest {
    @Test
    fun fts5TrigramQueryEnforcesMinThreeCodePointsAndEscapesOperators() {
        assertNull(HistoryQueryBuilder.buildFts5TrigramQuery(""))
        assertNull(HistoryQueryBuilder.buildFts5TrigramQuery("   "))
        assertNull(HistoryQueryBuilder.buildFts5TrigramQuery("a"))
        assertNull(HistoryQueryBuilder.buildFts5TrigramQuery("ab"))
        assertNull(HistoryQueryBuilder.buildFts5TrigramQuery("微信"))
        assertNull(HistoryQueryBuilder.buildFts5TrigramQuery("🙂a")) // 2 code points (surrogate pair + 'a')

        assertEquals("\"otp\"", HistoryQueryBuilder.buildFts5TrigramQuery("otp"))
        assertEquals("\"验证码\"", HistoryQueryBuilder.buildFts5TrigramQuery("  验证码  "))
        assertEquals("\"код\"", HistoryQueryBuilder.buildFts5TrigramQuery("код"))
        assertEquals("\"🙂ab\"", HistoryQueryBuilder.buildFts5TrigramQuery("🙂ab"))

        // FTS5 operator syntax and embedded double quotes must be neutralized inside literal quotes.
        val hostile = "OR NOT \"bank\"* (title:foo) ^bar NEAR/2 baz\u0000"
        assertEquals(
            "\"OR NOT \"\"bank\"\"* (title:foo) ^bar NEAR/2 baz\"",
            HistoryQueryBuilder.buildFts5TrigramQuery(hostile),
        )
    }

    @Test
    fun buildFilterUsesFts5ForThreePlusCodePointsAndSafeLikeFallbackOtherwise() {
        val fts = HistoryQueryBuilder.buildFilter(
            query = "验证码",
            sourcePackage = "com.bank.app",
            decisionFilter = "PUBLISHED",
            hasOtpOnly = true,
            beforeCapturedAt = 1_700_000L,
            beforeId = 42L,
            useFts5 = true,
        )
        assertEquals(
            "package_name = ? AND decision = ? AND has_otp = 1 AND " +
                "id IN (SELECT rowid FROM notification_history_fts WHERE notification_history_fts MATCH ?) AND " +
                "(captured_at < ? OR (captured_at = ? AND id < ?))",
            fts.whereClause,
        )
        assertArrayEquals(
            arrayOf("com.bank.app", "PUBLISHED", "\"验证码\"", "1700000", "1700000", "42"),
            fts.args,
        )

        // Short 2-char CJK query falls back to LIKE automatically even when useFts5 = true.
        val shortCjk = HistoryQueryBuilder.buildFilter(query = "微信", useFts5 = true)
        assertTrue(shortCjk.whereClause!!.contains("LIKE ? ESCAPE '\\'"))
        assertArrayEquals(Array(5) { "%微信%" }, shortCjk.args)

        // Special LIKE metacharacters (%, _, \) are escaped cleanly.
        val escapedLike = HistoryQueryBuilder.buildFilter(query = "100%_\\x", useFts5 = false)
        assertArrayEquals(Array(5) { "%100\\%\\_\\\\x%" }, escapedLike.args)

        // Cursor with only beforeCapturedAt (no beforeId) uses strict timestamp inequality.
        val timeOnlyCursor = HistoryQueryBuilder.buildFilter(beforeCapturedAt = 999L, beforeId = null)
        assertEquals("captured_at < ?", timeOnlyCursor.whereClause)
        assertArrayEquals(arrayOf("999"), timeOnlyCursor.args)
    }

    @Test
    fun historyPageCursorExposesLastEntryOnlyWhenHasMore() {
        val e1 = NotificationHistoryEntry(10L, "pkg", "App", "t", "p", "c", 100L, 200L, "PUBLISHED", "", "482913")
        val e2 = NotificationHistoryEntry(9L, "pkg", "App", "t", "p", "c", 90L, 190L, "CAPTURED", "")

        assertTrue(e1.hasOtp)
        assertFalse(e2.hasOtp)

        val withMore = HistoryPage(entries = listOf(e1, e2), hasMore = true, totalMatching = 5L)
        assertEquals(190L, withMore.nextBeforeCapturedAt)
        assertEquals(9L, withMore.nextBeforeId)

        val terminal = HistoryPage(entries = listOf(e1, e2), hasMore = false, totalMatching = 2L)
        assertNull(terminal.nextBeforeCapturedAt)
        assertNull(terminal.nextBeforeId)
    }

    @Test
    fun extractPersistedOtpCodeHandlesPrimaryTitleAndCombinedFallbacks() {
        assertEquals(
            "482913",
            HistoryQueryBuilder.extractPersistedOtpCode("Bank", "您的验证码是 482913，5分钟内有效", "您的验证码是 482913"),
        )
        assertEquals(
            "849201",
            HistoryQueryBuilder.extractPersistedOtpCode("验证码", "849201", "验证码\n849201"),
        )
        assertNull(
            HistoryQueryBuilder.extractPersistedOtpCode("Chat", "See you at lunch tomorrow", "Chat\nSee you at lunch tomorrow"),
        )
    }

    @Test
    fun retentionPurgeThrottleEnforcesIntervalPolicyChangesForceAndClockRollback() {
        val interval = RetentionPurgeThrottle.DEFAULT_INTERVAL_MILLIS
        val throttle = RetentionPurgeThrottle(interval)
        val days7 = HistoryRetentionPolicy(7, HistoryRetentionUnit.DAYS)
        val days30 = HistoryRetentionPolicy(30, HistoryRetentionUnit.DAYS)
        val forever = HistoryRetentionPolicy(0, HistoryRetentionUnit.FOREVER)

        assertTrue(throttle.shouldRun(days7, nowMillis = 1_000_000L))
        throttle.recordRun(days7, nowMillis = 1_000_000L)

        // Within interval -> throttled.
        assertFalse(throttle.shouldRun(days7, nowMillis = 1_000_000L))
        assertFalse(throttle.shouldRun(days7, nowMillis = 1_000_000L + interval - 1L))

        // Exact interval boundary -> allowed.
        assertTrue(throttle.shouldRun(days7, nowMillis = 1_000_000L + interval))

        // Policy changed before interval -> allowed immediately.
        assertTrue(throttle.shouldRun(days30, nowMillis = 1_000_000L + 5_000L))

        // Forced purge before interval -> allowed immediately.
        assertTrue(throttle.shouldRun(days7, nowMillis = 1_000_000L + 5_000L, force = true))

        // Clock rollback -> fail-safe allowed.
        assertTrue(throttle.shouldRun(days7, nowMillis = 999_999L))

        // FOREVER policy never needs a delete transaction even when forced.
        assertFalse(throttle.shouldRun(forever, nowMillis = 1_000_000L + interval, force = true))

        // Invalidate resets throttle state.
        throttle.invalidate()
        assertTrue(throttle.shouldRun(days7, nowMillis = 1_000_000L + 1L))
    }
}
