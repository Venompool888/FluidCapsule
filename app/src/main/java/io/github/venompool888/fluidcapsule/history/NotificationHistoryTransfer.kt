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
    data class Preview(
        val file: File,
        val metadata: NotificationHistoryBackupMetadata,
        val policy: HistoryRetentionPolicy,
        val expired: Long,
        val cutoffMillis: Long?,
    ) : HistoryTransferState
    data class Finished(val message: String, val success: Boolean) : HistoryTransferState
}

class NotificationHistoryTransfer(context: Context) {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private var observer: ((HistoryTransferState) -> Unit)? = null
    private var stagedFile: File? = null
    @Volatile private var closed = false
    @Volatile
    var state: HistoryTransferState = HistoryTransferState.Idle
        private set

    init {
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
        publish(HistoryTransferState.Picking(action))
        return true
    }

    fun acceptDocument(uri: Uri?) {
        val picking = state as? HistoryTransferState.Picking ?: return
        if (uri == null) {
            publish(HistoryTransferState.Idle)
            return
        }
        if (picking.action == HistoryTransferAction.EXPORT) export(uri) else prepareImport(uri)
    }

    fun confirmImport(includeExpired: Boolean) {
        val confirmed = state as? HistoryTransferState.Preview ?: return
        work(appContext.getString(R.string.history_transfer_importing)) {
            val latest = review(confirmed.file)
            if (latest.policy != confirmed.policy || latest.expired != confirmed.expired) {
                latest
            } else {
                try {
                    val result = NotificationHistoryStore.importBackup(
                        appContext, confirmed.file, latest.policy, includeExpired, latest.cutoffMillis,
                    )
                    deleteStagedFile()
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
                    review(confirmed.file)
                }
            }
        }
    }

    fun cancelPreview() {
        if (state !is HistoryTransferState.Preview) return
        deleteStagedFile()
        publish(HistoryTransferState.Idle)
    }

    fun acknowledgeResult() {
        if (state is HistoryTransferState.Finished) publish(HistoryTransferState.Idle)
    }

    fun interrupted() {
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
        // Let an already confirmed transaction finish; dispose its private file afterwards.
        executor.execute { deleteStagedFile() }
        executor.shutdown()
    }

    private fun export(uri: Uri) = work(appContext.getString(R.string.history_transfer_exporting), exporting = true) {
        val file = File.createTempFile(TEMP_PREFIX, ".json", appContext.cacheDir)
        try {
            val version = appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName.orEmpty()
            val count = file.bufferedWriter(Charsets.UTF_8).use { output ->
                NotificationHistoryStore.exportBackup(appContext, output, version, System.currentTimeMillis())
            }
            requireNotNull(appContext.contentResolver.openOutputStream(uri, "wt")).use { output ->
                file.inputStream().use { it.copyTo(output) }
            }
            HistoryTransferState.Finished(
                appContext.getString(R.string.history_transfer_exported, count),
                true,
            )
        } finally {
            file.delete()
        }
    }

    private fun prepareImport(uri: Uri) = work(appContext.getString(R.string.history_transfer_verifying)) {
        val file = File.createTempFile(TEMP_PREFIX, ".json", appContext.cacheDir)
        stagedFile = file
        requireNotNull(appContext.contentResolver.openInputStream(uri)).use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        review(file)
    }

    private fun review(file: File): HistoryTransferState.Preview {
        val policy = UserSettings.notificationHistoryRetentionPolicy(appContext)
        val cutoff = policy.cutoffMillis()
        var expired = 0L
        val metadata = NotificationHistoryBackupCodec.read(NotificationHistoryBackupCodec.utf8Reader(file.inputStream())) {
            if (cutoff != null && it.capturedAtMillis < cutoff) expired++
        }
        return HistoryTransferState.Preview(file, metadata, policy, expired, cutoff)
    }

    private fun work(message: String, exporting: Boolean = false, operation: () -> HistoryTransferState) {
        if (closed) return
        publish(HistoryTransferState.Working(message))
        executor.execute {
            val next = try {
                operation()
            } catch (error: Exception) {
                deleteStagedFile()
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
                } else publish(next)
            }
        }
    }

    private fun publish(next: HistoryTransferState) {
        state = next
        observer?.invoke(next)
    }

    private fun deleteStagedFile() {
        stagedFile?.delete()
        stagedFile = null
    }

    companion object {
        private const val TEMP_PREFIX = "history-transfer-"
        private val cleanedOrphans = AtomicBoolean(false)
    }
}
