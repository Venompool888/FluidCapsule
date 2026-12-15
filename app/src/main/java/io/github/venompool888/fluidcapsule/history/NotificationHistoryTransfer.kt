package io.github.venompool888.fluidcapsule.history

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.settings.HistoryRetentionPolicy
import io.github.venompool888.fluidcapsule.settings.UserSettings
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

enum class HistoryTransferAction { EXPORT, IMPORT }

sealed interface HistoryTransferState {
    data object Idle : HistoryTransferState
    data class Picking(val action: HistoryTransferAction) : HistoryTransferState
    data class Working(val message: String) : HistoryTransferState
    data class PassphraseRequired(
        val file: File,
        val wrongPassphrase: Boolean = false,
    ) : HistoryTransferState
    data class Preview(
        val file: File,
        val metadata: NotificationHistoryBackupMetadata,
        val policy: HistoryRetentionPolicy,
        val expired: Long,
        val cutoffMillis: Long?,
        val encrypted: Boolean = false,
    ) : HistoryTransferState
    data class Finished(val message: String, val success: Boolean) : HistoryTransferState
}

class NotificationHistoryTransfer @JvmOverloads constructor(
    context: Context,
    private val maxImportBytes: Long = MAX_IMPORT_BYTES,
) {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val stateLock = Any()

    private var observer: ((HistoryTransferState) -> Unit)? = null
    private var stagedFile: File? = null
    private var cachedPreviewEntries: List<NotificationHistoryBackupEntry>? = null
    private var pendingExportPassphrase: CharArray? = null
    private var pendingImportPassphrase: CharArray? = null

    @Volatile private var closed = false
    @Volatile
    var state: HistoryTransferState = HistoryTransferState.Idle
        private set

    init {
        require(maxImportBytes > 0L) { "maxImportBytes must be positive" }
        // On the first controller in a new process, remove only this feature's abandoned staging files.
        if (cleanedOrphans.compareAndSet(false, true)) {
            appContext.cacheDir.listFiles { _, name -> name.startsWith(TEMP_PREFIX) }?.forEach { it.delete() }
        }
    }

    fun attach(observer: (HistoryTransferState) -> Unit) {
        this.observer = observer
        observer(state)
    }

    fun detach() { observer = null }

    fun beginPicking(action: HistoryTransferAction): Boolean {
        if (closed || state != HistoryTransferState.Idle) return false
        clearExportPassphrase()
        publish(HistoryTransferState.Picking(action))
        return true
    }

    /**
     * Begins an export transfer with an optional passphrase. When [passphrase] is non-empty,
     * the exported file uses `"fluidcapsule.encrypted-backup.v1"` AEAD encryption.
     */
    fun beginExport(passphrase: CharArray? = null): Boolean {
        if (closed || state != HistoryTransferState.Idle) return false
        setExportPassphrase(passphrase)
        publish(HistoryTransferState.Picking(HistoryTransferAction.EXPORT))
        return true
    }

    fun acceptDocument(uri: Uri?) {
        val picking = state as? HistoryTransferState.Picking ?: return
        if (uri == null) {
            clearExportPassphrase()
            publish(HistoryTransferState.Idle)
            return
        }
        if (picking.action == HistoryTransferAction.EXPORT) {
            export(uri, takeExportPassphrase())
        } else {
            prepareImport(uri)
        }
    }

    fun acceptDocument(uri: Uri?, exportPassphrase: CharArray?) {
        val picking = state as? HistoryTransferState.Picking ?: return
        if (uri == null) {
            clearExportPassphrase()
            publish(HistoryTransferState.Idle)
            return
        }
        if (picking.action == HistoryTransferAction.EXPORT) {
            clearExportPassphrase()
            export(uri, exportPassphrase?.takeIf { it.isNotEmpty() }?.copyOf())
        } else {
            prepareImport(uri)
        }
    }

    /**
     * Supplies the decryption passphrase for a staged encrypted backup when in
     * [HistoryTransferState.PassphraseRequired]. On wrong passphrase, transitions back to
     * [HistoryTransferState.PassphraseRequired] with `wrongPassphrase = true` so the user can retry.
     */
    fun submitImportPassphrase(passphrase: CharArray) {
        val required = state as? HistoryTransferState.PassphraseRequired ?: return
        if (passphrase.isEmpty()) {
            publish(HistoryTransferState.PassphraseRequired(required.file, wrongPassphrase = true))
            return
        }
        val passphraseCopy = passphrase.copyOf()
        work(appContext.getString(R.string.history_transfer_verifying), preserveStageOnPassphraseError = true) {
            try {
                val preview = review(required.file, passphraseCopy, encrypted = true)
                synchronized(stateLock) {
                    // If entries were too large to cache in memory, retain passphrase for confirmImport.
                    if (cachedPreviewEntries == null) {
                        clearImportPassphraseLocked()
                        pendingImportPassphrase = passphraseCopy.copyOf()
                    } else {
                        clearImportPassphraseLocked()
                    }
                }
                preview
            } catch (_: BackupDecryptionException) {
                HistoryTransferState.PassphraseRequired(required.file, wrongPassphrase = true)
            } finally {
                passphraseCopy.fill('\u0000')
            }
        }
    }

    fun confirmImport(includeExpired: Boolean) {
        val confirmed = state as? HistoryTransferState.Preview ?: return
        work(appContext.getString(R.string.history_transfer_importing)) {
            val currentPolicy = UserSettings.notificationHistoryRetentionPolicy(appContext)
            if (currentPolicy != confirmed.policy) {
                recomputePreviewForPolicy(confirmed, currentPolicy)
            } else {
                try {
                    val cached = synchronized(stateLock) { cachedPreviewEntries }
                    val result = if (cached != null) {
                        NotificationHistoryStore.importBackupEntries(
                            context = appContext,
                            entries = cached,
                            expectedPolicy = confirmed.policy,
                            includeExpired = includeExpired,
                            cutoffMillis = confirmed.cutoffMillis,
                        )
                    } else {
                        val passphrase = copyImportPassphrase()
                        try {
                            NotificationHistoryStore.importBackup(
                                context = appContext,
                                file = confirmed.file,
                                expectedPolicy = confirmed.policy,
                                includeExpired = includeExpired,
                                cutoffMillis = confirmed.cutoffMillis,
                                passphrase = passphrase,
                            )
                        } finally {
                            passphrase?.fill('\u0000')
                        }
                    }
                    clearStagedState()
                    val summary = appContext.getString(
                        R.string.history_transfer_import_result,
                        result.inserted,
                        result.duplicates,
                        result.expired,
                    )
                    val suffix = if (includeExpired) {
                        appContext.getString(R.string.history_transfer_retention_forever)
                    } else {
                        ""
                    }
                    HistoryTransferState.Finished(summary + suffix, true)
                } catch (_: HistoryRetentionChangedException) {
                    val updatedPolicy = UserSettings.notificationHistoryRetentionPolicy(appContext)
                    recomputePreviewForPolicy(confirmed, updatedPolicy)
                }
            }
        }
    }

    fun cancelPreview() {
        if (state !is HistoryTransferState.Preview && state !is HistoryTransferState.PassphraseRequired) return
        clearStagedState()
        publish(HistoryTransferState.Idle)
    }

    fun acknowledgeResult() {
        if (state is HistoryTransferState.Finished) publish(HistoryTransferState.Idle)
    }

    fun interrupted() {
        clearExportPassphrase()
        publish(
            HistoryTransferState.Finished(
                appContext.getString(R.string.history_transfer_interrupted),
                false,
            ),
        )
    }

    fun close() {
        if (closed) return
        closed = true
        observer = null
        clearExportPassphrase()
        // Let an already confirmed transaction finish; dispose private file and secrets afterwards.
        executor.execute { clearStagedState() }
        executor.shutdown()
    }

    private fun export(uri: Uri, passphrase: CharArray?) =
        work(appContext.getString(R.string.history_transfer_exporting), exporting = true) {
            val file = File.createTempFile(TEMP_PREFIX, ".json", appContext.cacheDir)
            try {
                val version = appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName.orEmpty()
                val count = file.bufferedWriter(Charsets.UTF_8).use { output ->
                    NotificationHistoryStore.exportBackup(
                        context = appContext,
                        output = output,
                        appVersion = version,
                        exportedAtMillis = System.currentTimeMillis(),
                        passphrase = passphrase,
                    )
                }
                requireNotNull(appContext.contentResolver.openOutputStream(uri, "wt")).use { output ->
                    file.inputStream().use { it.copyTo(output) }
                }
                HistoryTransferState.Finished(
                    appContext.getString(R.string.history_transfer_exported, count),
                    true,
                )
            } finally {
                passphrase?.fill('\u0000')
                file.delete()
            }
        }

    private fun prepareImport(uri: Uri) = work(appContext.getString(R.string.history_transfer_verifying)) {
        val file = File.createTempFile(TEMP_PREFIX, ".json", appContext.cacheDir)
        replaceStagedFile(file)
        try {
            requireNotNull(appContext.contentResolver.openInputStream(uri)).use { input ->
                file.outputStream().use { output ->
                    BackupEncryption.copyWithLimit(input, output, maxImportBytes)
                }
            }
            if (NotificationHistoryBackupCodec.isEncrypted(file)) {
                HistoryTransferState.PassphraseRequired(file, wrongPassphrase = false)
            } else {
                review(file, passphrase = null, encrypted = false)
            }
        } catch (error: Exception) {
            file.delete()
            clearStagedState()
            throw error
        }
    }

    private fun review(
        file: File,
        passphrase: CharArray?,
        encrypted: Boolean,
    ): HistoryTransferState.Preview {
        val policy = UserSettings.notificationHistoryRetentionPolicy(appContext)
        val cutoff = policy.cutoffMillis()
        var expired = 0L
        var buffer: MutableList<NotificationHistoryBackupEntry>? = ArrayList()
        var bufferedBytes = 0L

        val metadata = NotificationHistoryBackupCodec.readAuto(
            file = file,
            passphrase = passphrase,
        ) { entry ->
            if (cutoff != null && entry.capturedAtMillis < cutoff) expired++
            val currentBuffer = buffer
            if (currentBuffer != null) {
                bufferedBytes += estimateEntryBytes(entry)
                if (currentBuffer.size < MAX_CACHED_PREVIEW_ENTRIES && bufferedBytes <= MAX_CACHED_PREVIEW_BYTES) {
                    currentBuffer += entry
                } else {
                    buffer = null
                }
            }
        }
        synchronized(stateLock) {
            cachedPreviewEntries = buffer
        }
        return HistoryTransferState.Preview(
            file = file,
            metadata = metadata,
            policy = policy,
            expired = expired,
            cutoffMillis = cutoff,
            encrypted = encrypted,
        )
    }

    private fun recomputePreviewForPolicy(
        confirmed: HistoryTransferState.Preview,
        policy: HistoryRetentionPolicy,
    ): HistoryTransferState.Preview {
        val cached = synchronized(stateLock) { cachedPreviewEntries }
        if (cached != null) {
            val cutoff = policy.cutoffMillis()
            var expired = 0L
            if (cutoff != null) {
                for (entry in cached) {
                    if (entry.capturedAtMillis < cutoff) expired++
                }
            }
            return confirmed.copy(
                policy = policy,
                expired = expired,
                cutoffMillis = cutoff,
            )
        }
        val passphrase = copyImportPassphrase()
        return try {
            review(confirmed.file, passphrase, confirmed.encrypted)
        } finally {
            passphrase?.fill('\u0000')
        }
    }

    private fun work(
        message: String,
        exporting: Boolean = false,
        preserveStageOnPassphraseError: Boolean = false,
        operation: () -> HistoryTransferState,
    ) {
        if (closed) return
        publish(HistoryTransferState.Working(message))
        executor.execute {
            val next = try {
                operation()
            } catch (error: Exception) {
                if (!preserveStageOnPassphraseError || error !is BackupDecryptionException) {
                    clearStagedState()
                }
                HistoryTransferState.Finished(
                    when {
                        error is HistoryRetentionRestoreException -> error.message!!
                        exporting -> appContext.getString(R.string.history_transfer_export_failed)
                        else -> appContext.getString(R.string.history_transfer_import_failed)
                    },
                    false,
                )
            }
            main.post {
                if (closed) {
                    if (next is HistoryTransferState.Preview) next.file.delete()
                    if (next is HistoryTransferState.PassphraseRequired) next.file.delete()
                    clearStagedState()
                } else {
                    publish(next)
                }
            }
        }
    }

    private fun publish(next: HistoryTransferState) {
        state = next
        observer?.invoke(next)
    }

    private fun replaceStagedFile(next: File) {
        synchronized(stateLock) {
            stagedFile?.takeIf { it != next }?.delete()
            stagedFile = next
            cachedPreviewEntries = null
            clearImportPassphraseLocked()
        }
    }

    private fun clearStagedState() {
        synchronized(stateLock) {
            stagedFile?.delete()
            stagedFile = null
            cachedPreviewEntries = null
            clearImportPassphraseLocked()
        }
    }

    private fun setExportPassphrase(passphrase: CharArray?) {
        synchronized(stateLock) {
            pendingExportPassphrase?.fill('\u0000')
            pendingExportPassphrase = passphrase?.takeIf { it.isNotEmpty() }?.copyOf()
        }
    }

    private fun takeExportPassphrase(): CharArray? = synchronized(stateLock) {
        val taken = pendingExportPassphrase
        pendingExportPassphrase = null
        taken
    }

    private fun clearExportPassphrase() {
        synchronized(stateLock) {
            pendingExportPassphrase?.fill('\u0000')
            pendingExportPassphrase = null
        }
    }

    private fun copyImportPassphrase(): CharArray? = synchronized(stateLock) {
        pendingImportPassphrase?.copyOf()
    }

    private fun clearImportPassphraseLocked() {
        pendingImportPassphrase?.fill('\u0000')
        pendingImportPassphrase = null
    }

    private fun estimateEntryBytes(entry: NotificationHistoryBackupEntry): Long =
        (
            entry.eventIdentity.length +
                entry.fingerprint.length +
                entry.sourcePackage.length +
                entry.sourceLabel.length +
                entry.title.length +
                entry.primaryText.length +
                entry.combinedText.length +
                entry.decision.length +
                entry.decisionDetail.length
            ).toLong() * 2L + 64L

    companion object {
        const val MAX_IMPORT_BYTES = BackupEncryption.MAX_BACKUP_FILE_BYTES
        private const val MAX_CACHED_PREVIEW_ENTRIES = 2_000
        private const val MAX_CACHED_PREVIEW_BYTES = 2L * 1024L * 1024L
        private const val TEMP_PREFIX = "history-transfer-"
        private val cleanedOrphans = AtomicBoolean(false)
    }
}
