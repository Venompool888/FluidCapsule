package io.github.venompool888.fluidcapsule.settings

import android.content.Context
import android.content.SharedPreferences
import io.github.venompool888.fluidcapsule.history.BackupEncryption
import io.github.venompool888.fluidcapsule.history.BackupSizeLimitExceededException
import io.github.venompool888.fluidcapsule.history.NotificationHistoryBackupCodec
import io.github.venompool888.fluidcapsule.history.StrictJsonInput
import io.github.venompool888.fluidcapsule.history.StrictJsonReader
import io.github.venompool888.fluidcapsule.history.StrictJsonToken
import io.github.venompool888.fluidcapsule.history.StrictJsonWriter
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.Reader
import java.io.StringReader
import java.io.StringWriter
import java.io.Writer
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Snapshot of non-secret [UserSettings] preferences.
 * Explicitly excludes SyncConfig credentials, tokens, device keys, and server state.
 */
data class UserSettingsSnapshot(
    val capsuleSkin: String = CapsuleSkin.AUTO.storageValue,
    val dynamicColorEnabled: Boolean? = null,
    val themeMode: String = ThemeMode.SYSTEM.storageValue,
    val showOtpDirectly: Boolean = UserSettings.DEFAULT_SHOW_OTP_DIRECTLY,
    val otpOverlayEnabled: Boolean = UserSettings.DEFAULT_OTP_OVERLAY_ENABLED,
    val maskOtpClipboardPreview: Boolean = UserSettings.DEFAULT_MASK_OTP_CLIPBOARD_PREVIEW,
    val showWhitelistContent: Boolean = UserSettings.DEFAULT_SHOW_WHITELIST_CONTENT,
    val keepAliveEnabled: Boolean = UserSettings.DEFAULT_KEEP_ALIVE_ENABLED,
    val notificationHistoryEnabled: Boolean = UserSettings.DEFAULT_NOTIFICATION_HISTORY_ENABLED,
    val notificationHistorySortMode: String = UserSettings.DEFAULT_NOTIFICATION_HISTORY_SORT_MODE,
    val historyRecordNonWhitelisted: Boolean = UserSettings.DEFAULT_HISTORY_RECORD_NON_WHITELISTED,
    val capsuleDisplayDurationMinutes: Int = CapsuleDisplayDuration.defaultMinutes,
    val notificationHistoryRetentionValue: Int = HistoryRetentionPolicy.DEFAULT.value,
    val notificationHistoryRetentionUnit: String = HistoryRetentionPolicy.DEFAULT.unit.storageValue,
    val downloadCapsuleEnabled: Boolean = UserSettings.DEFAULT_DOWNLOAD_CAPSULE_ENABLED,
    val downloadRingMode: String = DownloadRingMode.PERCENT.storageValue,
) {
    fun retentionPolicy(): HistoryRetentionPolicy {
        val unit = requireNotNull(HistoryRetentionUnit.fromStorageValue(notificationHistoryRetentionUnit)) {
            "Invalid notificationHistoryRetentionUnit: '$notificationHistoryRetentionUnit'"
        }
        return HistoryRetentionPolicy(notificationHistoryRetentionValue, unit)
    }

    fun normalized(): UserSettingsSnapshot {
        val retention = retentionPolicy()
        return copy(
            capsuleSkin = CapsuleSkin.fromStorageValue(capsuleSkin).storageValue,
            themeMode = ThemeMode.fromStorageValue(themeMode).storageValue,
            notificationHistorySortMode = notificationHistorySortMode.trim().ifEmpty {
                UserSettings.DEFAULT_NOTIFICATION_HISTORY_SORT_MODE
            },
            capsuleDisplayDurationMinutes = CapsuleDisplayDuration.normalizeMinutes(capsuleDisplayDurationMinutes),
            notificationHistoryRetentionValue = retention.value,
            notificationHistoryRetentionUnit = retention.unit.storageValue,
            downloadRingMode = DownloadRingMode.fromStorageValue(downloadRingMode).storageValue,
        )
    }
}

data class SettingsBackupSnapshot(
    val appVersion: String,
    val exportedAtMillis: Long,
    val settings: UserSettingsSnapshot,
    val whitelistedPackages: List<String>,
    val otpOnlyPackages: List<String>,
    val appRules: Map<String, AppRule>,
)

enum class SettingsBackupImportMode {
    MERGE,
    REPLACE,
}

data class SettingsBackupPreview(
    val appVersion: String,
    val exportedAtMillis: Long,
    val encrypted: Boolean,
    val whitelistedPackageCount: Int,
    val otpOnlyPackageCount: Int,
    val appRuleCount: Int,
    val newWhitelistedPackageCount: Int,
    val newAppRuleCount: Int,
    val updatedAppRuleCount: Int,
    val removedWhitelistedPackageCount: Int,
    val removedAppRuleCount: Int,
)

data class SettingsBackupImportResult(
    val mode: SettingsBackupImportMode,
    val settingsUpdated: Boolean,
    val whitelistedPackagesAdded: Int,
    val whitelistedPackagesRemoved: Int,
    val otpOnlyPackagesAdded: Int,
    val otpOnlyPackagesRemoved: Int,
    val appRulesAdded: Int,
    val appRulesUpdated: Int,
    val appRulesRemoved: Int,
)

class SettingsBackupRollbackException(
    cause: Throwable,
    message: String = "Settings import failed and previous settings could not be completely restored.",
) : IOException(message, cause)

/**
 * Deterministic, versioned JSON codec for FluidCapsule settings, whitelist, and per-app rules.
 * Supports optional AEAD passphrase encryption via [BackupEncryption] (`fluidcapsule.encrypted-backup.v1`).
 */
object SettingsBackupCodec {
    const val FORMAT = "fluidcapsule.settings-backup"
    const val SCHEMA_VERSION = 1
    const val MAX_BACKUP_BYTES = 4 * 1024 * 1024
    const val MAX_PACKAGES = 5_000
    const val MAX_APP_RULES = 5_000

    private val NON_NEGATIVE_INT_REGEX = Regex("0|[1-9][0-9]*")
    private val SIGNED_INT_REGEX = Regex("-?(?:0|[1-9][0-9]*)")

    private val requiredRootFields = setOf(
        "format",
        "schemaVersion",
        "appVersion",
        "exportedAtMillis",
        "settings",
        "whitelist",
        "appRules",
    )

    private val requiredSettingsFields = setOf(
        "capsuleSkin",
        "themeMode",
        "showOtpDirectly",
        "otpOverlayEnabled",
        "maskOtpClipboardPreview",
        "showWhitelistContent",
        "keepAliveEnabled",
        "notificationHistoryEnabled",
        "notificationHistorySortMode",
        "capsuleDisplayDurationMinutes",
        "notificationHistoryRetentionValue",
        "notificationHistoryRetentionUnit",
        "downloadCapsuleEnabled",
        "downloadRingMode",
    )

    private val requiredWhitelistFields = setOf("packages", "otpOnlyPackages")

    private val requiredAppRuleFields = setOf(
        "ttlMinutes",
        "priority",
        "contentMode",
        "maxBodyChars",
        "includeKeywords",
        "excludeKeywords",
        "recordHistory",
    )

    fun isEncrypted(content: String): Boolean = BackupEncryption.isEncryptedEnvelope(content)

    fun isEncrypted(file: File): Boolean = BackupEncryption.isEncryptedEnvelope(file)

    /**
     * Serializes [snapshot] into deterministic JSON (sorted packages and app rule keys).
     * When [passphrase] is non-empty, wraps the payload in `"fluidcapsule.encrypted-backup.v1"`.
     */
    fun encode(snapshot: SettingsBackupSnapshot, passphrase: CharArray? = null): String {
        val plaintextWriter = StringWriter()
        writePlaintext(snapshot, plaintextWriter)
        val plaintext = plaintextWriter.toString()
        if (passphrase == null || passphrase.isEmpty()) {
            return plaintext
        }
        val plaintextBytes = plaintext.toByteArray(Charsets.UTF_8)
        return try {
            BackupEncryption.encryptToString(
                plaintext = plaintextBytes,
                payloadFormat = FORMAT,
                passphrase = passphrase,
            )
        } finally {
            plaintextBytes.fill(0)
        }
    }

    fun write(snapshot: SettingsBackupSnapshot, output: Writer, passphrase: CharArray? = null) {
        if (passphrase == null || passphrase.isEmpty()) {
            writePlaintext(snapshot, output)
            return
        }
        val plaintextWriter = StringWriter()
        writePlaintext(snapshot, plaintextWriter)
        val plaintextBytes = plaintextWriter.toString().toByteArray(Charsets.UTF_8)
        try {
            BackupEncryption.encryptToWriter(
                plaintext = plaintextBytes,
                payloadFormat = FORMAT,
                passphrase = passphrase,
                output = output,
            )
        } finally {
            plaintextBytes.fill(0)
        }
    }

    /**
     * Decodes a plaintext or passphrase-encrypted settings backup.
     * Fails closed on missing/wrong passphrase, cross-format replay, tampering, or malformed JSON.
     */
    fun decode(
        content: String,
        passphrase: CharArray? = null,
        nowMillis: Long = System.currentTimeMillis(),
    ): SettingsBackupSnapshot {
        if (content.length > BackupEncryption.MAX_BACKUP_FILE_BYTES) {
            throw BackupSizeLimitExceededException("Settings backup exceeds maximum allowed size")
        }
        if (isEncrypted(content)) {
            val plaintextBytes = BackupEncryption.decrypt(content, FORMAT, passphrase)
            return try {
                if (plaintextBytes.size > MAX_BACKUP_BYTES) {
                    throw BackupSizeLimitExceededException("Decrypted settings backup exceeds maximum allowed size")
                }
                NotificationHistoryBackupCodec.utf8Reader(ByteArrayInputStream(plaintextBytes)).use { reader ->
                    decodePlaintext(reader, nowMillis)
                }
            } finally {
                plaintextBytes.fill(0)
            }
        }
        if (content.toByteArray(Charsets.UTF_8).size > MAX_BACKUP_BYTES) {
            throw BackupSizeLimitExceededException("Settings backup exceeds maximum allowed size")
        }
        return decodePlaintext(StringReader(content), nowMillis)
    }

    private fun writePlaintext(snapshot: SettingsBackupSnapshot, output: Writer) {
        val normalizedSettings = snapshot.settings.normalized()
        val sortedWhitelist = snapshot.whitelistedPackages.map(String::trim).filter(String::isNotEmpty).distinct().sorted()
        val sortedOtpOnly = snapshot.otpOnlyPackages.map(String::trim).filter(String::isNotEmpty).distinct().sorted()
        val sortedRules = snapshot.appRules.entries
            .mapNotNull { (pkg, rule) -> pkg.trim().takeIf { it.isNotEmpty() }?.let { it to normalizeAppRule(rule) } }
            .sortedBy { it.first }

        StrictJsonWriter(output).use { json ->
            json.beginObject()
            json.name("format").value(FORMAT)
            json.name("schemaVersion").value(SCHEMA_VERSION)
            json.name("appVersion").value(snapshot.appVersion)
            json.name("exportedAtMillis").value(snapshot.exportedAtMillis)

            json.name("settings").beginObject()
            json.name("capsuleSkin").value(normalizedSettings.capsuleSkin)
            json.name("dynamicColorEnabled")
            if (normalizedSettings.dynamicColorEnabled == null) {
                json.nullValue()
            } else {
                json.value(normalizedSettings.dynamicColorEnabled)
            }
            json.name("themeMode").value(normalizedSettings.themeMode)
            json.name("showOtpDirectly").value(normalizedSettings.showOtpDirectly)
            json.name("otpOverlayEnabled").value(normalizedSettings.otpOverlayEnabled)
            json.name("maskOtpClipboardPreview").value(normalizedSettings.maskOtpClipboardPreview)
            json.name("showWhitelistContent").value(normalizedSettings.showWhitelistContent)
            json.name("keepAliveEnabled").value(normalizedSettings.keepAliveEnabled)
            json.name("notificationHistoryEnabled").value(normalizedSettings.notificationHistoryEnabled)
            json.name("notificationHistorySortMode").value(normalizedSettings.notificationHistorySortMode)
            json.name("historyRecordNonWhitelisted").value(normalizedSettings.historyRecordNonWhitelisted)
            json.name("capsuleDisplayDurationMinutes").value(normalizedSettings.capsuleDisplayDurationMinutes)
            json.name("notificationHistoryRetentionValue").value(normalizedSettings.notificationHistoryRetentionValue)
            json.name("notificationHistoryRetentionUnit").value(normalizedSettings.notificationHistoryRetentionUnit)
            json.name("downloadCapsuleEnabled").value(normalizedSettings.downloadCapsuleEnabled)
            json.name("downloadRingMode").value(normalizedSettings.downloadRingMode)
            json.endObject()

            json.name("whitelist").beginObject()
            json.name("packages").beginArray()
            sortedWhitelist.forEach { json.value(it) }
            json.endArray()
            json.name("otpOnlyPackages").beginArray()
            sortedOtpOnly.forEach { json.value(it) }
            json.endArray()
            json.endObject()

            json.name("appRules").beginObject()
            for ((pkg, rule) in sortedRules) {
                json.name(pkg).beginObject()
                json.name("ttlMinutes").value(rule.ttlMinutes)
                json.name("priority").value(rule.priority)
                json.name("contentMode").value(rule.contentMode)
                json.name("maxBodyChars").value(rule.maxBodyChars)
                json.name("includeKeywords").value(rule.includeKeywords)
                json.name("excludeKeywords").value(rule.excludeKeywords)
                json.name("recordHistory").value(rule.recordHistory)
                json.endObject()
            }
            json.endObject()

            json.endObject()
        }
    }

    private fun decodePlaintext(reader: Reader, nowMillis: Long): SettingsBackupSnapshot {
        val maxAllowedTimestamp = saturatingAdd(
            nowMillis,
            NotificationHistoryBackupCodec.MAX_FUTURE_TIMESTAMP_SKEW_MILLIS,
        )
        StrictJsonReader(
            input = reader,
            maxStringLength = StrictJsonInput.DEFAULT_MAX_STRING_LENGTH,
            maxNestingDepth = StrictJsonInput.DEFAULT_MAX_NESTING_DEPTH,
        ).use { json ->
            require(json.peek() == StrictJsonToken.BEGIN_OBJECT) { "Settings backup root must be a JSON object" }
            val seen = mutableSetOf<String>()
            var appVersion: String? = null
            var exportedAtMillis: Long? = null
            var settings: UserSettingsSnapshot? = null
            var whitelist: Pair<List<String>, List<String>>? = null
            var appRules: Map<String, AppRule>? = null

            json.beginObject()
            while (json.hasNextObjectEntry()) {
                val name = json.nextName()
                require(seen.add(name)) { "Settings backup contains duplicate field '$name'" }
                when (name) {
                    "format" -> require(readString(json) == FORMAT) { "Not a FluidCapsule settings backup" }
                    "schemaVersion" -> require(readNonNegativeLong(json) == SCHEMA_VERSION.toLong()) {
                        "Unsupported settings backup schema version"
                    }
                    "appVersion" -> appVersion = readString(json)
                    "exportedAtMillis" -> {
                        val value = readNonNegativeLong(json)
                        require(value <= maxAllowedTimestamp) {
                            "Settings backup exportedAtMillis is too far in the future"
                        }
                        exportedAtMillis = value
                    }
                    "settings" -> settings = readSettingsObject(json)
                    "whitelist" -> whitelist = readWhitelistObject(json)
                    "appRules" -> appRules = readAppRulesObject(json)
                    else -> json.skipValue()
                }
            }
            json.endObject()
            require(seen.containsAll(requiredRootFields)) { "Settings backup is missing required fields" }
            json.expectEndDocument()

            return SettingsBackupSnapshot(
                appVersion = appVersion!!,
                exportedAtMillis = exportedAtMillis!!,
                settings = settings!!,
                whitelistedPackages = whitelist!!.first,
                otpOnlyPackages = whitelist.second,
                appRules = appRules!!,
            )
        }
    }

    private fun readSettingsObject(json: StrictJsonReader): UserSettingsSnapshot {
        require(json.peek() == StrictJsonToken.BEGIN_OBJECT) { "Settings field must be a JSON object" }
        val seen = mutableSetOf<String>()
        var capsuleSkin = CapsuleSkin.AUTO.storageValue
        var dynamicColorEnabled: Boolean? = null
        var themeMode = ThemeMode.SYSTEM.storageValue
        var showOtpDirectly = UserSettings.DEFAULT_SHOW_OTP_DIRECTLY
        var otpOverlayEnabled = UserSettings.DEFAULT_OTP_OVERLAY_ENABLED
        var maskOtpClipboardPreview = UserSettings.DEFAULT_MASK_OTP_CLIPBOARD_PREVIEW
        var showWhitelistContent = UserSettings.DEFAULT_SHOW_WHITELIST_CONTENT
        var keepAliveEnabled = UserSettings.DEFAULT_KEEP_ALIVE_ENABLED
        var notificationHistoryEnabled = UserSettings.DEFAULT_NOTIFICATION_HISTORY_ENABLED
        var notificationHistorySortMode = UserSettings.DEFAULT_NOTIFICATION_HISTORY_SORT_MODE
        var historyRecordNonWhitelisted = UserSettings.DEFAULT_HISTORY_RECORD_NON_WHITELISTED
        var capsuleDisplayDurationMinutes = CapsuleDisplayDuration.defaultMinutes
        var retentionValue = HistoryRetentionPolicy.DEFAULT.value
        var retentionUnit = HistoryRetentionPolicy.DEFAULT.unit.storageValue
        var downloadCapsuleEnabled = UserSettings.DEFAULT_DOWNLOAD_CAPSULE_ENABLED
        var downloadRingMode = DownloadRingMode.PERCENT.storageValue

        json.beginObject()
        while (json.hasNextObjectEntry()) {
            val name = json.nextName()
            require(seen.add(name)) { "Settings section contains duplicate field '$name'" }
            when (name) {
                "capsuleSkin" -> capsuleSkin = readString(json)
                "dynamicColorEnabled" -> {
                    dynamicColorEnabled = when (json.peek()) {
                        StrictJsonToken.NULL -> {
                            json.nextNull()
                            null
                        }
                        StrictJsonToken.BOOLEAN -> json.nextBoolean()
                        else -> throw IllegalArgumentException("Expected boolean or null for dynamicColorEnabled")
                    }
                }
                "themeMode" -> themeMode = readString(json)
                "showOtpDirectly" -> showOtpDirectly = readBoolean(json)
                "otpOverlayEnabled" -> otpOverlayEnabled = readBoolean(json)
                "maskOtpClipboardPreview" -> maskOtpClipboardPreview = readBoolean(json)
                "showWhitelistContent" -> showWhitelistContent = readBoolean(json)
                "keepAliveEnabled" -> keepAliveEnabled = readBoolean(json)
                "notificationHistoryEnabled" -> notificationHistoryEnabled = readBoolean(json)
                "notificationHistorySortMode" -> notificationHistorySortMode = readString(json)
                "historyRecordNonWhitelisted" -> historyRecordNonWhitelisted = readBoolean(json)
                "capsuleDisplayDurationMinutes" -> capsuleDisplayDurationMinutes = readSignedInt(json)
                "notificationHistoryRetentionValue" -> retentionValue = readSignedInt(json)
                "notificationHistoryRetentionUnit" -> retentionUnit = readString(json)
                "downloadCapsuleEnabled" -> downloadCapsuleEnabled = readBoolean(json)
                "downloadRingMode" -> downloadRingMode = readString(json)
                else -> json.skipValue()
            }
        }
        json.endObject()
        require(seen.containsAll(requiredSettingsFields)) { "Settings section is missing required fields" }

        val snapshot = UserSettingsSnapshot(
            capsuleSkin = capsuleSkin,
            dynamicColorEnabled = dynamicColorEnabled,
            themeMode = themeMode,
            showOtpDirectly = showOtpDirectly,
            otpOverlayEnabled = otpOverlayEnabled,
            maskOtpClipboardPreview = maskOtpClipboardPreview,
            showWhitelistContent = showWhitelistContent,
            keepAliveEnabled = keepAliveEnabled,
            notificationHistoryEnabled = notificationHistoryEnabled,
            notificationHistorySortMode = notificationHistorySortMode,
            historyRecordNonWhitelisted = historyRecordNonWhitelisted,
            capsuleDisplayDurationMinutes = capsuleDisplayDurationMinutes,
            notificationHistoryRetentionValue = retentionValue,
            notificationHistoryRetentionUnit = retentionUnit,
            downloadCapsuleEnabled = downloadCapsuleEnabled,
            downloadRingMode = downloadRingMode,
        )
        // Validates retentionPolicy invariant strictly (unit & value compatibility).
        return snapshot.normalized()
    }

    private fun readWhitelistObject(json: StrictJsonReader): Pair<List<String>, List<String>> {
        require(json.peek() == StrictJsonToken.BEGIN_OBJECT) { "Whitelist section must be a JSON object" }
        val seen = mutableSetOf<String>()
        var packages = emptyList<String>()
        var otpOnly = emptyList<String>()
        json.beginObject()
        while (json.hasNextObjectEntry()) {
            val name = json.nextName()
            require(seen.add(name)) { "Whitelist section contains duplicate field '$name'" }
            when (name) {
                "packages" -> packages = readPackageArray(json)
                "otpOnlyPackages" -> otpOnly = readPackageArray(json)
                else -> json.skipValue()
            }
        }
        json.endObject()
        require(seen.containsAll(requiredWhitelistFields)) { "Whitelist section is missing required fields" }
        return packages to otpOnly
    }

    private fun readPackageArray(json: StrictJsonReader): List<String> {
        require(json.peek() == StrictJsonToken.BEGIN_ARRAY) { "Expected JSON array of package names" }
        val result = linkedSetOf<String>()
        json.beginArray()
        while (json.hasNextArrayElement()) {
            require(result.size < MAX_PACKAGES) { "Whitelist package count exceeds limit ($MAX_PACKAGES)" }
            val pkg = readString(json).trim()
            require(pkg.isNotEmpty() && pkg.length <= 256) { "Invalid package name in whitelist backup" }
            result += pkg
        }
        json.endArray()
        return result.sorted()
    }

    private fun readAppRulesObject(json: StrictJsonReader): Map<String, AppRule> {
        require(json.peek() == StrictJsonToken.BEGIN_OBJECT) { "appRules section must be a JSON object" }
        val result = linkedMapOf<String, AppRule>()
        json.beginObject()
        while (json.hasNextObjectEntry()) {
            require(result.size < MAX_APP_RULES) { "App rule count exceeds limit ($MAX_APP_RULES)" }
            val rawPackage = json.nextName()
            val pkg = rawPackage.trim()
            require(pkg.isNotEmpty() && pkg.length <= 256) { "Invalid package name in appRules backup" }
            require(pkg !in result) { "Duplicate app rule for package '$pkg'" }
            result[pkg] = readSingleAppRule(json)
        }
        json.endObject()
        return result.toSortedMap()
    }

    private fun readSingleAppRule(json: StrictJsonReader): AppRule {
        require(json.peek() == StrictJsonToken.BEGIN_OBJECT) { "App rule entry must be a JSON object" }
        val seen = mutableSetOf<String>()
        var ttlMinutes = 0
        var priority = 0
        var contentMode = AppRule.CONTENT_INHERIT
        var maxBodyChars = AppRule.DEFAULT_MAX_BODY_CHARS
        var includeKeywords = ""
        var excludeKeywords = ""
        var recordHistory = true

        json.beginObject()
        while (json.hasNextObjectEntry()) {
            val name = json.nextName()
            require(seen.add(name)) { "App rule contains duplicate field '$name'" }
            when (name) {
                "ttlMinutes" -> ttlMinutes = readSignedInt(json)
                "priority" -> priority = readSignedInt(json)
                "contentMode" -> contentMode = readString(json)
                "maxBodyChars" -> maxBodyChars = readSignedInt(json)
                "includeKeywords" -> includeKeywords = readString(json)
                "excludeKeywords" -> excludeKeywords = readString(json)
                "recordHistory" -> recordHistory = readBoolean(json)
                else -> json.skipValue()
            }
        }
        json.endObject()
        require(seen.containsAll(requiredAppRuleFields)) { "App rule is missing required fields" }
        return normalizeAppRule(
            AppRule(
                ttlMinutes = ttlMinutes,
                priority = priority,
                contentMode = contentMode,
                maxBodyChars = maxBodyChars,
                includeKeywords = includeKeywords,
                excludeKeywords = excludeKeywords,
                recordHistory = recordHistory,
            ),
        )
    }

    private fun readString(json: StrictJsonReader): String {
        require(json.peek() == StrictJsonToken.STRING) { "Expected string field in settings backup" }
        return json.nextString()
    }

    private fun readBoolean(json: StrictJsonReader): Boolean {
        require(json.peek() == StrictJsonToken.BOOLEAN) { "Expected boolean field in settings backup" }
        return json.nextBoolean()
    }

    private fun readNonNegativeLong(json: StrictJsonReader): Long {
        require(json.peek() == StrictJsonToken.NUMBER) { "Expected non-negative integer in settings backup" }
        val raw = json.nextNumberRaw()
        require(NON_NEGATIVE_INT_REGEX.matches(raw)) { "Settings backup integer must be non-negative" }
        return requireNotNull(raw.toLongOrNull()) { "Settings backup integer out of range" }
    }

    private fun readSignedInt(json: StrictJsonReader): Int {
        require(json.peek() == StrictJsonToken.NUMBER) { "Expected integer in settings backup" }
        val raw = json.nextNumberRaw()
        require(SIGNED_INT_REGEX.matches(raw)) { "Expected integer in settings backup" }
        return requireNotNull(raw.toIntOrNull()) { "Settings backup integer out of range" }
    }

    private fun saturatingAdd(a: Long, b: Long): Long =
        if (b > 0 && a > Long.MAX_VALUE - b) Long.MAX_VALUE else a + b

    internal fun normalizeAppRule(rule: AppRule): AppRule {
        val normalizedTtl = if (rule.ttlMinutes <= 0) 0 else rule.ttlMinutes.coerceIn(1, 30)
        val normalizedMode = when (rule.contentMode.lowercase()) {
            AppRule.CONTENT_SHOW -> AppRule.CONTENT_SHOW
            AppRule.CONTENT_HIDE -> AppRule.CONTENT_HIDE
            else -> AppRule.CONTENT_INHERIT
        }
        return rule.copy(
            ttlMinutes = normalizedTtl,
            priority = rule.priority.coerceIn(-1, 1),
            contentMode = normalizedMode,
            maxBodyChars = rule.maxBodyChars.coerceIn(20, 500),
        )
    }
}

/**
 * Coordinates snapshot capture, preview calculation, and atomic merge/replace restoration
 * across `UserSettings`, `NotificationWhitelist`, and `AppRuleStore` with rollback on failure.
 * Never reads or modifies `SyncConfig` (`sms_sync`) or any secret credentials.
 */
object SettingsBackupStore {
    private const val WHITELIST_PREFS = "notification_whitelist"
    private const val WHITELIST_KEY_PACKAGES = "packages"
    private const val WHITELIST_KEY_OTP_ONLY = "otp_only_packages"
    private const val APP_RULES_PREFS = "app_rules"

    private val backupLock = ReentrantLock()

    fun capture(
        context: Context,
        appVersion: String,
        exportedAtMillis: Long = System.currentTimeMillis(),
    ): SettingsBackupSnapshot = backupLock.withLock {
        val appContext = context.applicationContext
        capture(
            settingsPrefs = appContext.getSharedPreferences(UserSettings.PREFS, Context.MODE_PRIVATE),
            whitelistPrefs = appContext.getSharedPreferences(WHITELIST_PREFS, Context.MODE_PRIVATE),
            rulesPrefs = appContext.getSharedPreferences(APP_RULES_PREFS, Context.MODE_PRIVATE),
            appVersion = appVersion,
            exportedAtMillis = exportedAtMillis,
        )
    }

    fun exportToString(
        context: Context,
        appVersion: String,
        exportedAtMillis: Long = System.currentTimeMillis(),
        passphrase: CharArray? = null,
    ): String {
        val snapshot = capture(context, appVersion, exportedAtMillis)
        return SettingsBackupCodec.encode(snapshot, passphrase)
    }

    fun exportToWriter(
        context: Context,
        output: Writer,
        appVersion: String,
        exportedAtMillis: Long = System.currentTimeMillis(),
        passphrase: CharArray? = null,
    ): SettingsBackupSnapshot {
        val snapshot = capture(context, appVersion, exportedAtMillis)
        SettingsBackupCodec.write(snapshot, output, passphrase)
        return snapshot
    }

    fun preview(
        context: Context,
        content: String,
        mode: SettingsBackupImportMode,
        passphrase: CharArray? = null,
        nowMillis: Long = System.currentTimeMillis(),
    ): SettingsBackupPreview {
        val encrypted = SettingsBackupCodec.isEncrypted(content)
        val snapshot = SettingsBackupCodec.decode(content, passphrase, nowMillis)
        return preview(context, snapshot, mode, encrypted)
    }

    fun preview(
        context: Context,
        snapshot: SettingsBackupSnapshot,
        mode: SettingsBackupImportMode,
        encrypted: Boolean = false,
    ): SettingsBackupPreview = backupLock.withLock {
        val appContext = context.applicationContext
        preview(
            settingsPrefs = appContext.getSharedPreferences(UserSettings.PREFS, Context.MODE_PRIVATE),
            whitelistPrefs = appContext.getSharedPreferences(WHITELIST_PREFS, Context.MODE_PRIVATE),
            rulesPrefs = appContext.getSharedPreferences(APP_RULES_PREFS, Context.MODE_PRIVATE),
            snapshot = snapshot,
            mode = mode,
            encrypted = encrypted,
        )
    }

    fun importFromString(
        context: Context,
        content: String,
        mode: SettingsBackupImportMode,
        passphrase: CharArray? = null,
        nowMillis: Long = System.currentTimeMillis(),
    ): SettingsBackupImportResult {
        val snapshot = SettingsBackupCodec.decode(content, passphrase, nowMillis)
        return importSnapshot(context, snapshot, mode)
    }

    fun importSnapshot(
        context: Context,
        snapshot: SettingsBackupSnapshot,
        mode: SettingsBackupImportMode,
    ): SettingsBackupImportResult = backupLock.withLock {
        val appContext = context.applicationContext
        importSnapshot(
            settingsPrefs = appContext.getSharedPreferences(UserSettings.PREFS, Context.MODE_PRIVATE),
            whitelistPrefs = appContext.getSharedPreferences(WHITELIST_PREFS, Context.MODE_PRIVATE),
            rulesPrefs = appContext.getSharedPreferences(APP_RULES_PREFS, Context.MODE_PRIVATE),
            snapshot = snapshot,
            mode = mode,
        )
    }

    internal fun capture(
        settingsPrefs: SharedPreferences,
        whitelistPrefs: SharedPreferences,
        rulesPrefs: SharedPreferences,
        appVersion: String,
        exportedAtMillis: Long,
    ): SettingsBackupSnapshot {
        val settings = UserSettings.readBackupSnapshot(settingsPrefs)
        val whitelisted = whitelistPrefs.getStringSet(WHITELIST_KEY_PACKAGES, emptySet())
            ?.map(String::trim)?.filter(String::isNotEmpty)?.distinct()?.sorted().orEmpty()
        val otpOnly = whitelistPrefs.getStringSet(WHITELIST_KEY_OTP_ONLY, emptySet())
            ?.map(String::trim)?.filter(String::isNotEmpty)?.distinct()?.sorted().orEmpty()
        val rules = readAppRules(rulesPrefs)
        return SettingsBackupSnapshot(
            appVersion = appVersion,
            exportedAtMillis = exportedAtMillis,
            settings = settings,
            whitelistedPackages = whitelisted,
            otpOnlyPackages = otpOnly,
            appRules = rules,
        )
    }

    internal fun preview(
        settingsPrefs: SharedPreferences,
        whitelistPrefs: SharedPreferences,
        rulesPrefs: SharedPreferences,
        snapshot: SettingsBackupSnapshot,
        mode: SettingsBackupImportMode,
        encrypted: Boolean = false,
    ): SettingsBackupPreview {
        val current = capture(settingsPrefs, whitelistPrefs, rulesPrefs, snapshot.appVersion, snapshot.exportedAtMillis)
        val currentWhitelist = current.whitelistedPackages.toSet()
        val incomingWhitelist = snapshot.whitelistedPackages.map(String::trim).filter(String::isNotEmpty).toSet()
        val incomingRules = normalizeIncomingRules(snapshot.appRules)

        val newWhitelistCount = (incomingWhitelist - currentWhitelist).size
        val removedWhitelistCount = if (mode == SettingsBackupImportMode.REPLACE) {
            (currentWhitelist - incomingWhitelist).size
        } else {
            0
        }
        val newRuleCount = incomingRules.keys.count { it !in current.appRules }
        val updatedRuleCount = incomingRules.count { (pkg, rule) ->
            pkg in current.appRules && current.appRules[pkg] != rule
        }
        val removedRuleCount = if (mode == SettingsBackupImportMode.REPLACE) {
            current.appRules.keys.count { it !in incomingRules }
        } else {
            0
        }
        return SettingsBackupPreview(
            appVersion = snapshot.appVersion,
            exportedAtMillis = snapshot.exportedAtMillis,
            encrypted = encrypted,
            whitelistedPackageCount = incomingWhitelist.size,
            otpOnlyPackageCount = snapshot.otpOnlyPackages.map(String::trim).filter(String::isNotEmpty).distinct().size,
            appRuleCount = incomingRules.size,
            newWhitelistedPackageCount = newWhitelistCount,
            newAppRuleCount = newRuleCount,
            updatedAppRuleCount = updatedRuleCount,
            removedWhitelistedPackageCount = removedWhitelistCount,
            removedAppRuleCount = removedRuleCount,
        )
    }

    internal fun importSnapshot(
        settingsPrefs: SharedPreferences,
        whitelistPrefs: SharedPreferences,
        rulesPrefs: SharedPreferences,
        snapshot: SettingsBackupSnapshot,
        mode: SettingsBackupImportMode,
    ): SettingsBackupImportResult {
        val normalizedSettings = snapshot.settings.normalized()
        val previous = capture(settingsPrefs, whitelistPrefs, rulesPrefs, snapshot.appVersion, snapshot.exportedAtMillis)

        val prevWhitelist = previous.whitelistedPackages.toSet()
        val prevOtpOnly = previous.otpOnlyPackages.toSet()
        val prevRules = previous.appRules

        val incomingWhitelist = snapshot.whitelistedPackages.map(String::trim).filter(String::isNotEmpty).toSet()
        val incomingOtpOnly = snapshot.otpOnlyPackages.map(String::trim).filter(String::isNotEmpty).toSet()
        val incomingRules = normalizeIncomingRules(snapshot.appRules)

        val finalWhitelist: Set<String>
        val finalOtpOnly: Set<String>
        val finalRules: Map<String, AppRule>
        val whitelistRemoved: Int
        val otpOnlyRemoved: Int
        val rulesRemoved: Int

        when (mode) {
            SettingsBackupImportMode.REPLACE -> {
                finalWhitelist = incomingWhitelist
                finalOtpOnly = incomingOtpOnly
                finalRules = incomingRules
                whitelistRemoved = (prevWhitelist - incomingWhitelist).size
                otpOnlyRemoved = (prevOtpOnly - incomingOtpOnly).size
                rulesRemoved = prevRules.keys.count { it !in incomingRules }
            }
            SettingsBackupImportMode.MERGE -> {
                finalWhitelist = prevWhitelist + incomingWhitelist
                finalOtpOnly = prevOtpOnly + incomingOtpOnly
                finalRules = prevRules + incomingRules
                whitelistRemoved = 0
                otpOnlyRemoved = 0
                rulesRemoved = 0
            }
        }

        val whitelistAdded = (incomingWhitelist - prevWhitelist).size
        val otpOnlyAdded = (incomingOtpOnly - prevOtpOnly).size
        val rulesAdded = incomingRules.keys.count { it !in prevRules }
        val rulesUpdated = incomingRules.count { (pkg, rule) -> pkg in prevRules && prevRules[pkg] != rule }
        val settingsChanged = previous.settings != normalizedSettings

        var wroteSettings = false
        var wroteWhitelist = false
        var wroteRules = false

        try {
            if (!UserSettings.writeBackupSnapshotCommit(settingsPrefs, normalizedSettings)) {
                throw IOException("Failed to persist UserSettings during backup restore")
            }
            wroteSettings = true

            if (!writeWhitelistCommit(whitelistPrefs, finalWhitelist, finalOtpOnly)) {
                throw IOException("Failed to persist NotificationWhitelist during backup restore")
            }
            wroteWhitelist = true

            if (!writeAppRulesCommit(rulesPrefs, finalRules, replaceExisting = mode == SettingsBackupImportMode.REPLACE)) {
                throw IOException("Failed to persist AppRuleStore during backup restore")
            }
            wroteRules = true
        } catch (error: Exception) {
            var rollbackOk = true
            if (wroteRules) {
                rollbackOk = rollbackOk && writeAppRulesCommit(rulesPrefs, prevRules, replaceExisting = true)
            }
            if (wroteWhitelist) {
                rollbackOk = rollbackOk && writeWhitelistCommit(whitelistPrefs, prevWhitelist, prevOtpOnly)
            }
            if (wroteSettings) {
                rollbackOk = rollbackOk && UserSettings.writeBackupSnapshotCommit(settingsPrefs, previous.settings)
            }
            if (!rollbackOk) {
                throw SettingsBackupRollbackException(error)
            }
            throw error
        }

        return SettingsBackupImportResult(
            mode = mode,
            settingsUpdated = settingsChanged,
            whitelistedPackagesAdded = whitelistAdded,
            whitelistedPackagesRemoved = whitelistRemoved,
            otpOnlyPackagesAdded = otpOnlyAdded,
            otpOnlyPackagesRemoved = otpOnlyRemoved,
            appRulesAdded = rulesAdded,
            appRulesUpdated = rulesUpdated,
            appRulesRemoved = rulesRemoved,
        )
    }

    private fun readAppRules(rulesPrefs: SharedPreferences): Map<String, AppRule> {
        val result = sortedMapOf<String, AppRule>()
        for ((pkg, raw) in rulesPrefs.all) {
            val rawString = raw as? String ?: continue
            val trimmedPkg = pkg.trim()
            if (trimmedPkg.isEmpty()) continue
            val parsed = runCatching {
                val json = JSONObject(rawString)
                SettingsBackupCodec.normalizeAppRule(
                    AppRule(
                        ttlMinutes = json.optInt("ttlMinutes", 0),
                        priority = json.optInt("priority", 0),
                        contentMode = json.optString("contentMode", AppRule.CONTENT_INHERIT),
                        maxBodyChars = json.optInt("maxBodyChars", AppRule.DEFAULT_MAX_BODY_CHARS),
                        includeKeywords = json.optString("includeKeywords", ""),
                        excludeKeywords = json.optString("excludeKeywords", ""),
                        recordHistory = json.optBoolean("recordHistory", true),
                    ),
                )
            }.getOrNull() ?: continue
            result[trimmedPkg] = parsed
        }
        return result
    }

    private fun normalizeIncomingRules(rules: Map<String, AppRule>): Map<String, AppRule> {
        val result = sortedMapOf<String, AppRule>()
        for ((pkg, rule) in rules) {
            val trimmed = pkg.trim()
            if (trimmed.isNotEmpty()) {
                result[trimmed] = SettingsBackupCodec.normalizeAppRule(rule)
            }
        }
        return result
    }

    private fun writeWhitelistCommit(
        whitelistPrefs: SharedPreferences,
        packages: Set<String>,
        otpOnlyPackages: Set<String>,
    ): Boolean = whitelistPrefs.edit()
        .putStringSet(WHITELIST_KEY_PACKAGES, packages.toSet())
        .putStringSet(WHITELIST_KEY_OTP_ONLY, otpOnlyPackages.toSet())
        .commit()

    private fun writeAppRulesCommit(
        rulesPrefs: SharedPreferences,
        rules: Map<String, AppRule>,
        replaceExisting: Boolean,
    ): Boolean {
        val editor = rulesPrefs.edit()
        if (replaceExisting) {
            editor.clear()
        }
        for ((pkg, rule) in rules) {
            val normalized = SettingsBackupCodec.normalizeAppRule(rule)
            val json = JSONObject()
                .put("ttlMinutes", normalized.ttlMinutes)
                .put("priority", normalized.priority)
                .put("contentMode", normalized.contentMode)
                .put("maxBodyChars", normalized.maxBodyChars)
                .put("includeKeywords", normalized.includeKeywords)
                .put("excludeKeywords", normalized.excludeKeywords)
                .put("recordHistory", normalized.recordHistory)
            editor.putString(pkg, json.toString())
        }
        return editor.commit()
    }
}
