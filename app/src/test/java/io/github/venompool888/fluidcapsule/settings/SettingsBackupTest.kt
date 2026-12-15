package io.github.venompool888.fluidcapsule.settings

import android.content.SharedPreferences
import io.github.venompool888.fluidcapsule.history.BackupDecryptionException
import io.github.venompool888.fluidcapsule.history.BackupPassphraseRequiredException
import io.github.venompool888.fluidcapsule.history.NotificationHistoryBackupCodec
import io.github.venompool888.fluidcapsule.history.NotificationHistoryBackupEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.io.StringWriter

class SettingsBackupTest {
    private val fixedNow = 1_800_000_000_000L
    private val sampleSnapshot = SettingsBackupSnapshot(
        appVersion = "1.7.1",
        exportedAtMillis = fixedNow,
        settings = UserSettingsSnapshot(
            capsuleSkin = CapsuleSkin.PIXEL_MINIMAL.storageValue,
            dynamicColorEnabled = true,
            themeMode = ThemeMode.DARK.storageValue,
            showOtpDirectly = false,
            otpOverlayEnabled = true,
            maskOtpClipboardPreview = true,
            showWhitelistContent = false,
            keepAliveEnabled = true,
            notificationHistoryEnabled = true,
            notificationHistorySortMode = "app_count",
            historyRecordNonWhitelisted = false,
            capsuleDisplayDurationMinutes = 12,
            notificationHistoryRetentionValue = 3,
            notificationHistoryRetentionUnit = HistoryRetentionUnit.MONTHS.storageValue,
            downloadCapsuleEnabled = false,
            downloadRingMode = DownloadRingMode.SIZE.storageValue,
        ),
        whitelistedPackages = listOf("com.example.chat", "com.example.bank"),
        otpOnlyPackages = listOf("com.example.bank"),
        appRules = mapOf(
            "com.example.chat" to AppRule(
                ttlMinutes = 10,
                priority = -1,
                contentMode = AppRule.CONTENT_HIDE,
                maxBodyChars = 140,
                includeKeywords = "验证码, code",
                excludeKeywords = "广告, promo",
                recordHistory = false,
            ),
            "com.example.bank" to AppRule(
                ttlMinutes = 5,
                priority = 1,
                contentMode = AppRule.CONTENT_SHOW,
                maxBodyChars = 220,
                includeKeywords = "OTP",
                excludeKeywords = "",
                recordHistory = true,
            ),
        ),
    )

    // ---- UserSettings Privacy Defaults ----

    @Test
    fun userSettingsPrivacyDefaultsMaskOtpTrueAndNonWhitelistedFalseWhilePreservingExplicitValues() {
        val prefs = FakeSharedPreferences()

        // Fresh install defaults: clipboard masking ON, non-whitelisted history capture OFF.
        assertTrue(UserSettings.maskOtpClipboardPreview(prefs))
        assertFalse(UserSettings.historyRecordNonWhitelisted(prefs))

        // Explicit user opt-out of clipboard masking is preserved.
        UserSettings.setMaskOtpClipboardPreview(prefs, false)
        assertFalse(UserSettings.maskOtpClipboardPreview(prefs))
        UserSettings.setMaskOtpClipboardPreview(prefs, true)
        assertTrue(UserSettings.maskOtpClipboardPreview(prefs))

        // Explicit user opt-in of non-whitelisted history capture is preserved.
        UserSettings.setHistoryRecordNonWhitelisted(prefs, true)
        assertTrue(UserSettings.historyRecordNonWhitelisted(prefs))
        UserSettings.setHistoryRecordNonWhitelisted(prefs, false)
        assertFalse(UserSettings.historyRecordNonWhitelisted(prefs))
    }

    // ---- SettingsBackupCodec Round-Trip, Determinism, Encryption & Validation ----

    @Test
    fun plaintextRoundTripIsDeterministicAndExcludesAllSyncSecrets() {
        val reordered = sampleSnapshot.copy(
            whitelistedPackages = sampleSnapshot.whitelistedPackages.reversed(),
            appRules = linkedMapOf(
                "com.example.bank" to sampleSnapshot.appRules.getValue("com.example.bank"),
                "com.example.chat" to sampleSnapshot.appRules.getValue("com.example.chat"),
            ),
        )

        val encodedA = SettingsBackupCodec.encode(sampleSnapshot)
        val encodedB = SettingsBackupCodec.encode(reordered)
        assertEquals(encodedA, encodedB)
        assertFalse(SettingsBackupCodec.isEncrypted(encodedA))

        // Explicitly verify no SyncConfig / secret keys ever appear in exported JSON.
        val forbiddenTokens = listOf(
            "token_ciphertext", "token_iv", "deviceToken", "sms_sync",
            "password", "privateKey", "publicKey", "secret",
        )
        for (forbidden in forbiddenTokens) {
            assertFalse("Unexpected secret token '$forbidden' in settings backup", encodedA.contains(forbidden, ignoreCase = true))
        }

        val decoded = SettingsBackupCodec.decode(encodedA, nowMillis = fixedNow)
        assertEquals(sampleSnapshot.appVersion, decoded.appVersion)
        assertEquals(sampleSnapshot.exportedAtMillis, decoded.exportedAtMillis)
        assertEquals(sampleSnapshot.settings, decoded.settings)
        assertEquals(listOf("com.example.bank", "com.example.chat"), decoded.whitelistedPackages)
        assertEquals(listOf("com.example.bank"), decoded.otpOnlyPackages)
        assertEquals(sampleSnapshot.appRules, decoded.appRules)
    }

    @Test
    fun preservesNullDynamicColorAndForeverRetentionPolicy() {
        val withNullDynamic = sampleSnapshot.copy(
            settings = sampleSnapshot.settings.copy(
                dynamicColorEnabled = null,
                notificationHistoryRetentionValue = 0,
                notificationHistoryRetentionUnit = HistoryRetentionUnit.FOREVER.storageValue,
            ),
        )
        val decoded = SettingsBackupCodec.decode(SettingsBackupCodec.encode(withNullDynamic), nowMillis = fixedNow)
        assertNull(decoded.settings.dynamicColorEnabled)
        assertEquals(HistoryRetentionPolicy(0, HistoryRetentionUnit.FOREVER), decoded.settings.retentionPolicy())
    }

    @Test
    fun encryptedRoundTripAndWrongPassphraseAndCrossTypeReplayRejection() {
        val passphrase = "strong-settings-passphrase".toCharArray()
        val encrypted = SettingsBackupCodec.encode(sampleSnapshot, passphrase)

        assertTrue(SettingsBackupCodec.isEncrypted(encrypted))
        assertFalse(encrypted.contains("com.example.bank"))
        assertFalse(encrypted.contains("验证码"))

        val decoded = SettingsBackupCodec.decode(encrypted, passphrase, fixedNow)
        assertEquals(sampleSnapshot.settings, decoded.settings)
        assertEquals(listOf("com.example.bank", "com.example.chat"), decoded.whitelistedPackages)
        assertEquals(sampleSnapshot.appRules, decoded.appRules)

        // Missing passphrase -> BackupPassphraseRequiredException.
        assertThrows(BackupPassphraseRequiredException::class.java) {
            SettingsBackupCodec.decode(encrypted, null, fixedNow)
        }

        // Wrong passphrase -> BackupDecryptionException.
        assertThrows(BackupDecryptionException::class.java) {
            SettingsBackupCodec.decode(encrypted, "wrong-passphrase".toCharArray(), fixedNow)
        }

        // Cross-format replay: an encrypted History backup MUST NOT decrypt as a Settings backup.
        val historyEntry = NotificationHistoryBackupEntry(
            "id-1", "a".repeat(64), "com.pkg", "App", "t", "p", "c", 100L, 200L, "CAPTURED", "",
        )
        val encryptedHistory = StringWriter().also {
            NotificationHistoryBackupCodec.writeEncrypted(it, "1.7.1", fixedNow, sequenceOf(historyEntry), passphrase)
        }.toString()
        assertThrows(BackupDecryptionException::class.java) {
            SettingsBackupCodec.decode(encryptedHistory, passphrase, fixedNow)
        }
    }

    @Test
    fun rejectsMalformedSettingsBackupInputs() {
        val good = SettingsBackupCodec.encode(sampleSnapshot)
        val tooFarFuture = fixedNow + NotificationHistoryBackupCodec.MAX_FUTURE_TIMESTAMP_SKEW_MILLIS + 1L

        val badInputs = listOf(
            "not-json",
            "$good {}",
            good.dropLast(5),
            good.replace(SettingsBackupCodec.FORMAT, "other.format"),
            good.replace("\"schemaVersion\": 1", "\"schemaVersion\": 2"),
            good.replace("\"exportedAtMillis\": $fixedNow", "\"exportedAtMillis\": $tooFarFuture"),
            good.replace("\"exportedAtMillis\": $fixedNow", "\"exportedAtMillis\": -1"),
            good.replace("\"showOtpDirectly\": false", "\"showOtpDirectly\": \"false\""),
            good.replace("\"ttlMinutes\": 5", "\"ttlMinutes\": \"5\""),
            good.replace("\"notificationHistoryRetentionUnit\": \"months\"", "\"notificationHistoryRetentionUnit\": \"weeks\""),
            good.replace("\"notificationHistoryRetentionUnit\": \"months\"", "\"notificationHistoryRetentionUnit\": \"forever\""),
            good.replace("\"com.example.bank\",", "\"   \","),
            good.replace("\"schemaVersion\": 1,", "\"schemaVersion\": 1, \"schemaVersion\": 1,"),
            good.replace("\"appVersion\": \"1.7.1\",", "\"appVersion\": \"1.7.1\", \"ext\": \"bad\\q\","),
            good.replace("\"appVersion\": \"1.7.1\",", "\"appVersion\": \"1.7.1\", \"ext\": ${"[".repeat(32)}${"]".repeat(32)},"),
            good.replace("\"whitelist\": {", "\"missing\": {"),
        )
        for (bad in badInputs) {
            assertThrows("Expected rejection for malformed settings backup", Exception::class.java) {
                SettingsBackupCodec.decode(bad, nowMillis = fixedNow)
            }
        }
    }

    // ---- SettingsBackupStore Atomic MERGE, REPLACE, Preview & Rollback ----

    @Test
    fun mergeModePreservesExistingEntriesAndReportsExactPreviewAndResultCounts() {
        val settingsPrefs = FakeSharedPreferences()
        val whitelistPrefs = FakeSharedPreferences()
        val rulesPrefs = FakeSharedPreferences()
        val syncPrefs = FakeSharedPreferences().apply {
            edit().putString("server", "https://relay.example").putString("token_ciphertext", "secret-ct").commit()
        }

        // Seed existing local state.
        whitelistPrefs.edit()
            .putStringSet("packages", setOf("com.existing.app", "com.example.bank"))
            .putStringSet("otp_only_packages", setOf("com.existing.otp"))
            .commit()
        SettingsBackupStore.importSnapshot(
            settingsPrefs,
            whitelistPrefs,
            rulesPrefs,
            SettingsBackupSnapshot(
                appVersion = "1.7.0",
                exportedAtMillis = fixedNow - 10_000L,
                settings = UserSettingsSnapshot(maskOtpClipboardPreview = false),
                whitelistedPackages = listOf("com.existing.app", "com.example.bank"),
                otpOnlyPackages = listOf("com.existing.otp"),
                appRules = mapOf(
                    "com.existing.app" to AppRule(ttlMinutes = 3),
                    "com.example.bank" to AppRule(ttlMinutes = 2), // will be updated
                ),
            ),
            SettingsBackupImportMode.REPLACE,
        )

        val preview = SettingsBackupStore.preview(
            settingsPrefs, whitelistPrefs, rulesPrefs, sampleSnapshot, SettingsBackupImportMode.MERGE, encrypted = true,
        )
        assertTrue(preview.encrypted)
        assertEquals(2, preview.whitelistedPackageCount)
        assertEquals(1, preview.newWhitelistedPackageCount) // com.example.chat
        assertEquals(0, preview.removedWhitelistedPackageCount)
        assertEquals(1, preview.newAppRuleCount) // com.example.chat
        assertEquals(1, preview.updatedAppRuleCount) // com.example.bank (ttl 2 -> 5)
        assertEquals(0, preview.removedAppRuleCount)

        val result = SettingsBackupStore.importSnapshot(
            settingsPrefs, whitelistPrefs, rulesPrefs, sampleSnapshot, SettingsBackupImportMode.MERGE,
        )
        assertEquals(SettingsBackupImportMode.MERGE, result.mode)
        assertTrue(result.settingsUpdated)
        assertEquals(1, result.whitelistedPackagesAdded)
        assertEquals(0, result.whitelistedPackagesRemoved)
        assertEquals(1, result.otpOnlyPackagesAdded)
        assertEquals(0, result.otpOnlyPackagesRemoved)
        assertEquals(1, result.appRulesAdded)
        assertEquals(1, result.appRulesUpdated)
        assertEquals(0, result.appRulesRemoved)

        val after = SettingsBackupStore.capture(settingsPrefs, whitelistPrefs, rulesPrefs, "1.7.1", fixedNow)
        assertEquals(listOf("com.example.bank", "com.example.chat", "com.existing.app"), after.whitelistedPackages)
        assertEquals(listOf("com.example.bank", "com.existing.otp"), after.otpOnlyPackages)
        assertEquals(3, after.appRules.size)
        assertEquals(3, after.appRules.getValue("com.existing.app").ttlMinutes)
        assertEquals(5, after.appRules.getValue("com.example.bank").ttlMinutes)
        assertEquals(sampleSnapshot.settings, after.settings)

        // SyncConfig prefs untouched.
        assertEquals("https://relay.example", syncPrefs.getString("server", null))
        assertEquals("secret-ct", syncPrefs.getString("token_ciphertext", null))
    }

    @Test
    fun replaceModeRemovesStalePackagesAndRulesAndMatchesPreviewCounts() {
        val settingsPrefs = FakeSharedPreferences()
        val whitelistPrefs = FakeSharedPreferences()
        val rulesPrefs = FakeSharedPreferences()

        SettingsBackupStore.importSnapshot(
            settingsPrefs,
            whitelistPrefs,
            rulesPrefs,
            SettingsBackupSnapshot(
                appVersion = "1.7.0",
                exportedAtMillis = fixedNow - 10_000L,
                settings = UserSettingsSnapshot(),
                whitelistedPackages = listOf("com.old.one", "com.old.two", "com.example.bank"),
                otpOnlyPackages = listOf("com.old.one"),
                appRules = mapOf(
                    "com.old.one" to AppRule(ttlMinutes = 4),
                    "com.example.bank" to AppRule(ttlMinutes = 5, priority = 1, contentMode = AppRule.CONTENT_SHOW, maxBodyChars = 220, includeKeywords = "OTP", excludeKeywords = "", recordHistory = true),
                ),
            ),
            SettingsBackupImportMode.REPLACE,
        )

        val preview = SettingsBackupStore.preview(
            settingsPrefs, whitelistPrefs, rulesPrefs, sampleSnapshot, SettingsBackupImportMode.REPLACE,
        )
        assertEquals(1, preview.newWhitelistedPackageCount) // com.example.chat
        assertEquals(2, preview.removedWhitelistedPackageCount) // com.old.one, com.old.two
        assertEquals(1, preview.newAppRuleCount) // com.example.chat
        assertEquals(0, preview.updatedAppRuleCount) // com.example.bank identical
        assertEquals(1, preview.removedAppRuleCount) // com.old.one

        val result = SettingsBackupStore.importSnapshot(
            settingsPrefs, whitelistPrefs, rulesPrefs, sampleSnapshot, SettingsBackupImportMode.REPLACE,
        )
        assertEquals(SettingsBackupImportMode.REPLACE, result.mode)
        assertEquals(1, result.whitelistedPackagesAdded)
        assertEquals(2, result.whitelistedPackagesRemoved)
        assertEquals(1, result.otpOnlyPackagesAdded)
        assertEquals(1, result.otpOnlyPackagesRemoved)
        assertEquals(1, result.appRulesAdded)
        assertEquals(0, result.appRulesUpdated)
        assertEquals(1, result.appRulesRemoved)

        val after = SettingsBackupStore.capture(settingsPrefs, whitelistPrefs, rulesPrefs, "1.7.1", fixedNow)
        assertEquals(listOf("com.example.bank", "com.example.chat"), after.whitelistedPackages)
        assertEquals(listOf("com.example.bank"), after.otpOnlyPackages)
        assertEquals(sampleSnapshot.appRules, after.appRules)
    }

    @Test
    fun atomicRollbackRestoresSettingsAndWhitelistWhenRulesCommitFails() {
        val settingsPrefs = FakeSharedPreferences()
        val whitelistPrefs = FakeSharedPreferences()
        val rulesPrefs = FakeSharedPreferences()

        val initial = SettingsBackupSnapshot(
            appVersion = "1.7.0",
            exportedAtMillis = fixedNow - 10_000L,
            settings = UserSettingsSnapshot(
                themeMode = ThemeMode.LIGHT.storageValue,
                maskOtpClipboardPreview = false,
                historyRecordNonWhitelisted = true,
            ),
            whitelistedPackages = listOf("com.original.app"),
            otpOnlyPackages = listOf("com.original.app"),
            appRules = mapOf("com.original.app" to AppRule(ttlMinutes = 7)),
        )
        SettingsBackupStore.importSnapshot(
            settingsPrefs, whitelistPrefs, rulesPrefs, initial, SettingsBackupImportMode.REPLACE,
        )

        // Inject commit failure on app_rules store.
        rulesPrefs.failNextCommit = true

        assertThrows(IOException::class.java) {
            SettingsBackupStore.importSnapshot(
                settingsPrefs, whitelistPrefs, rulesPrefs, sampleSnapshot, SettingsBackupImportMode.REPLACE,
            )
        }

        // Verify full rollback across settings, whitelist, and rules.
        val afterFailure = SettingsBackupStore.capture(settingsPrefs, whitelistPrefs, rulesPrefs, "1.7.0", fixedNow - 10_000L)
        assertEquals(initial.settings, afterFailure.settings)
        assertEquals(initial.whitelistedPackages, afterFailure.whitelistedPackages)
        assertEquals(initial.otpOnlyPackages, afterFailure.otpOnlyPackages)
        assertEquals(initial.appRules, afterFailure.appRules)
    }

    private class FakeSharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()
        var failNextCommit = false

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(data)

        override fun getString(key: String?, defValue: String?): String? =
            if (key != null && data.containsKey(key)) data[key] as? String else defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            if (key != null && data.containsKey(key)) {
                (data[key] as? Set<String>)?.toMutableSet()
            } else {
                defValues
            }

        override fun getInt(key: String?, defValue: Int): Int =
            if (key != null && data.containsKey(key)) (data[key] as? Int) ?: defValue else defValue

        override fun getLong(key: String?, defValue: Long): Long =
            if (key != null && data.containsKey(key)) (data[key] as? Long) ?: defValue else defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            if (key != null && data.containsKey(key)) (data[key] as? Float) ?: defValue else defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            if (key != null && data.containsKey(key)) (data[key] as? Boolean) ?: defValue else defValue

        override fun contains(key: String?): Boolean = key != null && data.containsKey(key)

        override fun edit(): SharedPreferences.Editor = FakeEditor()

        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        private inner class FakeEditor : SharedPreferences.Editor {
            private var clearAll = false
            private val removals = mutableSetOf<String>()
            private val updates = linkedMapOf<String, Any?>()

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) {
                    if (value == null) removals += key else updates[key] = value
                }
            }

            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (key != null) {
                    if (values == null) removals += key else updates[key] = values.toSet()
                }
            }

            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) updates[key] = value
            }

            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) updates[key] = value
            }

            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) updates[key] = value
            }

            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) updates[key] = value
            }

            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) {
                    removals += key
                    updates.remove(key)
                }
            }

            override fun clear(): SharedPreferences.Editor = apply {
                clearAll = true
                removals.clear()
                updates.clear()
            }

            override fun commit(): Boolean {
                if (failNextCommit) {
                    failNextCommit = false
                    return false
                }
                applyChanges()
                return true
            }

            override fun apply() {
                applyChanges()
            }

            private fun applyChanges() {
                if (clearAll) data.clear()
                removals.forEach { data.remove(it) }
                data.putAll(updates)
            }
        }
    }
}
