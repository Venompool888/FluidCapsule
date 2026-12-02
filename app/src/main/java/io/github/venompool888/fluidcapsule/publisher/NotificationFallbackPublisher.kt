package io.github.venompool888.fluidcapsule.publisher

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import io.github.venompool888.fluidcapsule.core.CapsuleEvent

object NotificationFallbackPublisher : CapsulePublisher {
    override fun publish(
        context: Context,
        event: CapsuleEvent,
        onlyAlertOnce: Boolean,
        suppressHeadsUp: Boolean,
    ): PublishResult {
        NotificationFactory.ensureChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java)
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
        manager.notify(
            NotificationFactory.CAPSULE_NOTIFICATION_ID,
            builder.build(),
        )
        return PublishResult("NOTIFICATION_FALLBACK", "posted")
    }
}
