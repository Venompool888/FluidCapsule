package io.github.venompool888.fluidcapsule.cli

import android.app.Activity
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import io.github.venompool888.fluidcapsule.BuildConfig
import io.github.venompool888.fluidcapsule.history.NotificationHistoryEntry
import io.github.venompool888.fluidcapsule.history.NotificationHistoryStore
import io.github.venompool888.fluidcapsule.keepalive.KeepAliveService
import io.github.venompool888.fluidcapsule.notification.CapsuleNotificationListenerService
import io.github.venompool888.fluidcapsule.settings.AppRule
import io.github.venompool888.fluidcapsule.settings.AppRuleStore
import io.github.venompool888.fluidcapsule.settings.CapsuleSkin
import io.github.venompool888.fluidcapsule.settings.DownloadRingMode
import io.github.venompool888.fluidcapsule.settings.HistoryRetentionPolicy
import io.github.venompool888.fluidcapsule.settings.HistoryRetentionUnit
import io.github.venompool888.fluidcapsule.settings.NotificationWhitelist
import io.github.venompool888.fluidcapsule.settings.UserSettings
import io.github.venompool888.fluidcapsule.sync.SyncCredentials
import io.github.venompool888.fluidcapsule.sync.SyncDevice
import io.github.venompool888.fluidcapsule.sync.SyncEngine
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

class FluidCapsuleCliReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val command = intent.getStringExtra(EXTRA_COMMAND)?.trim().orEmpty()
        // Defense-in-depth: CLI receiver is also stripped from the release AndroidManifest.
        if (!BuildConfig.DEBUG) {
            if (isOrderedBroadcast) {
                resultCode = Activity.RESULT_CANCELED
                resultData = JSONObject()
                    .put("ok", false)
                    .put("command", command)
                    .put("error", "CLI receiver is disabled in release builds")
                    .toString()
            }
            return
        }

        val appContext = context.applicationContext
        val ordered = isOrderedBroadcast
        val pending = goAsync()
        val executor = if (command.startsWith("sync-")) SyncEngine.executor else cliExecutor
        executor.execute {
            try {
                val response = if (command.startsWith("sync-")) {
                    executeSync(appContext, command, intent)
                } else {
                    execute(appContext, command, intent)
                }
                if (ordered) {
                    pending.setResult(Activity.RESULT_OK, response.toString(), null)
                }
            } catch (error: Exception) {
                if (ordered) {
                    pending.setResult(
                        Activity.RESULT_CANCELED,
                        result(command)
                            .put("ok", false)
                            .put("error", error.message ?: error.javaClass.simpleName)
                            .toString(),
                        null,
                    )
                }
            } finally {
                pending.finish()
            }
        }
    }

    private fun executeSync(context: Context, command: String, intent: Intent): JSONObject {
        val response = result(command)
        when (command) {
            "sync-connect" -> SyncEngine.connect(
                context,
                SyncCredentials(
                    server = intent.getStringExtra("server").orEmpty(),
                    code = intent.getStringExtra("code").orEmpty(),
                    username = intent.getStringExtra("username").orEmpty(),
                    password = intent.getStringExtra("password").orEmpty(),
                ),
            )
            "sync-receive-all" -> {
                SyncEngine.saveRoutes(context) { state ->
                    selectReceiveAllDeviceIds(state.devices, state.currentDeviceId)
                }
            }
            "sync-pull" -> response.put("published", SyncEngine.pull(context))
            "sync-status" -> Unit
            "sync-disconnect" -> SyncEngine.disconnect(context)
            else -> throw IllegalArgumentException("unknown sync command; see docs/CLI.md")
        }
        val status = SyncEngine.status(context)
        status.keys().forEach { key -> response.put(key, status.get(key)) }
        return response
    }

    private fun execute(context: Context, command: String, intent: Intent): JSONObject = when (command) {
        "status" -> status(context)
        "whitelist-list" -> result(command).put(
            "packages",
            JSONArray(NotificationWhitelist.packages(context).sorted()),
        )
        "whitelist-add" -> updateWhitelist(context, command, requiredPackage(intent), true)
        "whitelist-remove" -> updateWhitelist(context, command, requiredPackage(intent), false)
        "whitelist-set-otp-only" -> {
            val packageName = requiredPackage(intent)
            val value = requiredBoolean(intent)
            NotificationWhitelist.setOtpOnly(context, packageName, value)
            result(command).put("package", packageName).put("value", value)
        }
        "whitelist-clear" -> {
            NotificationWhitelist.clear(context)
            result(command).put("packages", JSONArray())
        }
        "set-show-otp-directly" -> setBoolean(command, intent) {
            UserSettings.setShowOtpDirectly(context, it)
        }
        "set-otp-overlay" -> setBoolean(command, intent) {
            UserSettings.setOtpOverlayEnabled(context, it)
        }
        "set-download-capsule" -> setBoolean(command, intent) {
            UserSettings.setDownloadCapsuleEnabled(context, it)
        }
        "set-download-ring-mode" -> {
            val raw = requiredValue(intent).trim().lowercase()
            val mode = when (raw) {
                "percent" -> DownloadRingMode.PERCENT
                "size" -> DownloadRingMode.SIZE
                else -> throw IllegalArgumentException("value must be percent|size")
            }
            UserSettings.setDownloadRingMode(context, mode)
            result(command).put("value", mode.storageValue)
        }
        "set-capsule-skin" -> {
            val raw = requiredValue(intent).trim().lowercase()
            val skin = when (raw) {
                "auto" -> CapsuleSkin.AUTO
                "samsung_luminous", "luminous", "samsung", "glow" -> CapsuleSkin.SAMSUNG_LUMINOUS
                "pixel_minimal", "minimal", "pixel" -> CapsuleSkin.PIXEL_MINIMAL
                else -> throw IllegalArgumentException("value must be auto|samsung_luminous|pixel_minimal")
            }
            UserSettings.setCapsuleSkin(context, skin)
            result(command)
                .put("value", skin.storageValue)
                .put("resolved", UserSettings.resolvedCapsuleSkin(context).storageValue)
        }
        "set-mask-clipboard" -> setBoolean(command, intent) {
            UserSettings.setMaskOtpClipboardPreview(context, it)
        }
        "set-show-whitelist-content" -> setBoolean(command, intent) {
            UserSettings.setShowWhitelistContent(context, it)
        }
        "set-keep-alive" -> setKeepAlive(context, command, requiredBoolean(intent))
        "set-display-duration" -> setInteger(command, intent, 1, 30) {
            UserSettings.setCapsuleDisplayDurationMinutes(context, it)
        }
        "set-history-enabled" -> setBoolean(command, intent) {
            UserSettings.setNotificationHistoryEnabled(context, it)
        }
        "set-history-sort" -> {
            val value = requiredValue(intent).also {
                require(it == "time" || it == "app_count") { "value must be time|app_count" }
            }
            UserSettings.setNotificationHistorySortMode(context, value)
            result(command).put("value", value)
        }
        "set-history-retention" -> {
            val policy = requiredRetentionPolicy(intent)
            retentionResult(command, policy)
                .put("deleted", NotificationHistoryStore.setRetentionPolicy(context, policy))
        }
        "app-rule-get" -> result(command).put("rule", ruleJson(context, requiredPackage(intent)))
        "app-rule-set" -> updateAppRule(context, intent)
        "app-rule-reset" -> {
            val packageName = requiredPackage(intent)
            AppRuleStore.reset(context, packageName)
            NotificationWhitelist.setOtpOnly(context, packageName, false)
            result(command).put("package", packageName).put("rule", ruleJson(context, packageName))
        }
        "history-count" -> result(command).put("count", NotificationHistoryStore.count(context))
        "history-clear" -> result(command).put("deleted", NotificationHistoryStore.clear(context))
        "history-delete-package" -> result(command).put(
            "deleted",
            NotificationHistoryStore.deletePackage(context, requiredPackage(intent)),
        )
        "history-purge" -> {
            val policy = requiredRetentionPolicy(intent)
            retentionResult(command, policy)
                .put("deleted", NotificationHistoryStore.purgeExpired(context, policy))
        }
        "history-export" -> historyExport(context, intent)
        else -> throw IllegalArgumentException(
            "unknown command; see docs/CLI.md",
        )
    }

    private fun status(context: Context): JSONObject {
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val appOpsManager = context.getSystemService(AppOpsManager::class.java)
        val powerManager = context.getSystemService(PowerManager::class.java)
        val listenerEnabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners",
        )?.split(':')
            ?.mapNotNull(ComponentName::unflattenFromString)
            ?.any {
                it.packageName == context.packageName &&
                    it.className == CapsuleNotificationListenerService::class.java.name
            }
            ?: false
        val packageInfo = if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }

        val retention = UserSettings.notificationHistoryRetentionPolicy(context)
        return result("status")
            .put("package", context.packageName)
            .put("version", packageInfo.versionName)
            .put("versionCode", packageInfo.longVersionCode)
            .put("notificationPostingEnabled", notificationManager.areNotificationsEnabled())
            .put("notificationListenerEnabled", listenerEnabled)
            .put(
                "sensitiveNotificationsAllowed",
                appOpsManager.checkOpNoThrow(
                    OPSTR_RECEIVE_SENSITIVE_NOTIFICATIONS,
                    Process.myUid(),
                    context.packageName,
                ) == AppOpsManager.MODE_ALLOWED,
            )
            .put(
                "promotedNotificationsAllowed",
                if (Build.VERSION.SDK_INT >= 36) notificationManager.canPostPromotedNotifications() else JSONObject.NULL,
            )
            .put("ignoringBatteryOptimizations", powerManager.isIgnoringBatteryOptimizations(context.packageName))
            .put("overlayPermissionGranted", Settings.canDrawOverlays(context))
            .put("keepAliveRequested", UserSettings.keepAliveEnabled(context))
            .put("showOtpDirectly", UserSettings.showOtpDirectly(context))
            .put("otpOverlayEnabled", UserSettings.otpOverlayEnabled(context))
            .put("downloadCapsuleEnabled", UserSettings.downloadCapsuleEnabled(context))
            .put("downloadRingMode", UserSettings.downloadRingMode(context).storageValue)
            .put("capsuleSkin", UserSettings.capsuleSkin(context).storageValue)
            .put("resolvedCapsuleSkin", UserSettings.resolvedCapsuleSkin(context).storageValue)
            .put("dynamicColorEnabled", UserSettings.dynamicColorEnabled(context))
            .put("maskClipboardPreview", UserSettings.maskOtpClipboardPreview(context))
            .put("showWhitelistContent", UserSettings.showWhitelistContent(context))
            .put("displayDurationMinutes", UserSettings.capsuleDisplayDurationMinutes(context))
            .put("historyEnabled", UserSettings.notificationHistoryEnabled(context))
            .put("historySort", UserSettings.notificationHistorySortMode(context))
            .put(
                "historyRetentionDays",
                if (retention.unit == HistoryRetentionUnit.DAYS) retention.value else JSONObject.NULL,
            )
            .put("historyRetention", retentionJson(retention))
            .put("historyCount", NotificationHistoryStore.count(context))
            .put("whitelist", JSONArray(NotificationWhitelist.packages(context).sorted()))
            .put("otpOnlyPackages", JSONArray(NotificationWhitelist.otpOnlyPackages(context).sorted()))
            .put("appRulePackages", JSONArray(AppRuleStore.packages(context).sorted()))
    }

    private fun updateWhitelist(
        context: Context,
        command: String,
        packageName: String,
        enabled: Boolean,
    ): JSONObject {
        if (enabled) {
            if (Build.VERSION.SDK_INT >= 33) {
                context.packageManager.getApplicationInfo(
                    packageName,
                    PackageManager.ApplicationInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getApplicationInfo(packageName, 0)
            }
        }
        NotificationWhitelist.setEnabled(context, packageName, enabled)
        return result(command)
            .put("package", packageName)
            .put("enabled", enabled)
            .put("packages", JSONArray(NotificationWhitelist.packages(context).sorted()))
    }

    private fun setBoolean(
        command: String,
        intent: Intent,
        setter: (Boolean) -> Unit,
    ): JSONObject {
        val value = requiredBoolean(intent)
        setter(value)
        return result(command).put("value", value)
    }

    private fun setInteger(
        command: String,
        intent: Intent,
        min: Int,
        max: Int,
        setter: (Int) -> Unit,
    ): JSONObject {
        val value = requiredInteger(intent, min, max)
        setter(value)
        return result(command).put("value", value)
    }

    private fun historyExport(context: Context, intent: Intent): JSONObject {
        val afterId = intent.getLongExtra(EXTRA_AFTER_ID, 0L)
            .also { require(it >= 0L) { "after-id must be non-negative" } }
        val requestedLimit = intent.getIntExtra(
            EXTRA_LIMIT,
            NotificationHistoryStore.MAX_EXPORT_PAGE_SIZE,
        )
        val snapshotMaxId = if (intent.hasExtra(EXTRA_SNAPSHOT_MAX_ID)) {
            intent.getLongExtra(EXTRA_SNAPSHOT_MAX_ID, 0L)
                .also { require(it >= 0L) { "snapshot-max-id must be non-negative" } }
        } else {
            null
        }
        val page = NotificationHistoryStore.exportPage(
            context = context,
            afterId = afterId,
            limit = requestedLimit,
            snapshotMaxId = snapshotMaxId,
        )
        return packHistoryExportPage(
            afterId = afterId,
            limit = requestedLimit,
            snapshotMaxId = page.snapshotMaxId,
            entries = page.entries,
            pageHasMore = page.hasMore,
            pageNextAfterId = page.nextAfterId,
            maxBytes = MAX_EXPORT_BYTES,
        )
    }

    private fun updateAppRule(context: Context, intent: Intent): JSONObject {
        val packageName = requiredPackage(intent)
        val key = intent.getStringExtra(EXTRA_KEY)?.trim()?.lowercase()
            ?: throw IllegalArgumentException("missing --es key ttl|priority|content|max-body|include|exclude|record-history|otp-only")
        val value = requiredValue(intent)
        val current = AppRuleStore.get(context, packageName)
        val updated = when (key) {
            "ttl" -> current.copy(
                ttlMinutes = value.toIntOrNull()?.takeIf { it in 0..30 }
                    ?: throw IllegalArgumentException("ttl must be 0..30; 0 inherits global"),
            )
            "priority" -> current.copy(
                priority = when (value.lowercase()) {
                    "low", "-1" -> -1
                    "normal", "0" -> 0
                    "high", "1" -> 1
                    else -> throw IllegalArgumentException("priority must be low|normal|high")
                },
            )
            "content" -> current.copy(
                contentMode = value.lowercase().also {
                    require(it in setOf(AppRule.CONTENT_INHERIT, AppRule.CONTENT_SHOW, AppRule.CONTENT_HIDE)) {
                        "content must be inherit|show|hide"
                    }
                },
            )
            "max-body" -> current.copy(
                maxBodyChars = value.toIntOrNull()?.takeIf { it in 20..500 }
                    ?: throw IllegalArgumentException("max-body must be 20..500"),
            )
            "include" -> current.copy(includeKeywords = value)
            "exclude" -> current.copy(excludeKeywords = value)
            "record-history" -> current.copy(recordHistory = parseBoolean(value))
            "otp-only" -> {
                NotificationWhitelist.setOtpOnly(context, packageName, parseBoolean(value))
                current
            }
            else -> throw IllegalArgumentException("unknown app rule key: $key")
        }
        AppRuleStore.set(context, packageName, updated)
        return result("app-rule-set").put("package", packageName).put("rule", ruleJson(context, packageName))
    }

    private fun ruleJson(context: Context, packageName: String): JSONObject {
        val rule = AppRuleStore.get(context, packageName)
        return JSONObject()
            .put("package", packageName)
            .put("ttlMinutes", rule.ttlMinutes)
            .put("priority", rule.priority)
            .put("contentMode", rule.contentMode)
            .put("maxBodyChars", rule.maxBodyChars)
            .put("includeKeywords", rule.includeKeywords)
            .put("excludeKeywords", rule.excludeKeywords)
            .put("recordHistory", rule.recordHistory)
            .put("otpOnly", NotificationWhitelist.isOtpOnly(context, packageName))
    }

    private fun setKeepAlive(context: Context, command: String, enabled: Boolean): JSONObject {
        val serviceIntent = Intent(context, KeepAliveService::class.java)
        if (enabled) {
            // Only persist keep_alive_enabled = true after startForegroundService() succeeds.
            context.startForegroundService(serviceIntent)
            UserSettings.setKeepAliveEnabled(context, true)
        } else {
            UserSettings.setKeepAliveEnabled(context, false)
            context.stopService(serviceIntent)
        }
        return result(command).put("value", enabled)
    }

    private fun requiredPackage(intent: Intent): String =
        intent.getStringExtra(EXTRA_PACKAGE)?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("missing --es package <package.name>")

    private fun requiredBoolean(intent: Intent): Boolean = when (
        intent.getStringExtra(EXTRA_VALUE)?.trim()?.lowercase()
    ) {
        "true", "1", "on", "yes" -> true
        "false", "0", "off", "no" -> false
        else -> throw IllegalArgumentException("missing or invalid --es value true|false")
    }

    private fun requiredValue(intent: Intent): String =
        intent.getStringExtra(EXTRA_VALUE)
            ?: throw IllegalArgumentException("missing --es value VALUE")

    private fun requiredInteger(intent: Intent, min: Int, max: Int): Int =
        requiredValue(intent).toIntOrNull()?.takeIf { it in min..max }
            ?: throw IllegalArgumentException("value must be an integer in $min..$max")

    private fun requiredRetentionPolicy(intent: Intent): HistoryRetentionPolicy {
        val rawValue = requiredValue(intent).trim().lowercase()
        if (rawValue in setOf("forever", "permanent", "永久")) {
            return HistoryRetentionPolicy(0, HistoryRetentionUnit.FOREVER)
        }
        val value = rawValue.toIntOrNull()
            ?.takeIf { it in HistoryRetentionPolicy.MIN_VALUE..HistoryRetentionPolicy.MAX_VALUE }
            ?: throw IllegalArgumentException("retention value must be 1..999 or forever")
        val unit = when (intent.getStringExtra(EXTRA_UNIT)?.trim()?.lowercase() ?: "days") {
            "day", "days", "天" -> HistoryRetentionUnit.DAYS
            "month", "months", "月" -> HistoryRetentionUnit.MONTHS
            "year", "years", "年" -> HistoryRetentionUnit.YEARS
            else -> throw IllegalArgumentException("unit must be days|months|years")
        }
        return HistoryRetentionPolicy(value, unit)
    }

    private fun retentionResult(command: String, policy: HistoryRetentionPolicy): JSONObject =
        result(command)
            .put("retention", retentionJson(policy))

    private fun retentionJson(policy: HistoryRetentionPolicy): JSONObject =
        JSONObject()
            .put("value", policy.value)
            .put("unit", policy.unit.storageValue)
            .put("label", policy.bilingualLabel())

    private fun parseBoolean(value: String): Boolean = when (value.trim().lowercase()) {
        "true", "1", "on", "yes" -> true
        "false", "0", "off", "no" -> false
        else -> throw IllegalArgumentException("value must be true|false")
    }

    companion object {
        private val cliExecutor = Executors.newSingleThreadExecutor { Thread(it, "FcCli-worker") }

        private const val EXTRA_COMMAND = "command"
        private const val EXTRA_PACKAGE = "package"
        private const val EXTRA_VALUE = "value"
        private const val EXTRA_UNIT = "unit"
        private const val EXTRA_KEY = "key"
        private const val EXTRA_AFTER_ID = "after-id"
        private const val EXTRA_LIMIT = "limit"
        private const val EXTRA_SNAPSHOT_MAX_ID = "snapshot-max-id"
        internal const val MAX_EXPORT_BYTES = 64 * 1024
        private const val ENVELOPE_SLACK_BYTES = 64
        private const val OPSTR_RECEIVE_SENSITIVE_NOTIFICATIONS =
            "android:receive_sensitive_notifications"

        private fun result(command: String) = JSONObject().put("ok", true).put("command", command)

        internal fun selectReceiveAllDeviceIds(
            devices: List<SyncDevice>,
            currentDeviceId: String,
        ): LinkedHashSet<String> =
            devices.filter { it.id != currentDeviceId && it.canSend }.mapTo(linkedSetOf()) { it.id }

        /**
         * Packs history export entries in O(N) time within [maxBytes].
         * If a single entry alone exceeds [maxBytes], its text fields are cleanly truncated with
         * `"truncated": true` so pagination advances past that ID instead of deadlocking forever.
         */
        internal fun packHistoryExportPage(
            afterId: Long,
            limit: Int,
            snapshotMaxId: Long,
            entries: List<NotificationHistoryEntry>,
            pageHasMore: Boolean,
            pageNextAfterId: Long?,
            maxBytes: Int = MAX_EXPORT_BYTES,
        ): JSONObject {
            val coercedLimit = limit.coerceIn(1, NotificationHistoryStore.MAX_EXPORT_PAGE_SIZE)
            val baseEnvelopeBytes = historyExportJsonFromArray(
                afterId = afterId,
                limit = coercedLimit,
                snapshotMaxId = snapshotMaxId,
                entryArray = JSONArray(),
                count = entries.size,
                nextAfterId = entries.lastOrNull()?.id ?: snapshotMaxId,
                hasMore = true,
                truncatedCount = 1,
            ).toString().toByteArray(Charsets.UTF_8).size + ENVELOPE_SLACK_BYTES

            val includedJsons = mutableListOf<JSONObject>()
            val includedIds = mutableListOf<Long>()
            var runningBytes = baseEnvelopeBytes
            var truncatedCount = 0

            for (entry in entries) {
                val entryJson = historyEntryJson(entry)
                val entryBytes = entryJson.toString().toByteArray(Charsets.UTF_8).size
                val separatorBytes = if (includedJsons.isEmpty()) 0 else 1

                if (runningBytes + separatorBytes + entryBytes <= maxBytes) {
                    includedJsons.add(entryJson)
                    includedIds.add(entry.id)
                    runningBytes += separatorBytes + entryBytes
                } else if (includedJsons.isEmpty()) {
                    // Single oversized row: truncate text fields proportionally so cursor advances.
                    val budgetForRow = (maxBytes - baseEnvelopeBytes).coerceAtLeast(256)
                    val truncatedJson = truncateOversizedEntry(entry, budgetForRow)
                    includedJsons.add(truncatedJson)
                    includedIds.add(entry.id)
                    truncatedCount = 1
                    break
                } else {
                    break
                }
            }

            // Final exact-size guard in case of tight boundary arithmetic.
            while (true) {
                val hasMore = includedJsons.size < entries.size || pageHasMore
                val nextAfterId = includedIds.lastOrNull()?.takeIf { hasMore }
                    ?: pageNextAfterId?.takeIf { includedJsons.isNotEmpty() }
                val entryArray = JSONArray().apply { includedJsons.forEach(::put) }
                val response = historyExportJsonFromArray(
                    afterId = afterId,
                    limit = coercedLimit,
                    snapshotMaxId = snapshotMaxId,
                    entryArray = entryArray,
                    count = includedJsons.size,
                    nextAfterId = nextAfterId,
                    hasMore = hasMore,
                    truncatedCount = truncatedCount,
                )
                val actualBytes = response.toString().toByteArray(Charsets.UTF_8).size
                if (actualBytes <= maxBytes) return response
                if (includedJsons.size > 1) {
                    includedJsons.removeAt(includedJsons.lastIndex)
                    includedIds.removeAt(includedIds.lastIndex)
                } else if (includedJsons.size == 1 && truncatedCount == 0) {
                    val budgetForRow = (maxBytes - baseEnvelopeBytes).coerceAtLeast(256)
                    includedJsons[0] = truncateOversizedEntry(entries.first(), budgetForRow)
                    truncatedCount = 1
                } else {
                    throw IllegalArgumentException("history export response exceeds $maxBytes UTF-8 bytes")
                }
            }
        }

        private fun truncateOversizedEntry(
            entry: NotificationHistoryEntry,
            maxEntryBytes: Int,
        ): JSONObject {
            val metadataSkeleton = JSONObject()
                .put("id", entry.id)
                .put("sourcePackage", entry.sourcePackage)
                .put("sourceLabel", entry.sourceLabel)
                .put("title", "")
                .put("primaryText", "")
                .put("combinedText", "")
                .put("postedAtMillis", entry.postedAtMillis)
                .put("capturedAtMillis", entry.capturedAtMillis)
                .put("decision", entry.decision)
                .put("decisionDetail", "")
                .put("truncated", true)
            val overhead = metadataSkeleton.toString().toByteArray(Charsets.UTF_8).size
            val availableTextBytes = (maxEntryBytes - overhead - 32).coerceAtLeast(64)

            // Allocate bounded UTF-8 budgets across the four variable-length string fields.
            val titleBudget = minOf(availableTextBytes / 8, 512).coerceAtLeast(16)
            val detailBudget = minOf(availableTextBytes / 8, 512).coerceAtLeast(16)
            val remaining = (availableTextBytes - titleBudget - detailBudget).coerceAtLeast(32)
            val primaryBudget = remaining / 2
            val combinedBudget = remaining - primaryBudget

            var candidate = JSONObject()
                .put("id", entry.id)
                .put("sourcePackage", entry.sourcePackage)
                .put("sourceLabel", entry.sourceLabel)
                .put("title", truncateJsonSafe(entry.title, titleBudget))
                .put("primaryText", truncateJsonSafe(entry.primaryText, primaryBudget))
                .put("combinedText", truncateJsonSafe(entry.combinedText, combinedBudget))
                .put("postedAtMillis", entry.postedAtMillis)
                .put("capturedAtMillis", entry.capturedAtMillis)
                .put("decision", entry.decision)
                .put("decisionDetail", truncateJsonSafe(entry.decisionDetail, detailBudget))
                .put("truncated", true)

            // JSON escaping (e.g. quotes/newlines/control chars) can expand bytes; shrink if needed.
            var scale = 0.75
            while (candidate.toString().toByteArray(Charsets.UTF_8).size > maxEntryBytes && scale > 0.05) {
                candidate = JSONObject()
                    .put("id", entry.id)
                    .put("sourcePackage", entry.sourcePackage)
                    .put("sourceLabel", entry.sourceLabel)
                    .put("title", truncateJsonSafe(entry.title, (titleBudget * scale).toInt().coerceAtLeast(8)))
                    .put("primaryText", truncateJsonSafe(entry.primaryText, (primaryBudget * scale).toInt().coerceAtLeast(8)))
                    .put("combinedText", truncateJsonSafe(entry.combinedText, (combinedBudget * scale).toInt().coerceAtLeast(8)))
                    .put("postedAtMillis", entry.postedAtMillis)
                    .put("capturedAtMillis", entry.capturedAtMillis)
                    .put("decision", entry.decision)
                    .put("decisionDetail", truncateJsonSafe(entry.decisionDetail, (detailBudget * scale).toInt().coerceAtLeast(8)))
                    .put("truncated", true)
                scale *= 0.5
            }
            return candidate
        }

        private fun truncateJsonSafe(value: String, maxUtf8Bytes: Int): String {
            if (value.toByteArray(Charsets.UTF_8).size <= maxUtf8Bytes) return value
            val suffix = "…"
            val suffixBytes = suffix.toByteArray(Charsets.UTF_8).size
            val limit = (maxUtf8Bytes - suffixBytes).coerceAtLeast(0)
            val out = StringBuilder()
            var used = 0
            var index = 0
            while (index < value.length) {
                val cp = value.codePointAt(index)
                val charCount = Character.charCount(cp)
                val encodedLen = when {
                    cp <= 0x7F -> 1
                    cp <= 0x7FF -> 2
                    cp <= 0xFFFF -> 3
                    else -> 4
                }
                if (used + encodedLen > limit) break
                out.appendCodePoint(cp)
                used += encodedLen
                index += charCount
            }
            return out.append(suffix).toString()
        }

        private fun historyExportJsonFromArray(
            afterId: Long,
            limit: Int,
            snapshotMaxId: Long,
            entryArray: JSONArray,
            count: Int,
            nextAfterId: Long?,
            hasMore: Boolean,
            truncatedCount: Int,
        ): JSONObject = result("history-export")
            .put("afterId", afterId)
            .put("limit", limit)
            .put("count", count)
            .put("snapshotMaxId", snapshotMaxId)
            .put("nextAfterId", nextAfterId ?: JSONObject.NULL)
            .put("hasMore", hasMore)
            .apply {
                if (truncatedCount > 0) put("truncatedCount", truncatedCount)
            }
            .put("entries", entryArray)

        private fun historyEntryJson(entry: NotificationHistoryEntry): JSONObject =
            JSONObject()
                .put("id", entry.id)
                .put("sourcePackage", entry.sourcePackage)
                .put("sourceLabel", entry.sourceLabel)
                .put("title", entry.title)
                .put("primaryText", entry.primaryText)
                .put("combinedText", entry.combinedText)
                .put("postedAtMillis", entry.postedAtMillis)
                .put("capturedAtMillis", entry.capturedAtMillis)
                .put("decision", entry.decision)
                .put("decisionDetail", entry.decisionDetail)
    }
}
