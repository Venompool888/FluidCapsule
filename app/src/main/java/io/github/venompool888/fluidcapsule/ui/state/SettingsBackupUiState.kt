package io.github.venompool888.fluidcapsule.ui.state

import androidx.compose.runtime.Immutable
import io.github.venompool888.fluidcapsule.history.HistoryPage
import io.github.venompool888.fluidcapsule.history.NotificationHistoryEntry
import io.github.venompool888.fluidcapsule.settings.SettingsBackupCodec
import io.github.venompool888.fluidcapsule.settings.SettingsBackupImportMode
import io.github.venompool888.fluidcapsule.settings.SettingsBackupPreview
import io.github.venompool888.fluidcapsule.settings.SettingsBackupSnapshot

@Immutable
data class HistoryCursor(
    val beforeCapturedAt: Long,
    val beforeId: Long,
)

internal data class MergedHistoryPage(
    val entries: List<NotificationHistoryEntry>,
    val nextCursor: HistoryCursor?,
    val hasMore: Boolean,
    val totalMatching: Long,
    val entryOtps: Map<Long, String>,
)

/**
 * Pure-JVM cursor pagination reducer shared by timeline and per-package history feeds.
 * Deduplicates by row id across page boundaries so concurrent inserts never produce duplicate
 * LazyColumn keys.
 */
internal object HistoryPaginationReducer {
    fun firstPage(page: HistoryPage): MergedHistoryPage {
        val nextCursor = cursorFrom(page)
        return MergedHistoryPage(
            entries = page.entries,
            nextCursor = nextCursor,
            hasMore = nextCursor != null,
            totalMatching = page.totalMatching,
            entryOtps = extractPersistedOtps(page.entries),
        )
    }

    fun appendPage(
        existing: List<NotificationHistoryEntry>,
        existingOtps: Map<Long, String>,
        page: HistoryPage,
    ): MergedHistoryPage {
        val seenIds = existing.mapTo(HashSet(existing.size + page.entries.size)) { it.id }
        val merged = ArrayList<NotificationHistoryEntry>(existing.size + page.entries.size)
        merged.addAll(existing)
        val otps = LinkedHashMap<Long, String>(existingOtps.size + page.entries.size)
        otps.putAll(existingOtps)
        for (entry in page.entries) {
            if (seenIds.add(entry.id)) {
                merged.add(entry)
            }
            val code = entry.otpCode
            if (!code.isNullOrBlank()) {
                otps[entry.id] = code
            }
        }
        val nextCursor = cursorFrom(page)
        return MergedHistoryPage(
            entries = merged,
            nextCursor = nextCursor,
            hasMore = nextCursor != null,
            totalMatching = page.totalMatching,
            entryOtps = otps,
        )
    }

    fun extractPersistedOtps(entries: List<NotificationHistoryEntry>): Map<Long, String> {
        val result = LinkedHashMap<Long, String>()
        for (entry in entries) {
            val code = entry.otpCode
            if (!code.isNullOrBlank()) {
                result[entry.id] = code
            }
        }
        return result
    }

    private fun cursorFrom(page: HistoryPage): HistoryCursor? {
        val beforeCapturedAt = page.nextBeforeCapturedAt ?: return null
        val beforeId = page.nextBeforeId ?: return null
        return HistoryCursor(beforeCapturedAt = beforeCapturedAt, beforeId = beforeId)
    }
}

@Immutable
sealed interface SettingsBackupUiState {
    data object Idle : SettingsBackupUiState

    data class Working(val message: String) : SettingsBackupUiState

    data class PassphraseRequired(
        val rawContent: String,
        val wrongPassphrase: Boolean = false,
    ) : SettingsBackupUiState

    data class Preview(
        val snapshot: SettingsBackupSnapshot,
        val encrypted: Boolean,
        val mode: SettingsBackupImportMode,
        val preview: SettingsBackupPreview,
    ) : SettingsBackupUiState

    data class Finished(
        val message: String,
        val success: Boolean,
    ) : SettingsBackupUiState

    val isBusy: Boolean
        get() = this !is Idle
}

internal object SettingsBackupUiHelper {
    /** Cap staged settings backup files at 8 MiB (covers 4 MiB plaintext + base64 AEAD envelope). */
    const val MAX_SETTINGS_IMPORT_BYTES = 8L * 1024L * 1024L

    fun prepareImportState(
        rawContent: String,
        previewBuilder: (SettingsBackupSnapshot, SettingsBackupImportMode, Boolean) -> SettingsBackupPreview,
        nowMillis: Long = System.currentTimeMillis(),
    ): SettingsBackupUiState {
        if (SettingsBackupCodec.isEncrypted(rawContent)) {
            return SettingsBackupUiState.PassphraseRequired(
                rawContent = rawContent,
                wrongPassphrase = false,
            )
        }
        val snapshot = SettingsBackupCodec.decode(
            content = rawContent,
            passphrase = null,
            nowMillis = nowMillis,
        )
        val defaultMode = SettingsBackupImportMode.MERGE
        return SettingsBackupUiState.Preview(
            snapshot = snapshot,
            encrypted = false,
            mode = defaultMode,
            preview = previewBuilder(snapshot, defaultMode, false),
        )
    }

    fun unlockEncryptedImportState(
        rawContent: String,
        passphrase: CharArray,
        previewBuilder: (SettingsBackupSnapshot, SettingsBackupImportMode, Boolean) -> SettingsBackupPreview,
        nowMillis: Long = System.currentTimeMillis(),
    ): SettingsBackupUiState {
        if (passphrase.isEmpty()) {
            return SettingsBackupUiState.PassphraseRequired(
                rawContent = rawContent,
                wrongPassphrase = true,
            )
        }
        val snapshot = SettingsBackupCodec.decode(
            content = rawContent,
            passphrase = passphrase,
            nowMillis = nowMillis,
        )
        val defaultMode = SettingsBackupImportMode.MERGE
        return SettingsBackupUiState.Preview(
            snapshot = snapshot,
            encrypted = true,
            mode = defaultMode,
            preview = previewBuilder(snapshot, defaultMode, true),
        )
    }
}
