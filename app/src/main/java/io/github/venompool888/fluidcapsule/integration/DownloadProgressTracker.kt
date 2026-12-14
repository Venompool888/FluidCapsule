package io.github.venompool888.fluidcapsule.integration

import android.content.Context
import io.github.venompool888.fluidcapsule.core.CapsuleAction
import io.github.venompool888.fluidcapsule.core.CapsuleDownloadProgress
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.core.CapsulePrivacy
import io.github.venompool888.fluidcapsule.core.DownloadStatus
import io.github.venompool888.fluidcapsule.notification.MessageDisplayFormatter
import io.github.venompool888.fluidcapsule.notification.NormalizedNotification
import io.github.venompool888.fluidcapsule.settings.AppLocaleBucket
import io.github.venompool888.fluidcapsule.settings.DownloadRingMode
import io.github.venompool888.fluidcapsule.settings.UserSettings
import io.github.venompool888.fluidcapsule.settings.activeLocale
import io.github.venompool888.fluidcapsule.settings.appLocaleBucket
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

data class TrackedDownloadRemoval(
    val lastFraction: Float?,
    val lastStatus: DownloadStatus,
)

class DownloadProgressTracker(
    private val etaEstimator: DownloadEtaEstimator = DownloadEtaEstimator(),
) {
    private data class TrackedEntry(
        val sessionId: Long,
        val lastFraction: Float?,
        val lastStatus: DownloadStatus,
    )

    private val tracked = ConcurrentHashMap<String, TrackedEntry>()
    private val nextSessionId = AtomicLong(1L)

    fun process(
        context: Context,
        notification: NormalizedNotification,
        appLabel: String,
        nowMillis: Long = System.currentTimeMillis(),
        ringMode: DownloadRingMode = UserSettings.downloadRingMode(context),
    ): CapsuleEvent? = process(
        notification = notification,
        appLabel = appLabel,
        nowMillis = nowMillis,
        ringMode = ringMode,
        locale = context.activeLocale(),
    )

    fun process(
        notification: NormalizedNotification,
        appLabel: String,
        nowMillis: Long = System.currentTimeMillis(),
        ringMode: DownloadRingMode = DownloadRingMode.PERCENT,
        locale: Locale = Locale.ENGLISH,
    ): CapsuleEvent? {
        val existing = tracked[notification.notificationKey]
        val wasTracked = existing != null
        val parsed = DownloadProgressParser.parse(notification, wasTracked = wasTracked) ?: return null
        val sessionId = existing?.sessionId ?: nextSessionId.getAndIncrement()

        val etaSeconds = when (parsed.status) {
            DownloadStatus.ACTIVE -> etaEstimator.update(
                key = notification.notificationKey,
                fraction = parsed.fraction,
                explicitEtaSeconds = parsed.explicitEtaSeconds,
                nowMillis = nowMillis,
            )
            DownloadStatus.COMPLETED, DownloadStatus.FAILED -> {
                etaEstimator.clear(notification.notificationKey)
                null
            }
        }

        if (parsed.status == DownloadStatus.ACTIVE) {
            tracked[notification.notificationKey] = TrackedEntry(
                sessionId = sessionId,
                lastFraction = parsed.fraction,
                lastStatus = parsed.status,
            )
        } else {
            tracked.remove(notification.notificationKey)
        }

        val downloadProgress = CapsuleDownloadProgress(
            status = parsed.status,
            fraction = parsed.fraction,
            percent = parsed.percent,
            downloadedBytes = parsed.downloadedBytes,
            totalBytes = parsed.totalBytes,
            etaSeconds = etaSeconds,
            itemLabel = parsed.itemLabel,
            sessionId = sessionId,
        )

        val etaText = DownloadDisplayFormatter.formatEtaCompact(
            etaSeconds = etaSeconds,
            status = parsed.status,
            indeterminate = parsed.indeterminate,
            locale = locale,
        )
        val sizeSummary = DownloadDisplayFormatter.formatSizeSummary(
            downloadedBytes = parsed.downloadedBytes,
            totalBytes = parsed.totalBytes,
            locale = locale,
        )
        val pctText = parsed.percent?.let { "$it%" }
        val bodyParts = buildList {
            add(etaText)
            pctText?.let { if (parsed.status == DownloadStatus.ACTIVE) add(it) }
            sizeSummary?.let { add(it) }
        }
        val bucket = locale.appLocaleBucket()
        val title = when (parsed.status) {
            DownloadStatus.COMPLETED -> parsed.itemLabel ?: when (bucket) {
                AppLocaleBucket.ZH -> "$appLabel · 下载完成"
                AppLocaleBucket.RU -> "$appLabel · Загружено"
                AppLocaleBucket.EN -> "$appLabel · Download complete"
            }
            DownloadStatus.FAILED -> parsed.itemLabel ?: when (bucket) {
                AppLocaleBucket.ZH -> "$appLabel · 下载失败"
                AppLocaleBucket.RU -> "$appLabel · Ошибка загрузки"
                AppLocaleBucket.EN -> "$appLabel · Download failed"
            }
            DownloadStatus.ACTIVE -> parsed.itemLabel?.takeIf { !it.equals(appLabel, ignoreCase = true) }
                ?: when (bucket) {
                    AppLocaleBucket.ZH -> "$appLabel · 下载中"
                    AppLocaleBucket.RU -> "$appLabel · Загрузка"
                    AppLocaleBucket.EN -> "$appLabel · Downloading"
                }
        }
        val body = MessageDisplayFormatter.singleLineBody(bodyParts.joinToString(" · "), 160)
            .ifEmpty { etaText }
        val shortText = DownloadDisplayFormatter.formatShortChipText(
            progress = downloadProgress,
            mode = ringMode,
            indeterminate = parsed.indeterminate,
            locale = locale,
        )
        val ttlMillis = if (parsed.status == DownloadStatus.ACTIVE) ACTIVE_TTL_MS else TERMINAL_TTL_MS
        val scaledProgress = parsed.fraction?.let { (it * PROGRESS_SCALE_MAX).roundToInt().coerceIn(0, PROGRESS_SCALE_MAX) }

        return CapsuleEvent(
            sourcePackage = notification.packageName,
            sourceLabel = appLabel,
            sourceSmallIcon = notification.smallIcon,
            sourceLargeIcon = notification.preferredLargeIcon,
            eventId = notification.notificationKey,
            kind = CapsuleKind.CUSTOM,
            title = title,
            shortText = shortText,
            body = body,
            action = notification.contentIntent?.let(CapsuleAction::OpenOriginal) ?: CapsuleAction.None,
            privacy = CapsulePrivacy.SHOW_FULL,
            createdAtMillis = nowMillis,
            expiresAtMillis = nowMillis + ttlMillis,
            dedupeKey = notification.notificationKey,
            progress = scaledProgress,
            progressMax = PROGRESS_SCALE_MAX,
            progressIndeterminate = parsed.indeterminate && scaledProgress == null,
            accentColor = notification.accentColor,
            sourcePostedAtMillis = notification.postedAtMillis,
            downloadProgress = downloadProgress,
        )
    }

    fun onRemoved(notificationKey: String): TrackedDownloadRemoval? {
        etaEstimator.clear(notificationKey)
        val entry = tracked.remove(notificationKey) ?: return null
        return TrackedDownloadRemoval(
            lastFraction = entry.lastFraction,
            lastStatus = entry.lastStatus,
        )
    }

    companion object {
        private const val ACTIVE_TTL_MS = 30 * 60_000L
        private const val TERMINAL_TTL_MS = 8_000L
        private const val PROGRESS_SCALE_MAX = 1_000
    }
}
