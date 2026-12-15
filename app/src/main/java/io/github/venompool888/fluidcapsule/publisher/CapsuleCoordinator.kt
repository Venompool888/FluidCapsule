package io.github.venompool888.fluidcapsule.publisher

import android.app.NotificationManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import io.github.venompool888.fluidcapsule.action.NotificationActionStore
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.core.DownloadStatus
import io.github.venompool888.fluidcapsule.diagnostics.DiagnosticsStore
import io.github.venompool888.fluidcapsule.overlay.CapsuleOverlayHost
import io.github.venompool888.fluidcapsule.overlay.DownloadCapsuleOverlayController
import io.github.venompool888.fluidcapsule.overlay.OtpCapsuleOverlayController
import io.github.venompool888.fluidcapsule.settings.UserSettings

internal interface CoordinatorEffects {
    fun displayDurationMillis(): Long
    fun isOtpOverlayActive(eventId: String): Boolean
    fun isDownloadOverlayActive(eventId: String): Boolean
    fun dismissOtpOverlay(eventId: String?)
    fun dismissDownloadOverlay(eventId: String?)
    fun clearDownloadMuted(eventId: String)
    fun removeStoredActions(eventId: String)
    fun triggerDownloadCompletionMorph(eventId: String, onFinished: (String) -> Unit)
    fun renderWinner(publishedEvent: CapsuleEvent, onlyAlertOnce: Boolean)
    fun publishDeferred(publishedEvent: CapsuleEvent, suppressHeadsUp: Boolean)
    fun cancelAll()
    fun cancelDeadline()
    fun scheduleDeadline(delayMillis: Long)
}

internal class CapsuleCoordinatorCore(
    private val queue: CapsuleQueueReducer = CapsuleQueueReducer(maxSize = 8),
    private val alertTracker: CapsuleAlertTracker = CapsuleAlertTracker(),
    private val finishMorphFallbackMillis: Long = FINISH_MORPH_FALLBACK_MS,
) {
    var visibleEventId: String? = null
        private set
    var visibleUntilMillis: Long = 0L
        private set
    var deferredSystemNotificationEventId: String? = null

    fun submit(event: CapsuleEvent, now: Long, effects: CoordinatorEffects) {
        val previousVisible = visibleEventId
        val winner = queue.submit(event, now)
        cleanupExpired(now, effects)
        val submittedIsWinner = winner?.eventId == event.eventId
        if (!submittedIsWinner && winner != null && winner.eventId == previousVisible) {
            // Visible event is unchanged; skip redundant publishDirect/overlay re-render and
            // only refresh the deadline timer in case the newly queued event expires earlier.
            scheduleNextDeadline(now, effects)
            return
        }
        updateVisible(winner, now, resetWindow = submittedIsWinner, effects = effects)
        renderAndSchedule(now, effects)
    }

    fun consume(eventId: String?, now: Long, effects: CoordinatorEffects) {
        cleanupExpired(now, effects)
        val explicitId = eventId?.takeIf(String::isNotBlank)
        val targetEventId = explicitId ?: visibleEventId
        if (explicitId != null &&
            !queue.containsEvent(explicitId) &&
            visibleEventId != null &&
            visibleEventId != explicitId &&
            deferredSystemNotificationEventId != explicitId
        ) {
            // Stale completion/dismiss callback for a previously removed event must not disturb
            // a newer visible event (for example an OTP that preempted a finishing download).
            effects.dismissOtpOverlay(explicitId)
            effects.dismissDownloadOverlay(explicitId)
            effects.clearDownloadMuted(explicitId)
            effects.removeStoredActions(explicitId)
            return
        }
        if (targetEventId != null && deferredSystemNotificationEventId == targetEventId) {
            deferredSystemNotificationEventId = null
        }
        effects.dismissOtpOverlay(targetEventId)
        effects.dismissDownloadOverlay(targetEventId)
        if (targetEventId != null) {
            effects.clearDownloadMuted(targetEventId)
            effects.removeStoredActions(targetEventId)
        }
        if (targetEventId == null) {
            cancelAll(effects)
            return
        }
        val winner = queue.removeEvent(targetEventId, now)
        cleanupExpired(now, effects)
        updateVisible(winner, now, resetWindow = true, effects = effects)
        renderAndSchedule(now, effects)
    }

    fun removeSourceEvent(eventId: String, now: Long, effects: CoordinatorEffects) {
        effects.clearDownloadMuted(eventId)
        effects.removeStoredActions(eventId)
        cleanupExpired(now, effects)
        val hasInQueue = queue.containsEvent(eventId)
        val isOtpOverlayActive = effects.isOtpOverlayActive(eventId)
        val isDownloadOverlayActive = effects.isDownloadOverlayActive(eventId)
        if (!hasInQueue && !isOtpOverlayActive && !isDownloadOverlayActive &&
            deferredSystemNotificationEventId != eventId
        ) {
            return
        }
        if (deferredSystemNotificationEventId == eventId) {
            deferredSystemNotificationEventId = null
        }
        effects.dismissOtpOverlay(eventId)
        effects.dismissDownloadOverlay(eventId)
        val previousVisible = visibleEventId
        val winner = queue.removeEvent(eventId, now)
        cleanupExpired(now, effects)
        updateVisible(winner, now, resetWindow = previousVisible == eventId, effects = effects)
        renderAndSchedule(now, effects)
    }

    fun finishDownloadSourceEvent(
        eventId: String,
        now: Long,
        effects: CoordinatorEffects,
        onFinishMorphComplete: (String) -> Unit,
    ) {
        // Remove the finished download from the queue immediately so preempting events (such as
        // an OTP cancelling the 1.8s completion morph) can NEVER resurrect a stale 95% download.
        effects.clearDownloadMuted(eventId)
        effects.removeStoredActions(eventId)
        val removedWasVisible = visibleEventId == eventId
        if (deferredSystemNotificationEventId == eventId) {
            deferredSystemNotificationEventId = null
        }
        val nextWinner = queue.removeEvent(eventId, now)
        cleanupExpired(now, effects)
        if (effects.isDownloadOverlayActive(eventId)) {
            if (removedWasVisible) {
                visibleEventId = null
                visibleUntilMillis = 0L
            }
            effects.cancelDeadline()
            effects.scheduleDeadline(finishMorphFallbackMillis)
            effects.triggerDownloadCompletionMorph(eventId, onFinishMorphComplete)
            return
        }
        effects.dismissOtpOverlay(eventId)
        effects.dismissDownloadOverlay(eventId)
        updateVisible(nextWinner, now, resetWindow = removedWasVisible, effects = effects)
        renderAndSchedule(now, effects)
    }

    fun onFinishMorphComplete(finishedId: String, now: Long, effects: CoordinatorEffects) {
        effects.dismissDownloadOverlay(finishedId)
        effects.clearDownloadMuted(finishedId)
        effects.removeStoredActions(finishedId)
        cleanupExpired(now, effects)
        if (visibleEventId != null && visibleEventId != finishedId) {
            return
        }
        val winner = queue.removeEvent(finishedId, now)
        cleanupExpired(now, effects)
        updateVisible(winner, now, resetWindow = true, effects = effects)
        renderAndSchedule(now, effects)
    }

    fun publishDeferred(eventId: String, now: Long, suppressHeadsUp: Boolean, effects: CoordinatorEffects) {
        if (deferredSystemNotificationEventId != eventId) return
        deferredSystemNotificationEventId = null
        val winner = queue.current(now)
        cleanupExpired(now, effects)
        if (winner == null || winner.eventId != eventId || visibleEventId != eventId) return
        val publishedEvent = winner.copy(expiresAtMillis = minOf(winner.expiresAtMillis, visibleUntilMillis))
        effects.publishDeferred(publishedEvent, suppressHeadsUp)
    }

    /**
     * Flushes any deferred system notification when [KeepAliveAccessibilityService] unbinds while
     * an overlay owns a notification. Idempotent: if the overlay's own show-failed callback already
     * flushed [deferredSystemNotificationEventId], this is a no-op.
     */
    fun flushDeferredOnAccessibilityLost(eventId: String?, now: Long, effects: CoordinatorEffects) {
        val targetEventId = eventId?.takeIf(String::isNotBlank) ?: deferredSystemNotificationEventId ?: return
        if (deferredSystemNotificationEventId != targetEventId) return
        deferredSystemNotificationEventId = null
        val winner = queue.current(now)
        cleanupExpired(now, effects)
        if (winner == null || winner.eventId != targetEventId || visibleEventId != targetEventId) return
        val publishedEvent = winner.copy(expiresAtMillis = minOf(winner.expiresAtMillis, visibleUntilMillis))
        effects.publishDeferred(publishedEvent, suppressHeadsUp = winner.downloadProgress != null)
    }

    fun handleDeadline(now: Long, effects: CoordinatorEffects) {
        var winner = queue.current(now)
        cleanupExpired(now, effects)
        val currentVisible = visibleEventId
        if (currentVisible != null && now >= visibleUntilMillis) {
            if (deferredSystemNotificationEventId == currentVisible) {
                deferredSystemNotificationEventId = null
            }
            effects.clearDownloadMuted(currentVisible)
            effects.removeStoredActions(currentVisible)
            winner = queue.removeEvent(currentVisible, now)
            cleanupExpired(now, effects)
            updateVisible(winner, now, resetWindow = true, effects = effects)
        } else if (winner?.eventId != visibleEventId) {
            updateVisible(winner, now, resetWindow = true, effects = effects)
        }
        renderAndSchedule(now, effects)
    }

    fun containsEvent(eventId: String): Boolean = queue.containsEvent(eventId)

    private fun cleanupExpired(now: Long, effects: CoordinatorEffects) {
        queue.drainExpiredEventIds(now).forEach { expiredId ->
            effects.clearDownloadMuted(expiredId)
            effects.removeStoredActions(expiredId)
            if (deferredSystemNotificationEventId == expiredId) {
                deferredSystemNotificationEventId = null
            }
        }
    }

    private fun updateVisible(
        winner: CapsuleEvent?,
        now: Long,
        resetWindow: Boolean,
        effects: CoordinatorEffects,
    ) {
        val changed = winner?.eventId != visibleEventId
        visibleEventId = winner?.eventId
        if (winner == null) {
            visibleUntilMillis = 0L
        } else if (changed || resetWindow) {
            visibleUntilMillis = if (winner.downloadProgress?.status == DownloadStatus.ACTIVE) {
                winner.expiresAtMillis
            } else {
                minOf(
                    winner.expiresAtMillis,
                    now + effects.displayDurationMillis(),
                )
            }
        }
    }

    private fun renderAndSchedule(now: Long, effects: CoordinatorEffects) {
        effects.cancelDeadline()
        val winner = queue.current(now)
        cleanupExpired(now, effects)
        if (winner == null) {
            visibleEventId = null
            visibleUntilMillis = 0L
            cancelAll(effects)
            return
        }
        if (winner.eventId != visibleEventId) {
            updateVisible(winner, now, resetWindow = true, effects = effects)
        }
        val onlyAlertOnce = alertTracker.nextOnlyAlertOnce(winner.eventId)
        val publishedEvent = winner.copy(expiresAtMillis = minOf(winner.expiresAtMillis, visibleUntilMillis))
        effects.renderWinner(publishedEvent, onlyAlertOnce)
        scheduleNextDeadline(now, effects)
    }

    private fun scheduleNextDeadline(now: Long, effects: CoordinatorEffects) {
        effects.cancelDeadline()
        val nextDeadline = listOfNotNull(
            queue.nextExpiry(now),
            visibleUntilMillis.takeIf { it > 0L },
        ).minOrNull() ?: return
        effects.scheduleDeadline((nextDeadline - now).coerceAtLeast(1L))
    }

    private fun cancelAll(effects: CoordinatorEffects) {
        effects.cancelDeadline()
        alertTracker.reset()
        deferredSystemNotificationEventId = null
        visibleEventId = null
        visibleUntilMillis = 0L
        effects.cancelAll()
    }

    companion object {
        const val FINISH_MORPH_FALLBACK_MS = 2_000L
    }
}

object CapsuleCoordinator {
    private val core = CapsuleCoordinatorCore()
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private var applicationContext: Context? = null
    private val deadlineRunnable = Runnable { handleDeadline() }

    init {
        CapsuleOverlayHost.setOnAccessibilityOverlayLost { fallbackEventId ->
            onAccessibilityOverlayLost(fallbackEventId)
        }
    }

    @Synchronized
    fun submit(context: Context, event: CapsuleEvent) {
        val appContext = context.applicationContext
        applicationContext = appContext
        core.submit(event, System.currentTimeMillis(), androidEffects(appContext))
    }

    @Synchronized
    fun consume(context: Context, eventId: String?) {
        val appContext = context.applicationContext
        applicationContext = appContext
        core.consume(eventId, System.currentTimeMillis(), androidEffects(appContext))
    }

    @Synchronized
    fun removeSourceEvent(context: Context, eventId: String) {
        val appContext = context.applicationContext
        applicationContext = appContext
        core.removeSourceEvent(eventId, System.currentTimeMillis(), androidEffects(appContext))
    }

    @Synchronized
    fun finishDownloadSourceEvent(context: Context, eventId: String) {
        val appContext = context.applicationContext
        applicationContext = appContext
        core.finishDownloadSourceEvent(
            eventId = eventId,
            now = System.currentTimeMillis(),
            effects = androidEffects(appContext),
            onFinishMorphComplete = { finishedId -> onFinishMorphComplete(appContext, finishedId) },
        )
    }

    @Synchronized
    private fun onFinishMorphComplete(context: Context, finishedId: String) {
        val appContext = context.applicationContext
        applicationContext = appContext
        core.onFinishMorphComplete(finishedId, System.currentTimeMillis(), androidEffects(appContext))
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

    @Synchronized
    fun onAccessibilityOverlayLost(eventId: String? = null) {
        val appContext = applicationContext ?: return
        core.flushDeferredOnAccessibilityLost(
            eventId = eventId,
            now = System.currentTimeMillis(),
            effects = androidEffects(appContext),
        )
    }

    private fun publishDeferredSystemNotification(
        context: Context,
        eventId: String,
        suppressHeadsUp: Boolean,
    ) {
        val appContext = context.applicationContext
        applicationContext = appContext
        core.publishDeferred(eventId, System.currentTimeMillis(), suppressHeadsUp, androidEffects(appContext))
    }

    @Synchronized
    private fun handleDeadline() {
        val appContext = applicationContext ?: return
        core.handleDeadline(System.currentTimeMillis(), androidEffects(appContext))
    }

    private fun androidEffects(context: Context): CoordinatorEffects = object : CoordinatorEffects {
        override fun displayDurationMillis(): Long =
            UserSettings.capsuleDisplayDurationMillis(context)

        override fun isOtpOverlayActive(eventId: String): Boolean =
            OtpCapsuleOverlayController.isActiveForEvent(eventId)

        override fun isDownloadOverlayActive(eventId: String): Boolean =
            DownloadCapsuleOverlayController.isActiveForEvent(eventId)

        override fun dismissOtpOverlay(eventId: String?) {
            OtpCapsuleOverlayController.dismiss(eventId)
        }

        override fun dismissDownloadOverlay(eventId: String?) {
            DownloadCapsuleOverlayController.dismiss(eventId)
        }

        override fun clearDownloadMuted(eventId: String) {
            DownloadCapsuleOverlayController.clearMuted(eventId)
        }

        override fun removeStoredActions(eventId: String) {
            NotificationActionStore.removeForEvent(eventId)
        }

        override fun triggerDownloadCompletionMorph(eventId: String, onFinished: (String) -> Unit) {
            DownloadCapsuleOverlayController.triggerCompletionMorph(context, eventId, onFinished)
        }

        override fun renderWinner(publishedEvent: CapsuleEvent, onlyAlertOnce: Boolean) {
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
                    core.deferredSystemNotificationEventId = publishedEvent.eventId
                    context.getSystemService(NotificationManager::class.java)
                        ?.cancel(NotificationFactory.CAPSULE_NOTIFICATION_ID)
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
                    core.deferredSystemNotificationEventId == publishedEvent.eventId -> {
                    DownloadCapsuleOverlayController.dismiss(null)
                    // Dynamic Island is still owning this OTP event; keep Live Update deferred.
                }
                downloadPresentation != null -> {
                    OtpCapsuleOverlayController.dismissStaleNonOtp(publishedEvent)
                    core.deferredSystemNotificationEventId = publishedEvent.eventId
                    context.getSystemService(NotificationManager::class.java)
                        ?.cancel(NotificationFactory.CAPSULE_NOTIFICATION_ID)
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
                    core.deferredSystemNotificationEventId = null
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
        }

        override fun publishDeferred(publishedEvent: CapsuleEvent, suppressHeadsUp: Boolean) {
            PublisherRouter.publishDirect(
                context,
                publishedEvent,
                onlyAlertOnce = false,
                suppressHeadsUp = suppressHeadsUp,
            )
        }

        override fun cancelAll() {
            OtpCapsuleOverlayController.dismiss(null)
            DownloadCapsuleOverlayController.dismiss(null)
            context.getSystemService(NotificationManager::class.java)
                ?.cancel(NotificationFactory.CAPSULE_NOTIFICATION_ID)
        }

        override fun cancelDeadline() {
            handler.removeCallbacks(deadlineRunnable)
        }

        override fun scheduleDeadline(delayMillis: Long) {
            handler.postDelayed(deadlineRunnable, delayMillis)
        }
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
