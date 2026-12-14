package io.github.venompool888.fluidcapsule.history

data class NotificationHistoryImportResult(val inserted: Long, val duplicates: Long, val expired: Long)
class HistoryRetentionChangedException : IllegalStateException()
class HistoryRetentionRestoreException(
    cause: Exception,
    message: String = "Import rolled back, but previous retention could not be restored. Please re-apply it manually.",
) : java.io.IOException(message, cause)
