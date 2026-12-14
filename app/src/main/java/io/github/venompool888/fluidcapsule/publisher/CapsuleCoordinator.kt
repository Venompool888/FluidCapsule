package io.github.venompool888.fluidcapsule.publisher

import android.app.NotificationManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.core.DownloadStatus
import io.github.venompool888.fluidcapsule.diagnostics.DiagnosticsStore
import io.github.venompool888.fluidcapsule.overlay.DownloadCapsuleOverlayController
import io.github.venompool888.fluidcapsule.overlay.OtpCapsuleOverlayController
import io.github.venompool888.fluidcapsule.settings.UserSettings

object CapsuleCoordinator {
    private val queue = CapsuleQueueReducer(maxSize = 8)
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private var applicationContext: Context? = null
    private var visibleEventId: String? = null
    private var visibleUntilMillis = 0L
    private var deferredSystemNotificationEventId: String? = null
    private val alertTracker = CapsuleAlertTracker()
    private val deadlineRunnable = Runnable { handleDeadline() }

    @Synchronized
    fun submit(context: Context, event: CapsuleEvent) {
        applicationContext = context.applicationContext
        val now = System.currentTimeMillis()
        val winner = queue.submit(event, now)
        val submittedIsWinner = winner?.eventId == event.eventId
        updateVisible(winner, now, resetWindow = submittedIsWinner)
        renderAndSchedule(now)
    }

    @Synchronized
    fun consume(context: Context, eventId: String?) {
        applicationContext = context.applicationContext
        val targetEventId = eventId?.takeIf(String::isNotBlank) ?: visibleEventId
        if (targetEventId != null && deferredSystemNotificationEventId == targetEventId) {
            deferredSystemNotificationEventId = null
        }
        OtpCapsuleOverlayController.dismiss(targetEventId)
        DownloadCapsuleOverlayController.dismiss(targetEventId)
        if (targetEventId != null) {
            DownloadCapsuleOverlayController.clearMuted(targetEventId)
        }
        if (targetEventId == null) {
            cancelCapsule(context)
            return
        }
        val now = System.currentTimeMillis()
        val winner = queue.removeEvent(targetEventId, now)
        updateVisible(winner, now, resetWindow = true)
        renderAndSchedule(now)
    }

    @Synchronized
    fun removeSourceEvent(context: Context, eventId: String) {
        applicationContext = context.applicationContext
        DownloadCapsuleOverlayController.clearMuted(eventId)
        val hasInQueue = queue.containsEvent(eventId)
        val isOtpOverlayActive = OtpCapsuleOverlayController.isActiveForEvent(eventId)
        val isDownloadOverlayActive = DownloadCapsuleOverlayController.isActiveForEvent(eventId)
        if (!hasInQueue && !isOtpOverlayActive && !isDownloadOverlayActive && deferredSystemNotificationEventId != eventId) {
            return
        }
        if (deferredSystemNotificationEventId == eventId) {
            deferredSystemNotificationEventId = null
        }
        OtpCapsuleOverlayController.dismiss(eventId)
        DownloadCapsuleOverlayController.dismiss(eventId)
        val now = System.currentTimeMillis()
        val previousVisible = visibleEventId
        val winner = queue.removeEvent(eventId, now)
        updateVisible(winner, now, resetWindow = previousVisible == eventId)
        renderAndSchedule(now)
    }

    @Synchronized
    fun finishDownloadSourceEvent(context: Context, eventId: String) {
        applicationContext = context.applicationContext
        if (DownloadCapsuleOverlayController.isActiveForEvent(eventId)) {
            DownloadCapsuleOverlayController.triggerCompletionMorph(context, eventId) { finishedId ->
                consume(context, finishedId)
            }
            return
        }
        removeSourceEvent(context, eventId)
    }

    @Synchronized
    fun onOverlayTimedOut(context: Context, eventId: String) {
        publishDeferredSystemNotification(context, eventId, suppressHeadsUp = true)
    }

    @Synchronized
    fun onOverlayShowFailed(context: Context, eventId: String) {
        publishDeferredSystemNotification(context, eventId, suppressHeadsUp = false)
    }

    @Synchronized
    fun onDownloadOverlayDismissedByUser(context: Context, eventId: String) {
        publishDeferredSystemNotification(context, eventId, suppressHeadsUp = true)
    }

    private fun publishDeferredSystemNotification(
        context: Context,
        eventId: String,
        suppressHeadsUp: Boolean,
    ) {
        applicationContext = context.applicationContext
        if (deferredSystemNotificationEventId != eventId) return
        deferredSystemNotificationEventId = null
        val now = System.currentTimeMillis()
        val winner = queue.current(now)
        if (winner == null || winner.eventId != eventId || visibleEventId != eventId) return
        val publishedEvent = winner.copy(expiresAtMillis = minOf(winner.expiresAtMillis, visibleUntilMillis))
        PublisherRouter.publishDirect(
            context,
            publishedEvent,
            onlyAlertOnce = false,
            suppressHeadsUp = suppressHeadsUp,
        )
    }

    @Synchronized
    private fun handleDeadline() {
        val context = applicationContext ?: return
        val now = System.currentTimeMillis()
        var winner = queue.current(now)
        if (visibleEventId != null && now >= visibleUntilMillis) {
            winner = queue.removeEvent(visibleEventId.orEmpty(), now)
            updateVisible(winner, now, resetWindow = true)
        } else if (winner?.eventId != visibleEventId) {
            updateVisible(winner, now, resetWindow = true)
        }
        renderAndSchedule(now)
    }

    private fun updateVisible(winner: CapsuleEvent?, now: Long, resetWindow: Boolean) {
        val changed = winner?.eventId != visibleEventId
        visibleEventId = winner?.eventId
        if (winner == null) {
            visibleUntilMillis = 0L
        } else if (changed || resetWindow) {
            val context = applicationContext ?: return
            visibleUntilMillis = if (winner.downloadProgress?.status == DownloadStatus.ACTIVE) {
                winner.expiresAtMillis
            } else {
                minOf(
                    winner.expiresAtMillis,
                    now + UserSettings.capsuleDisplayDurationMillis(context),
                )
            }
        }
    }

    private fun renderAndSchedule(now: Long) {
        val context = applicationContext ?: return
        handler.removeCallbacks(deadlineRunnable)
        val winner = queue.current(now)
        if (winner == null) {
            visibleEventId = null
            visibleUntilMillis = 0L
            cancelCapsule(context)
            return
        }
        if (winner.eventId != visibleEventId) {
            updateVisible(winner, now, resetWindow = true)
        }
        val onlyAlertOnce = alertTracker.nextOnlyAlertOnce(winner.eventId)
        val publishedEvent = winner.copy(expiresAtMillis = minOf(winner.expiresAtMillis, visibleUntilMillis))
        val overlayPresentation = OtpCapsuleOverlayController.evaluatePresentation(
            context,
            publishedEvent,
            onlyAlertOnce = onlyAlertOnce,
        )
        val downloadPresentation = if (overlayPresentation == null && publishedEvent.downloadProgress != null) {
            DownloadCapsuleOverlayController.evaluatePresentation(context, publishedEvent)
        } else {
            null
        }
        when {
            overlayPresentation != null -> {
                DownloadCapsuleOverlayController.dismiss(null)
                deferredSystemNotificationEventId = publishedEvent.eventId
                context.getSystemService(NotificationManager::class.java)
                    .cancel(NotificationFactory.CAPSULE_NOTIFICATION_ID)
                DiagnosticsStore.markPublish(
                    context,
                    "OTP_DYNAMIC_ISLAND",
                    "mode=${overlayPresentation.surfaceMode.name}, deferredLiveUpdate=true",
                )
                OtpCapsuleOverlayController.show(
                    context = context,
                    presentation = overlayPresentation,
                    sourceSmallIcon = publishedEvent.sourceSmallIcon,
                    onAutoDismissTimeout = { onOverlayTimedOut(context, it) },
                    onShowFailed = { onOverlayShowFailed(context, it) },
                )
            }
            onlyAlertOnce &&
                publishedEvent.kind == CapsuleKind.OTP &&
                deferredSystemNotificationEventId == publishedEvent.eventId -> {
                DownloadCapsuleOverlayController.dismiss(null)
                // Dynamic Island is still owning this OTP event; keep Live Update deferred.
            }
            downloadPresentation != null -> {
                OtpCapsuleOverlayController.dismissStaleNonOtp(publishedEvent)
                deferredSystemNotificationEventId = publishedEvent.eventId
                context.getSystemService(NotificationManager::class.java)
                    .cancel(NotificationFactory.CAPSULE_NOTIFICATION_ID)
                DiagnosticsStore.markPublish(
                    context,
                    "DOWNLOAD_DYNAMIC_ISLAND",
                    "mode=${downloadPresentation.surfaceMode.name}, status=${downloadPresentation.status.name}",
                )
                DownloadCapsuleOverlayController.showOrUpdate(
                    context = context,
                    event = publishedEvent,
                    presentation = downloadPresentation,
                    onUserDismissed = { dismissedId -> onDownloadOverlayDismissedByUser(context, dismissedId) },
                    onTerminalFinished = { finishedId -> consume(context, finishedId) },
                    onShowFailed = { failedId ->
                        publishDeferredSystemNotification(context, failedId, suppressHeadsUp = true)
                    },
                )
            }
            else -> {
                deferredSystemNotificationEventId = null
                OtpCapsuleOverlayController.dismissStaleNonOtp(publishedEvent)
                DownloadCapsuleOverlayController.dismiss(null)
                PublisherRouter.publishDirect(
                    context,
                    publishedEvent,
                    onlyAlertOnce = onlyAlertOnce,
                    suppressHeadsUp = publishedEvent.downloadProgress != null,
                )
            }
        }
        val nextDeadline = listOfNotNull(
            queue.nextExpiry(now),
            visibleUntilMillis.takeIf { it > 0L },
        ).minOrNull() ?: return
        handler.postDelayed(deadlineRunnable, (nextDeadline - now).coerceAtLeast(1L))
    }

    private fun cancelCapsule(context: Context) {
        handler.removeCallbacks(deadlineRunnable)
        alertTracker.reset()
        deferredSystemNotificationEventId = null
        OtpCapsuleOverlayController.dismiss(null)
        DownloadCapsuleOverlayController.dismiss(null)
        context.getSystemService(NotificationManager::class.java)
            .cancel(NotificationFactory.CAPSULE_NOTIFICATION_ID)
    }
}

internal class CapsuleAlertTracker {
    var lastPublishedEventId: String? = null
        private set

    fun nextOnlyAlertOnce(eventId: String): Boolean {
        val isSameEvent = lastPublishedEventId == eventId
        lastPublishedEventId = eventId
        return isSameEvent
    }

    fun reset() {
        lastPublishedEventId = null
    }
}
