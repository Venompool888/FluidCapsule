package io.github.venompool888.fluidcapsule.ui.state

import android.content.SharedPreferences
import io.github.venompool888.fluidcapsule.history.BackupDecryptionException
import io.github.venompool888.fluidcapsule.history.HistoryPage
import io.github.venompool888.fluidcapsule.history.NotificationHistoryEntry
import io.github.venompool888.fluidcapsule.settings.AppRule
import io.github.venompool888.fluidcapsule.settings.SettingsBackupCodec
import io.github.venompool888.fluidcapsule.settings.SettingsBackupImportMode
import io.github.venompool888.fluidcapsule.settings.SettingsBackupSnapshot
import io.github.venompool888.fluidcapsule.settings.SettingsBackupStore
import io.github.venompool888.fluidcapsule.settings.UserSettings
import io.github.venompool888.fluidcapsule.settings.UserSettingsSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossBranchIntegrationTest {
    @Test
    fun historyPaginationReducerChainsKeysetCursorsDeduplicatesAndPreservesPersistedOtps() {
        val page1 = HistoryPage(
            entries = listOf(
                entry(id = 30L, capturedAt = 3_000L, otpCode = "482913"),
                entry(id = 20L, capturedAt = 2_000L, otpCode = null),
            ),
            hasMore = true,
            totalMatching = 4L,
        )
        val first = HistoryPaginationReducer.firstPage(page1)
        assertEquals(listOf(30L, 20L), first.entries.map { it.id })
        assertTrue(first.hasMore)
        assertEquals(4L, first.totalMatching)
        assertEquals(HistoryCursor(beforeCapturedAt = 2_000L, beforeId = 20L), first.nextCursor)
        assertEquals(mapOf(30L to "482913"), first.entryOtps)

        // Page 2 includes a boundary duplicate (id=20) plus new older rows (id=10, id=5).
        val page2 = HistoryPage(
            entries = listOf(
                entry(id = 20L, capturedAt = 2_000L, otpCode = null),
                entry(id = 10L, capturedAt = 1_500L, otpCode = "915204"),
                entry(id = 5L, capturedAt = 1_000L, otpCode = null),
            ),
            hasMore = false,
            totalMatching = 4L,
        )
        val second = HistoryPaginationReducer.appendPage(
            existing = first.entries,
            existingOtps = first.entryOtps,
            page = page2,
        )
        assertEquals(listOf(30L, 20L, 10L, 5L), second.entries.map { it.id })
        assertFalse(second.hasMore)
        assertNull(second.nextCursor)
        assertEquals(mapOf(30L to "482913", 10L to "915204"), second.entryOtps)
    }

    @Test
    fun settingsBackupUiHelperHandlesPlaintextEncryptedRetryAndMergeVsReplacePreview() {
        val fixedNow = 1_800_000_000_000L
        val settingsPrefs = InMemoryPrefs()
        val whitelistPrefs = InMemoryPrefs().apply {
            edit().putStringSet("packages", setOf("com.existing.app")).commit()
        }
        val rulesPrefs = InMemoryPrefs()

        val incoming = SettingsBackupSnapshot(
            appVersion = "1.7.1",
            exportedAtMillis = fixedNow,
            settings = UserSettingsSnapshot(
                maskOtpClipboardPreview = true,
                historyRecordNonWhitelisted = true,
            ),
            whitelistedPackages = listOf("com.new.chat"),
            otpOnlyPackages = emptyList(),
            appRules = mapOf("com.new.chat" to AppRule(ttlMinutes = 10)),
        )

        val previewBuilder = { snap: SettingsBackupSnapshot, mode: SettingsBackupImportMode, encrypted: Boolean ->
            SettingsBackupStore.preview(settingsPrefs, whitelistPrefs, rulesPrefs, snap, mode, encrypted)
        }

        // Plaintext backup transitions straight to Preview in default MERGE mode.
        val plaintext = SettingsBackupCodec.encode(incoming, passphrase = null)
        val plainState = SettingsBackupUiHelper.prepareImportState(plaintext, previewBuilder, fixedNow)
        assertTrue(plainState is SettingsBackupUiState.Preview)
        plainState as SettingsBackupUiState.Preview
        assertFalse(plainState.encrypted)
        assertEquals(SettingsBackupImportMode.MERGE, plainState.mode)
        assertEquals(1, plainState.preview.newWhitelistedPackageCount)
        assertEquals(0, plainState.preview.removedWhitelistedPackageCount)

        // Switching preview to REPLACE surfaces the removed existing app cleanly.
        val replacePreview = previewBuilder(plainState.snapshot, SettingsBackupImportMode.REPLACE, false)
        assertEquals(1, replacePreview.removedWhitelistedPackageCount)

        // Encrypted backup requires passphrase before previewing.
        val secret = "integration-passphrase-123".toCharArray()
        val encrypted = SettingsBackupCodec.encode(incoming, passphrase = secret)
        val lockedState = SettingsBackupUiHelper.prepareImportState(encrypted, previewBuilder, fixedNow)
        assertTrue(lockedState is SettingsBackupUiState.PassphraseRequired)
        lockedState as SettingsBackupUiState.PassphraseRequired
        assertFalse(lockedState.wrongPassphrase)

        // Empty passphrase stays in PassphraseRequired with wrongPassphrase = true.
        val emptyRetry = SettingsBackupUiHelper.unlockEncryptedImportState(
            lockedState.rawContent,
            CharArray(0),
            previewBuilder,
            fixedNow,
        )
        assertTrue(emptyRetry is SettingsBackupUiState.PassphraseRequired)
        assertTrue((emptyRetry as SettingsBackupUiState.PassphraseRequired).wrongPassphrase)

        // Wrong passphrase fails closed with BackupDecryptionException.
        assertThrows(BackupDecryptionException::class.java) {
            SettingsBackupUiHelper.unlockEncryptedImportState(
                lockedState.rawContent,
                "wrong-passphrase".toCharArray(),
                previewBuilder,
                fixedNow,
            )
        }

        // Correct passphrase unlocks preview and preserves historyRecordNonWhitelisted setting.
        val unlocked = SettingsBackupUiHelper.unlockEncryptedImportState(
            lockedState.rawContent,
            secret,
            previewBuilder,
            fixedNow,
        )
        assertTrue(unlocked is SettingsBackupUiState.Preview)
        unlocked as SettingsBackupUiState.Preview
        assertTrue(unlocked.encrypted)
        assertTrue(unlocked.snapshot.settings.historyRecordNonWhitelisted)

        // Applying MERGE keeps existing app and adds incoming app + setting.
        val importResult = SettingsBackupStore.importSnapshot(
            settingsPrefs = settingsPrefs,
            whitelistPrefs = whitelistPrefs,
            rulesPrefs = rulesPrefs,
            snapshot = unlocked.snapshot,
            mode = SettingsBackupImportMode.MERGE,
        )
        assertEquals(1, importResult.whitelistedPackagesAdded)
        assertEquals(0, importResult.whitelistedPackagesRemoved)
        assertTrue(UserSettings.historyRecordNonWhitelisted(settingsPrefs))
    }

    @Test
    fun settingsUiStateDefaultsAlignWithHardenedPrivacyDefaults() {
        val defaults = SettingsUiState()
        assertTrue(defaults.maskOtpClipboardPreview)
        assertFalse(defaults.historyRecordNonWhitelisted)
        assertNotNull(SettingsBackupUiState.Idle)
        assertFalse(SettingsBackupUiState.Idle.isBusy)
        assertTrue(SettingsBackupUiState.Working("Exporting").isBusy)
    }

    private fun entry(id: Long, capturedAt: Long, otpCode: String?) = NotificationHistoryEntry(
        id = id,
        sourcePackage = "com.example.app",
        sourceLabel = "Example",
        title = "Title $id",
        primaryText = "Body $id",
        combinedText = "Title $id\nBody $id",
        postedAtMillis = capturedAt,
        capturedAtMillis = capturedAt,
        decision = "PUBLISHED",
        decisionDetail = "Published",
        otpCode = otpCode,
    )

    private class InMemoryPrefs : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(data)
        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = Editor()
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        private inner class Editor : SharedPreferences.Editor {
            private var clearAll = false
            private val removals = mutableSetOf<String>()
            private val updates = linkedMapOf<String, Any?>()

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) if (value == null) removals += key else updates[key] = value
            }
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (key != null) if (values == null) removals += key else updates[key] = values.toSet()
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
                apply()
                return true
            }
            override fun apply() {
                if (clearAll) data.clear()
                removals.forEach { data.remove(it) }
                data.putAll(updates)
            }
        }
    }
}
