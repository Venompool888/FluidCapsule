package io.github.venompool888.fluidcapsule.publisher

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import io.github.venompool888.fluidcapsule.core.CapsuleEvent

object NotificationFallbackPublisher : CapsulePublisher {
    private fun buildNotification(
        context: Context,
        event: CapsuleEvent,
        onlyAlertOnce: Boolean,
        suppressHeadsUp: Boolean,
    ): Notification {
        val builder = NotificationFactory.baseBuilder(
            context = context,
            event = event,
            onlyAlertOnce = onlyAlertOnce,
            suppressHeadsUp = suppressHeadsUp,
        )
        if (event.progress != null) {
            val maximum = event.progressMax.coerceAtLeast(1)
            builder.setProgress(
                maximum,
                event.progress.coerceIn(0, maximum),
                event.progressIndeterminate,
            )
        } else if (event.progressIndeterminate) {
            builder.setProgress(0, 0, true)
        } else {
            NotificationFactory.resolveBigText(event)?.let { bigText ->
                builder.setStyle(Notification.BigTextStyle().bigText(bigText))
            }
        }
        return builder.build()
    }

    override fun publish(
        context: Context,
        event: CapsuleEvent,
        onlyAlertOnce: Boolean,
        suppressHeadsUp: Boolean,
    ): PublishResult {
        NotificationFactory.ensureChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java)
            ?: return PublishResult("NOTIFICATION_FALLBACK", "no_notification_manager")
        val outcome = NotificationFactory.notifyWithFallbackIcon(
            notifyPrimary = {
                manager.notify(
                    NotificationFactory.CAPSULE_NOTIFICATION_ID,
                    buildNotification(context, event, onlyAlertOnce, suppressHeadsUp),
                )
            },
            notifyFallback = {
                val fallbackEvent = event.copy(sourceSmallIcon = null, sourceLargeIcon = null)
                manager.notify(
                    NotificationFactory.CAPSULE_NOTIFICATION_ID,
                    buildNotification(context, fallbackEvent, onlyAlertOnce, suppressHeadsUp),
                )
            },
        )
        val detail = when (outcome) {
            NotifyOutcome.PRIMARY_POSTED -> "posted"
            NotifyOutcome.FALLBACK_ICON_POSTED -> "posted_fallback_icon"
            NotifyOutcome.FAILED -> "notify_failed"
        }
        return PublishResult("NOTIFICATION_FALLBACK", detail)
    }
}
