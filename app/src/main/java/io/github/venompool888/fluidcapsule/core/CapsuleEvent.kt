package io.github.venompool888.fluidcapsule.core

import android.graphics.drawable.Icon
import android.app.Notification

data class CapsuleEvent(
    val sourcePackage: String,
    val sourceLabel: String? = null,
    val sourceSmallIcon: Icon? = null,
    val sourceLargeIcon: Icon? = null,
    val sourceActions: List<Notification.Action> = emptyList(),
    val smartReplies: List<String> = emptyList(),
    val eventId: String,
    val kind: CapsuleKind,
    val title: String,
    val shortText: String,
    val body: String,
    val action: CapsuleAction,
    val privacy: CapsulePrivacy,
    val createdAtMillis: Long,
    val expiresAtMillis: Long,
    val dedupeKey: String,
    val progress: Int? = null,
    val progressMax: Int = 100,
    val progressIndeterminate: Boolean = false,
    val priorityAdjustment: Int = 0,
    val verificationUrl: String? = null,
    val accentColor: Int = Notification.COLOR_DEFAULT,
    val expandedBody: String? = null,
    val sourcePostedAtMillis: Long = createdAtMillis,
    val downloadProgress: CapsuleDownloadProgress? = null,
)

enum class DownloadStatus {
    ACTIVE,
    COMPLETED,
    FAILED,
}

data class CapsuleDownloadProgress(
    val status: DownloadStatus,
    val fraction: Float?,
    val percent: Int?,
    val downloadedBytes: Long?,
    val totalBytes: Long?,
    val etaSeconds: Long?,
    val itemLabel: String?,
    val sessionId: Long = 0L,
)

enum class CapsuleKind {
    OTP,
    VERIFICATION,
    NOTIFICATION,
    CUSTOM,
}

enum class CapsulePrivacy {
    SHOW_FULL,
    HIDE_SENSITIVE,
}

sealed interface CapsuleAction {
    data class CopySensitiveText(val value: String) : CapsuleAction
    data class OpenVerificationLink(val url: String) : CapsuleAction
    data class OpenOriginal(val pendingIntent: android.app.PendingIntent) : CapsuleAction
    data object None : CapsuleAction
}
