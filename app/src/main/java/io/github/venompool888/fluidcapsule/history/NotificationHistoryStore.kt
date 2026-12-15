package io.github.venompool888.fluidcapsule.history

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper
import android.os.Looper
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.notification.NormalizedNotification
import io.github.venompool888.fluidcapsule.rules.RulePack
import io.github.venompool888.fluidcapsule.rules.RuleRuntime
import io.github.venompool888.fluidcapsule.settings.HistoryRetentionPolicy
import io.github.venompool888.fluidcapsule.settings.HistoryRetentionUnit
import io.github.venompool888.fluidcapsule.settings.UserSettings
import java.io.File
import java.io.IOException
import java.io.Writer
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

object NotificationHistoryStore {
    private const val DATABASE_NAME = "notification_history.db"
    private const val DATABASE_VERSION = 6
    private const val TABLE_HISTORY = HistoryQueryBuilder.TABLE_HISTORY
    private const val TABLE_HISTORY_FTS = HistoryQueryBuilder.TABLE_HISTORY_FTS
    private const val LEGACY_UNKNOWN_DETAIL = "No processing details in legacy record"
    private const val LARGE_PURGE_VACUUM_THRESHOLD = 25
    const val MAX_EXPORT_PAGE_SIZE = 25
    const val DEFAULT_PAGE_SIZE = 100

    @Volatile
    private var helper: HistoryDatabase? = null

    @Volatile
    private var fts5TrigramAvailable: Boolean = true

    // Keep exact field name/type for HistoryBackupUiTest reflection harness.
    private val retentionLock = ReentrantLock()
    private val purgeThrottle = RetentionPurgeThrottle()

    private fun <T> withHistoryMutation(context: Context, operation: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            check(retentionLock.tryLock()) { context.getString(R.string.history_store_busy) }
        } else retentionLock.lock()
        try { return operation() } finally { retentionLock.unlock() }
    }

    /** Generates a complete archive inside one snapshot; destination-provider I/O stays outside it. */
    fun exportBackup(context: Context, output: Writer, appVersion: String, exportedAtMillis: Long): Long =
        exportBackup(context, output, appVersion, exportedAtMillis, passphrase = null)

    /**
     * Generates a complete archive inside one snapshot. When [passphrase] is non-empty, writes a
     * `"fluidcapsule.encrypted-backup.v1"` AEAD envelope instead of plaintext JSON.
     */
    fun exportBackup(
        context: Context,
        output: Writer,
        appVersion: String,
        exportedAtMillis: Long,
        passphrase: CharArray?,
    ): Long = retentionLock.withLock {
        val db = database(context.applicationContext).writableDatabase
        db.beginTransactionNonExclusive()
        try {
            return db.query(
                TABLE_HISTORY, BACKUP_COLUMNS, null, null, null, null, "id ASC",
            ).use { cursor ->
                val entries = sequence {
                    while (cursor.moveToNext()) {
                        yield(
                            NotificationHistoryBackupEntry(
                                cursor.getString(0), cursor.getString(1), cursor.getString(2),
                                cursor.getString(3), cursor.getString(4), cursor.getString(5),
                                cursor.getString(6), cursor.getLong(7), cursor.getLong(8),
                                cursor.getString(9), cursor.getString(10),
                            ),
                        )
                    }
                }
                if (passphrase != null && passphrase.isNotEmpty()) {
                    NotificationHistoryBackupCodec.writeEncrypted(output, appVersion, exportedAtMillis, entries, passphrase)
                } else {
                    NotificationHistoryBackupCodec.write(output, appVersion, exportedAtMillis, entries)
                }
            }
        } finally {
            db.endTransaction()
        }
    }

    fun importBackup(
        context: Context,
        file: File,
        expectedPolicy: HistoryRetentionPolicy,
        includeExpired: Boolean,
        cutoffMillis: Long? = expectedPolicy.cutoffMillis(),
    ): NotificationHistoryImportResult = importBackup(
        context = context,
        file = file,
        expectedPolicy = expectedPolicy,
        includeExpired = includeExpired,
        cutoffMillis = cutoffMillis,
        passphrase = null,
    )

    fun importBackup(
        context: Context,
        file: File,
        expectedPolicy: HistoryRetentionPolicy,
        includeExpired: Boolean,
        cutoffMillis: Long?,
        passphrase: CharArray?,
    ): NotificationHistoryImportResult = retentionLock.withLock {
        val appContext = context.applicationContext
        val rulePack = loadRulePackSafe(appContext)
        importBackupLocked(
            appContext = appContext,
            expectedPolicy = expectedPolicy,
            includeExpired = includeExpired,
            cutoffMillis = cutoffMillis,
            rulePack = rulePack,
        ) { consume ->
            NotificationHistoryBackupCodec.readAuto(file = file, passphrase = passphrase, onEntry = consume)
        }
    }

    internal fun importBackupEntries(
        context: Context,
        entries: List<NotificationHistoryBackupEntry>,
        expectedPolicy: HistoryRetentionPolicy,
        includeExpired: Boolean,
        cutoffMillis: Long?,
    ): NotificationHistoryImportResult = retentionLock.withLock {
        val appContext = context.applicationContext
        val rulePack = loadRulePackSafe(appContext)
        importBackupLocked(
            appContext = appContext,
            expectedPolicy = expectedPolicy,
            includeExpired = includeExpired,
            cutoffMillis = cutoffMillis,
            rulePack = rulePack,
        ) { consume ->
            entries.forEach(consume)
        }
    }

    private fun importBackupLocked(
        appContext: Context,
        expectedPolicy: HistoryRetentionPolicy,
        includeExpired: Boolean,
        cutoffMillis: Long?,
        rulePack: RulePack,
        streamEntries: ((NotificationHistoryBackupEntry) -> Unit) -> Unit,
    ): NotificationHistoryImportResult {
        if (UserSettings.notificationHistoryRetentionPolicy(appContext) != expectedPolicy) {
            throw HistoryRetentionChangedException()
        }
        val cutoff = if (includeExpired) null else cutoffMillis
        var inserted = 0L
        var duplicates = 0L
        var expired = 0L
        var changedRetention = false
        val db = database(appContext).writableDatabase
        try {
            db.beginTransaction()
            try {
                streamEntries { entry ->
                    if (cutoff != null && entry.capturedAtMillis < cutoff) {
                        expired++
                    } else {
                        val otpCode = HistoryQueryBuilder.extractPersistedOtpCode(
                            title = entry.title,
                            primaryText = entry.primaryText,
                            combinedText = entry.combinedText,
                            rulePack = rulePack,
                        )
                        val values = ContentValues().apply {
                            put("event_identity", entry.eventIdentity)
                            put("fingerprint", entry.fingerprint)
                            put("package_name", entry.sourcePackage)
                            put("app_label", entry.sourceLabel)
                            put("title", entry.title)
                            put("primary_text", entry.primaryText)
                            put("combined_text", entry.combinedText)
                            put("posted_at", entry.postedAtMillis)
                            put("captured_at", entry.capturedAtMillis)
                            put("decision", entry.decision)
                            put("decision_detail", entry.decisionDetail)
                            putNull("notification_key")
                            put("active", 0)
                            if (otpCode != null) {
                                put("otp_code", otpCode)
                                put("has_otp", 1)
                            } else {
                                putNull("otp_code")
                                put("has_otp", 0)
                            }
                        }
                        val rowId = db.insertWithOnConflict(
                            TABLE_HISTORY,
                            null,
                            values,
                            SQLiteDatabase.CONFLICT_IGNORE,
                        )
                        if (rowId == -1L) {
                            duplicates++
                        } else {
                            inserted++
                        }
                    }
                }
                if (includeExpired && expectedPolicy.unit != HistoryRetentionUnit.FOREVER) {
                    changedRetention = true
                    val forever = HistoryRetentionPolicy(0, HistoryRetentionUnit.FOREVER)
                    if (!UserSettings.persistNotificationHistoryRetentionPolicy(appContext, forever)) {
                        throw IOException(appContext.getString(R.string.history_store_retention_save_failed))
                    }
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        } catch (error: Exception) {
            if (changedRetention) {
                UserSettings.setNotificationHistoryRetentionPolicy(appContext, expectedPolicy)
                if (!UserSettings.persistNotificationHistoryRetentionPolicy(appContext, expectedPolicy)) {
                    throw HistoryRetentionRestoreException(
                        error,
                        appContext.getString(R.string.history_restore_failed),
                    )
                }
            }
            throw error
        }
        if (changedRetention) {
            purgeThrottle.recordRun(HistoryRetentionPolicy(0, HistoryRetentionUnit.FOREVER), System.currentTimeMillis())
        } else {
            purgeThrottle.invalidate()
        }
        return NotificationHistoryImportResult(inserted, duplicates, expired)
    }

    fun setRetentionPolicy(context: Context, policy: HistoryRetentionPolicy): Int = withHistoryMutation(context) {
        val appContext = context.applicationContext
        UserSettings.setNotificationHistoryRetentionPolicy(appContext, policy)
        val deleted = purgeExpiredLocked(appContext, policy)
        purgeThrottle.recordRun(policy, System.currentTimeMillis())
        deleted
    }

    /**
     * Fetch policy after acquiring the lock: an automatic purge must not use a stale pre-import policy.
     * Throttled to at most once every 30 minutes unless the policy changes or [force] is `true`.
     */
    @JvmOverloads
    fun purgeExpiredForCurrentPolicy(context: Context, force: Boolean = false): Int = retentionLock.withLock {
        val appContext = context.applicationContext
        val policy = UserSettings.notificationHistoryRetentionPolicy(appContext)
        val now = System.currentTimeMillis()
        if (policy.unit == HistoryRetentionUnit.FOREVER) {
            purgeThrottle.recordRun(policy, now)
            return@withLock 0
        }
        if (!purgeThrottle.shouldRun(policy, now, force)) {
            return@withLock 0
        }
        val deleted = purgeExpiredLocked(appContext, policy)
        purgeThrottle.recordRun(policy, now)
        deleted
    }

    fun record(context: Context, notification: NormalizedNotification) {
        val appContext = context.applicationContext
        val label = runCatching {
            val info = appContext.packageManager.getApplicationInfo(notification.packageName, 0)
            appContext.packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(notification.packageName)
        val rulePack = loadRulePackSafe(appContext)
        val otpCode = HistoryQueryBuilder.extractPersistedOtpCode(
            title = notification.title,
            primaryText = notification.primaryText,
            combinedText = notification.combinedText,
            rulePack = rulePack,
        )
        val fingerprint = NotificationHistoryFingerprint.create(
            notificationKey = notification.notificationKey,
            postedAtMillis = notification.postedAtMillis,
            title = notification.title,
            combinedText = notification.combinedText,
        )
        val capturedAt = System.currentTimeMillis()

        retentionLock.withLock {
            val values = ContentValues().apply {
                put("fingerprint", fingerprint)
                put("notification_key", notification.notificationKey)
                put("package_name", notification.packageName)
                put("app_label", label)
                put("title", notification.title)
                put("primary_text", notification.primaryText)
                put("combined_text", notification.combinedText)
                put("posted_at", notification.postedAtMillis)
                put("captured_at", capturedAt)
                put("active", 1)
                put("decision", "CAPTURED")
                put("decision_detail", "")
                if (otpCode != null) {
                    put("otp_code", otpCode)
                    put("has_otp", 1)
                } else {
                    putNull("otp_code")
                    put("has_otp", 0)
                }
            }
            val db = database(appContext).writableDatabase
            db.beginTransaction()
            try {
                // Fast path: update currently active row for this notification_key (ignoring fingerprint collisions).
                val updated = db.updateWithOnConflict(
                    TABLE_HISTORY,
                    values,
                    "notification_key = ? AND active = 1",
                    arrayOf(notification.notificationKey),
                    SQLiteDatabase.CONFLICT_IGNORE,
                )
                if (updated == 0) {
                    val insertValues = ContentValues(values).apply {
                        put("event_identity", UUID.randomUUID().toString())
                    }
                    val rowId = db.insertWithOnConflict(
                        TABLE_HISTORY,
                        null,
                        insertValues,
                        SQLiteDatabase.CONFLICT_IGNORE,
                    )
                    if (rowId == -1L) {
                        // A previous inactive (or imported) row already holds this exact fingerprint.
                        // Deactivate any other active row for this key first so at most one active row exists,
                        // then reactivate the matching fingerprint row while preserving its event_identity.
                        val deactivate = ContentValues().apply { put("active", 0) }
                        db.update(
                            TABLE_HISTORY,
                            deactivate,
                            "notification_key = ? AND active = 1 AND fingerprint != ?",
                            arrayOf(notification.notificationKey, fingerprint),
                        )
                        val reactivateValues = ContentValues(values).apply {
                            remove("fingerprint")
                        }
                        db.update(
                            TABLE_HISTORY,
                            reactivateValues,
                            "fingerprint = ?",
                            arrayOf(fingerprint),
                        )
                    }
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    fun updateDecision(
        context: Context,
        notificationKey: String,
        decision: String,
        detail: String,
    ) = retentionLock.withLock {
        val values = ContentValues().apply {
            put("decision", decision)
            put("decision_detail", detail)
        }
        database(context.applicationContext).writableDatabase.update(
            TABLE_HISTORY,
            values,
            "notification_key = ? AND active = 1",
            arrayOf(notificationKey),
        )
    }

    fun deleteEntry(context: Context, id: Long): Int = withHistoryMutation(context) {
        val db = database(context.applicationContext).writableDatabase
        val deleted = db.delete(
            TABLE_HISTORY,
            "id = ?",
            arrayOf(id.toString()),
        )
        if (deleted > 0) {
            reclaimDeletedPages(db, vacuum = false)
        }
        deleted
    }

    fun deletePackage(context: Context, sourcePackage: String): Int = withHistoryMutation(context) {
        val db = database(context.applicationContext).writableDatabase
        val deleted = runInTransaction(db) {
            db.delete(
                TABLE_HISTORY,
                "package_name = ?",
                arrayOf(sourcePackage),
            )
        }
        if (deleted > 0) {
            reclaimDeletedPages(db, vacuum = true)
        }
        deleted
    }

    fun clear(context: Context): Int = withHistoryMutation(context) {
        val db = database(context.applicationContext).writableDatabase
        val deleted = runInTransaction(db) {
            val count = db.delete(TABLE_HISTORY, null, null)
            rebuildFtsIfAvailable(db)
            count
        }
        reclaimDeletedPages(db, vacuum = true)
        deleted
    }

    fun purgeExpired(context: Context, policy: HistoryRetentionPolicy): Int = withHistoryMutation(context) {
        val appContext = context.applicationContext
        val deleted = purgeExpiredLocked(appContext, policy)
        purgeThrottle.recordRun(policy, System.currentTimeMillis())
        deleted
    }

    private fun purgeExpiredLocked(appContext: Context, policy: HistoryRetentionPolicy): Int {
        val cutoff = policy.cutoffMillis() ?: return 0
        val db = database(appContext).writableDatabase
        val deleted = runInTransaction(db) {
            db.delete(
                TABLE_HISTORY,
                "captured_at < ?",
                arrayOf(cutoff.toString()),
            )
        }
        if (deleted > 0) {
            reclaimDeletedPages(db, vacuum = deleted >= LARGE_PURGE_VACUUM_THRESHOLD)
        }
        return deleted
    }

    fun markRemoved(context: Context, notificationKey: String) = retentionLock.withLock {
        val values = ContentValues().apply { put("active", 0) }
        database(context.applicationContext).writableDatabase.update(
            TABLE_HISTORY,
            values,
            "notification_key = ? AND active = 1",
            arrayOf(notificationKey),
        )
    }

    fun reconcileActiveNotifications(context: Context, activeKeys: Set<String>) = retentionLock.withLock {
        val db = database(context.applicationContext).writableDatabase
        val values = ContentValues().apply { put("active", 0) }
        if (activeKeys.isEmpty()) {
            db.update(TABLE_HISTORY, values, "active = 1", null)
            return@withLock
        }
        val placeholders = activeKeys.joinToString(",") { "?" }
        db.update(
            TABLE_HISTORY,
            values,
            "active = 1 AND notification_key NOT IN ($placeholders)",
            activeKeys.toTypedArray(),
        )
    }

    fun recent(context: Context, limit: Int = 250): List<NotificationHistoryEntry> {
        val safeLimit = limit.coerceIn(1, 1_000)
        return database(context.applicationContext).readableDatabase.query(
            TABLE_HISTORY,
            ENTRY_COLUMNS,
            null,
            null,
            null,
            null,
            HistoryQueryBuilder.ORDER_BY_CAPTURED_DESC,
            safeLimit.toString(),
        ).use(::readEntries)
    }

    /** Searches history entries across app label, package, title, and body text (via FTS5 when applicable). */
    fun search(
        context: Context,
        query: String,
        decisionFilter: String? = null,
        limit: Int = 250,
    ): List<NotificationHistoryEntry> {
        val safeLimit = limit.coerceIn(1, 1_000)
        val db = database(context.applicationContext).readableDatabase
        return queryWithFtsFallback(
            db = db,
            query = query,
            sourcePackage = null,
            decisionFilter = decisionFilter,
            hasOtpOnly = false,
            beforeCapturedAt = null,
            beforeId = null,
            limit = safeLimit,
        )
    }

    /**
     * Keyset-paginated search returning matching [entries], [HistoryPage.hasMore], and consistent
     * [HistoryPage.totalMatching] within a single read-only WAL snapshot.
     */
    fun searchPage(
        context: Context,
        query: String = "",
        decisionFilter: String? = null,
        hasOtpOnly: Boolean = false,
        beforeCapturedAt: Long? = null,
        beforeId: Long? = null,
        limit: Int = DEFAULT_PAGE_SIZE,
    ): HistoryPage = queryPage(
        context = context,
        sourcePackage = null,
        query = query,
        decisionFilter = decisionFilter,
        hasOtpOnly = hasOtpOnly,
        beforeCapturedAt = beforeCapturedAt,
        beforeId = beforeId,
        limit = limit,
    )

    /**
     * Keyset-paginated per-package history query returning matching [entries], [HistoryPage.hasMore],
     * and consistent [HistoryPage.totalMatching] within a single read-only WAL snapshot.
     */
    fun forPackagePage(
        context: Context,
        sourcePackage: String,
        query: String = "",
        decisionFilter: String? = null,
        hasOtpOnly: Boolean = false,
        beforeCapturedAt: Long? = null,
        beforeId: Long? = null,
        limit: Int = DEFAULT_PAGE_SIZE,
    ): HistoryPage = queryPage(
        context = context,
        sourcePackage = sourcePackage,
        query = query,
        decisionFilter = decisionFilter,
        hasOtpOnly = hasOtpOnly,
        beforeCapturedAt = beforeCapturedAt,
        beforeId = beforeId,
        limit = limit,
    )

    private fun queryPage(
        context: Context,
        sourcePackage: String?,
        query: String,
        decisionFilter: String?,
        hasOtpOnly: Boolean,
        beforeCapturedAt: Long?,
        beforeId: Long?,
        limit: Int,
    ): HistoryPage {
        val safeLimit = limit.coerceIn(1, 1_000)
        val db = database(context.applicationContext).readableDatabase
        db.beginTransactionReadOnly()
        try {
            val totalMatching = countWithFtsFallback(
                db = db,
                query = query,
                sourcePackage = sourcePackage,
                decisionFilter = decisionFilter,
                hasOtpOnly = hasOtpOnly,
            )
            val rows = queryWithFtsFallback(
                db = db,
                query = query,
                sourcePackage = sourcePackage,
                decisionFilter = decisionFilter,
                hasOtpOnly = hasOtpOnly,
                beforeCapturedAt = beforeCapturedAt,
                beforeId = beforeId,
                limit = safeLimit + 1,
            )
            val hasMore = rows.size > safeLimit
            val entries = if (hasMore) rows.take(safeLimit) else rows
            return HistoryPage(
                entries = entries,
                hasMore = hasMore,
                totalMatching = totalMatching,
            )
        } finally {
            db.endTransaction()
        }
    }

    private fun queryWithFtsFallback(
        db: SQLiteDatabase,
        query: String,
        sourcePackage: String?,
        decisionFilter: String?,
        hasOtpOnly: Boolean,
        beforeCapturedAt: Long?,
        beforeId: Long?,
        limit: Int,
    ): List<NotificationHistoryEntry> {
        val preferFts = fts5TrigramAvailable
        val primary = HistoryQueryBuilder.buildFilter(
            query = query,
            sourcePackage = sourcePackage,
            decisionFilter = decisionFilter,
            hasOtpOnly = hasOtpOnly,
            beforeCapturedAt = beforeCapturedAt,
            beforeId = beforeId,
            useFts5 = preferFts,
        )
        return try {
            db.query(
                TABLE_HISTORY,
                ENTRY_COLUMNS,
                primary.whereClause,
                primary.args,
                null,
                null,
                HistoryQueryBuilder.ORDER_BY_CAPTURED_DESC,
                limit.toString(),
            ).use(::readEntries)
        } catch (error: SQLiteException) {
            if (!preferFts) throw error
            val fallback = HistoryQueryBuilder.buildFilter(
                query = query,
                sourcePackage = sourcePackage,
                decisionFilter = decisionFilter,
                hasOtpOnly = hasOtpOnly,
                beforeCapturedAt = beforeCapturedAt,
                beforeId = beforeId,
                useFts5 = false,
            )
            db.query(
                TABLE_HISTORY,
                ENTRY_COLUMNS,
                fallback.whereClause,
                fallback.args,
                null,
                null,
                HistoryQueryBuilder.ORDER_BY_CAPTURED_DESC,
                limit.toString(),
            ).use(::readEntries)
        }
    }

    private fun countWithFtsFallback(
        db: SQLiteDatabase,
        query: String,
        sourcePackage: String?,
        decisionFilter: String?,
        hasOtpOnly: Boolean,
    ): Long {
        val preferFts = fts5TrigramAvailable
        val primary = HistoryQueryBuilder.buildFilter(
            query = query,
            sourcePackage = sourcePackage,
            decisionFilter = decisionFilter,
            hasOtpOnly = hasOtpOnly,
            useFts5 = preferFts,
        )
        return try {
            countForFilter(db, primary)
        } catch (error: SQLiteException) {
            if (!preferFts) throw error
            val fallback = HistoryQueryBuilder.buildFilter(
                query = query,
                sourcePackage = sourcePackage,
                decisionFilter = decisionFilter,
                hasOtpOnly = hasOtpOnly,
                useFts5 = false,
            )
            countForFilter(db, fallback)
        }
    }

    private fun countForFilter(db: SQLiteDatabase, filter: CompiledHistoryFilter): Long {
        val sql = if (filter.whereClause != null) {
            "SELECT COUNT(*) FROM $TABLE_HISTORY WHERE ${filter.whereClause}"
        } else {
            "SELECT COUNT(*) FROM $TABLE_HISTORY"
        }
        return db.rawQuery(sql, filter.args).use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0) else 0L
        }
    }

    /**
     * Reads an id-bounded, paginated export window for the protected ADB path.
     *
     * The first page captures the current maximum row id. Later pages must pass
     * that value back as [snapshotMaxId], so notifications recorded while an
     * export is in progress do not move the audit window.
     */
    fun exportPage(
        context: Context,
        afterId: Long = 0L,
        limit: Int = MAX_EXPORT_PAGE_SIZE,
        snapshotMaxId: Long? = null,
    ): NotificationHistoryExportPage {
        require(afterId >= 0L) { "afterId must be non-negative" }
        val safeLimit = limit.coerceIn(1, MAX_EXPORT_PAGE_SIZE)
        val snapshot = snapshotMaxId ?: maxId(context)
        require(snapshot >= 0L) { "snapshotMaxId must be non-negative" }
        if (afterId >= snapshot) {
            return NotificationHistoryExportPage(
                entries = emptyList(),
                snapshotMaxId = snapshot,
                nextAfterId = null,
                hasMore = false,
            )
        }

        val rows = database(context.applicationContext).readableDatabase.query(
            TABLE_HISTORY,
            ENTRY_COLUMNS,
            "id > ? AND id <= ?",
            arrayOf(afterId.toString(), snapshot.toString()),
            null,
            null,
            "id ASC",
            (safeLimit + 1).toString(),
        ).use(::readEntries)
        val hasMore = rows.size > safeLimit
        val entries = if (hasMore) rows.take(safeLimit) else rows
        return NotificationHistoryExportPage(
            entries = entries,
            snapshotMaxId = snapshot,
            nextAfterId = entries.lastOrNull()?.id?.takeIf { hasMore },
            hasMore = hasMore,
        )
    }

    fun forPackage(
        context: Context,
        sourcePackage: String,
        limit: Int = 250,
    ): List<NotificationHistoryEntry> {
        val safeLimit = limit.coerceIn(1, 1_000)
        return database(context.applicationContext).readableDatabase.query(
            TABLE_HISTORY,
            ENTRY_COLUMNS,
            "package_name = ?",
            arrayOf(sourcePackage),
            null,
            null,
            HistoryQueryBuilder.ORDER_BY_CAPTURED_DESC,
            safeLimit.toString(),
        ).use(::readEntries)
    }

    fun appGroups(context: Context): List<NotificationHistoryAppGroup> =
        database(context.applicationContext).readableDatabase.rawQuery(
            """
            SELECT package_name, MAX(app_label), COUNT(*), MAX(captured_at)
            FROM $TABLE_HISTORY
            GROUP BY package_name
            ORDER BY COUNT(*) DESC, MAX(captured_at) DESC, package_name ASC
            """.trimIndent(),
            null,
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        NotificationHistoryAppGroup(
                            sourcePackage = cursor.getString(0),
                            sourceLabel = cursor.getString(1),
                            notificationCount = cursor.getLong(2),
                            latestCapturedAtMillis = cursor.getLong(3),
                        ),
                    )
                }
            }
        }

    fun count(context: Context): Long =
        database(context.applicationContext).readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM $TABLE_HISTORY",
            null,
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0) else 0L
        }

    private fun maxId(context: Context): Long =
        database(context.applicationContext).readableDatabase.rawQuery(
            "SELECT COALESCE(MAX(id), 0) FROM $TABLE_HISTORY",
            null,
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0) else 0L
        }

    private fun readEntries(cursor: Cursor): List<NotificationHistoryEntry> =
        buildList {
            while (cursor.moveToNext()) {
                add(
                    NotificationHistoryEntry(
                        id = cursor.getLong(0),
                        sourcePackage = cursor.getString(1),
                        sourceLabel = cursor.getString(2),
                        title = cursor.getString(3),
                        primaryText = cursor.getString(4),
                        combinedText = cursor.getString(5),
                        postedAtMillis = cursor.getLong(6),
                        capturedAtMillis = cursor.getLong(7),
                        decision = cursor.getString(8),
                        decisionDetail = cursor.getString(9),
                        otpCode = if (cursor.isNull(10)) null else cursor.getString(10),
                    ),
                )
            }
        }

    private fun loadRulePackSafe(appContext: Context): RulePack =
        runCatching { RuleRuntime.current(appContext) }.getOrDefault(RulePack.EMPTY)

    private inline fun <T> runInTransaction(db: SQLiteDatabase, block: () -> T): T {
        db.beginTransaction()
        try {
            val result = block()
            db.setTransactionSuccessful()
            return result
        } finally {
            db.endTransaction()
        }
    }

    private fun rebuildFtsIfAvailable(db: SQLiteDatabase) {
        if (!fts5TrigramAvailable) return
        runCatching {
            db.execSQL("INSERT INTO $TABLE_HISTORY_FTS($TABLE_HISTORY_FTS) VALUES('rebuild')")
        }
    }

    /**
     * Flushes WAL frames and optionally runs VACUUM outside any transaction so deleted OTPs
     * and private messages do not linger in SQLite freelist pages or uncheckpointed WAL files.
     */
    private fun reclaimDeletedPages(db: SQLiteDatabase, vacuum: Boolean) {
        if (db.inTransaction()) return
        runCatching {
            db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
        }
        if (vacuum) {
            runCatching { db.execSQL("VACUUM") }
            runCatching {
                db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
            }
        }
    }

    private fun database(context: Context): HistoryDatabase =
        helper ?: synchronized(this) {
            helper ?: HistoryDatabase(context).also { helper = it }
        }

    private class HistoryDatabase(context: Context) :
        SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

        init { setWriteAheadLoggingEnabled(true) }

        override fun onConfigure(db: SQLiteDatabase) {
            super.onConfigure(db)
            if (!db.isReadOnly) {
                db.rawQuery("PRAGMA secure_delete = ON", null).use { it.moveToFirst() }
            }
        }

        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE $TABLE_HISTORY (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    fingerprint TEXT NOT NULL UNIQUE,
                    event_identity TEXT NOT NULL UNIQUE,
                    notification_key TEXT,
                    package_name TEXT NOT NULL,
                    app_label TEXT NOT NULL,
                    title TEXT NOT NULL,
                    primary_text TEXT NOT NULL,
                    combined_text TEXT NOT NULL,
                    posted_at INTEGER NOT NULL,
                    captured_at INTEGER NOT NULL,
                    active INTEGER NOT NULL DEFAULT 0,
                    decision TEXT NOT NULL DEFAULT 'CAPTURED',
                    decision_detail TEXT NOT NULL DEFAULT '',
                    otp_code TEXT,
                    has_otp INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS history_captured_at ON $TABLE_HISTORY(captured_at DESC)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS history_active_key ON $TABLE_HISTORY(notification_key, active)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS history_package_time ON $TABLE_HISTORY(package_name, captured_at DESC)",
            )
            createV6Indexes(db)
            createFts5AndTriggers(db, rebuild = false)
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 2) {
                db.execSQL("ALTER TABLE $TABLE_HISTORY ADD COLUMN event_identity TEXT")
                db.execSQL("UPDATE $TABLE_HISTORY SET event_identity = fingerprint")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS history_event_identity ON $TABLE_HISTORY(event_identity)",
                )
            }
            if (oldVersion < 3) {
                db.execSQL("ALTER TABLE $TABLE_HISTORY ADD COLUMN notification_key TEXT")
                db.execSQL(
                    "ALTER TABLE $TABLE_HISTORY ADD COLUMN active INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS history_active_key ON $TABLE_HISTORY(notification_key, active)",
                )
            }
            if (oldVersion < 4) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS history_package_time ON $TABLE_HISTORY(package_name, captured_at DESC)",
                )
            }
            if (oldVersion < 5) {
                db.execSQL("ALTER TABLE $TABLE_HISTORY ADD COLUMN decision TEXT NOT NULL DEFAULT 'UNKNOWN'")
                db.execSQL("ALTER TABLE $TABLE_HISTORY ADD COLUMN decision_detail TEXT NOT NULL DEFAULT ''")
            }
            if (oldVersion < 6) {
                db.execSQL("ALTER TABLE $TABLE_HISTORY ADD COLUMN otp_code TEXT")
                db.execSQL("ALTER TABLE $TABLE_HISTORY ADD COLUMN has_otp INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "UPDATE $TABLE_HISTORY SET decision_detail = '' WHERE decision = 'UNKNOWN' AND decision_detail = ?",
                    arrayOf(LEGACY_UNKNOWN_DETAIL),
                )
                createV6Indexes(db)
                backfillOtpCodes(db)
                createFts5AndTriggers(db, rebuild = true)
            }
        }

        private fun createV6Indexes(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS history_active_only ON $TABLE_HISTORY(notification_key) WHERE active = 1",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS history_decision_captured ON $TABLE_HISTORY(decision, captured_at DESC)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS history_has_otp_captured ON $TABLE_HISTORY(captured_at DESC, id DESC) WHERE has_otp = 1",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS history_captured_id ON $TABLE_HISTORY(captured_at DESC, id DESC)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS history_package_captured_id ON $TABLE_HISTORY(package_name, captured_at DESC, id DESC)",
            )
        }

        private fun backfillOtpCodes(db: SQLiteDatabase) {
            val updates = mutableListOf<Pair<Long, String>>()
            db.rawQuery(
                "SELECT id, title, primary_text, combined_text FROM $TABLE_HISTORY",
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val title = cursor.getString(1)
                    val primaryText = cursor.getString(2)
                    val combinedText = cursor.getString(3)
                    val otp = HistoryQueryBuilder.extractPersistedOtpCode(
                        title = title,
                        primaryText = primaryText,
                        combinedText = combinedText,
                        rulePack = RulePack.EMPTY,
                    )
                    if (otp != null) {
                        updates += id to otp
                    }
                }
            }
            if (updates.isEmpty()) return
            val stmt = db.compileStatement(
                "UPDATE $TABLE_HISTORY SET otp_code = ?, has_otp = 1 WHERE id = ?",
            )
            try {
                for ((id, code) in updates) {
                    stmt.clearBindings()
                    stmt.bindString(1, code)
                    stmt.bindLong(2, id)
                    stmt.executeUpdateDelete()
                }
            } finally {
                stmt.close()
            }
        }

        private fun createFts5AndTriggers(db: SQLiteDatabase, rebuild: Boolean) {
            try {
                db.execSQL(
                    """
                    CREATE VIRTUAL TABLE IF NOT EXISTS $TABLE_HISTORY_FTS USING fts5(
                        app_label,
                        package_name,
                        title,
                        primary_text,
                        combined_text,
                        content='$TABLE_HISTORY',
                        content_rowid='id',
                        tokenize='trigram'
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TRIGGER IF NOT EXISTS ${TABLE_HISTORY_FTS}_ai AFTER INSERT ON $TABLE_HISTORY BEGIN
                        INSERT INTO $TABLE_HISTORY_FTS(rowid, app_label, package_name, title, primary_text, combined_text)
                        VALUES (new.id, new.app_label, new.package_name, new.title, new.primary_text, new.combined_text);
                    END
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TRIGGER IF NOT EXISTS ${TABLE_HISTORY_FTS}_ad AFTER DELETE ON $TABLE_HISTORY BEGIN
                        INSERT INTO $TABLE_HISTORY_FTS($TABLE_HISTORY_FTS, rowid, app_label, package_name, title, primary_text, combined_text)
                        VALUES ('delete', old.id, old.app_label, old.package_name, old.title, old.primary_text, old.combined_text);
                    END
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TRIGGER IF NOT EXISTS ${TABLE_HISTORY_FTS}_au
                    AFTER UPDATE OF app_label, package_name, title, primary_text, combined_text ON $TABLE_HISTORY BEGIN
                        INSERT INTO $TABLE_HISTORY_FTS($TABLE_HISTORY_FTS, rowid, app_label, package_name, title, primary_text, combined_text)
                        VALUES ('delete', old.id, old.app_label, old.package_name, old.title, old.primary_text, old.combined_text);
                        INSERT INTO $TABLE_HISTORY_FTS(rowid, app_label, package_name, title, primary_text, combined_text)
                        VALUES (new.id, new.app_label, new.package_name, new.title, new.primary_text, new.combined_text);
                    END
                    """.trimIndent(),
                )
                if (rebuild) {
                    db.execSQL("INSERT INTO $TABLE_HISTORY_FTS($TABLE_HISTORY_FTS) VALUES('rebuild')")
                }
                fts5TrigramAvailable = true
            } catch (_: SQLiteException) {
                fts5TrigramAvailable = false
            }
        }
    }

    private val ENTRY_COLUMNS = arrayOf(
        "id",
        "package_name",
        "app_label",
        "title",
        "primary_text",
        "combined_text",
        "posted_at",
        "captured_at",
        "decision",
        "decision_detail",
        "otp_code",
    )

    private val BACKUP_COLUMNS = arrayOf(
        "event_identity",
        "fingerprint",
        "package_name",
        "app_label",
        "title",
        "primary_text",
        "combined_text",
        "posted_at",
        "captured_at",
        "decision",
        "decision_detail",
    )
}

data class NotificationHistoryExportPage(
    val entries: List<NotificationHistoryEntry>,
    val snapshotMaxId: Long,
    val nextAfterId: Long?,
    val hasMore: Boolean,
)
