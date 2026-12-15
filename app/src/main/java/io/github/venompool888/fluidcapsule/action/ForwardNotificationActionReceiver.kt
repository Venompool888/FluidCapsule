package io.github.venompool888.fluidcapsule.action

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import io.github.venompool888.fluidcapsule.publisher.CapsuleCoordinator

class ForwardNotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_FORWARD_NOTIFICATION_ACTION) return

        val eventId = intent.getStringExtra(EXTRA_EVENT_ID)
        val sourcePackage = intent.getStringExtra(EXTRA_SOURCE_PACKAGE)
        val actionToken = intent.getStringExtra(EXTRA_ACTION_TOKEN)
        val sourceAction = NotificationActionStore.take(actionToken) ?: runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(EXTRA_SOURCE_ACTION, Notification.Action::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(EXTRA_SOURCE_ACTION)
            }
        }.getOrNull()
        val actionIntent = sourceAction?.actionIntent
        if (sourceAction == null || actionIntent == null) {
            CapsuleCoordinator.consume(context, eventId)
            return
        }

        val isActivityAction = runCatching { actionIntent.isActivity }.getOrDefault(false)
        if (isActivityAction) {
            val reStoredToken = NotificationActionStore.put(eventId.orEmpty(), sourceAction)
            val trampIntent = OpenOriginalActivity.createForwardActionIntent(
                context = context,
                actionToken = reStoredToken,
                sourcePackage = sourcePackage,
                eventId = eventId,
                presetReply = intent.getStringExtra(EXTRA_PRESET_REPLY),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(trampIntent)
            } catch (_: ActivityNotFoundException) {
                NotificationActionStore.take(reStoredToken)
                CapsuleCoordinator.consume(context, eventId)
            } catch (_: SecurityException) {
                NotificationActionStore.take(reStoredToken)
                CapsuleCoordinator.consume(context, eventId)
            }
            return
        }

        val fillInIntent = buildFillInIntent(sourceAction, intent)
        try {
            actionIntent.send(context, 0, fillInIntent)
        } catch (_: PendingIntent.CanceledException) {
            // The source app invalidated the action; consume the stale capsule below.
        } catch (_: SecurityException) {
            // Target rejected or BAL denied the forwarded PendingIntent; consume cleanly.
        } finally {
            CapsuleCoordinator.consume(context, eventId)
        }
    }

    companion object {
        const val ACTION_FORWARD_NOTIFICATION_ACTION =
            "io.github.venompool888.fluidcapsule.action.FORWARD_NOTIFICATION_ACTION"
        const val EXTRA_ACTION_TOKEN = NotificationActionStore.EXTRA_ACTION_TOKEN
        const val EXTRA_SOURCE_ACTION = "source_action"
        const val EXTRA_SOURCE_PACKAGE = "source_package"
        const val EXTRA_PRESET_REPLY = "preset_reply"
        const val EXTRA_EVENT_ID = "event_id"

        internal fun buildFillInIntent(sourceAction: Notification.Action, incomingIntent: Intent): Intent {
            val fillInIntent = Intent()
            val remoteInputs = sourceAction.remoteInputs.orEmpty()
            val presetReply = incomingIntent.getStringExtra(EXTRA_PRESET_REPLY)
            val textResults = if (presetReply != null && remoteInputs.isNotEmpty()) {
                Bundle().apply { putCharSequence(remoteInputs.first().resultKey, presetReply) }
            } else {
                RemoteInput.getResultsFromIntent(incomingIntent)
            }
            if (textResults != null && remoteInputs.isNotEmpty()) {
                RemoteInput.addResultsToIntent(remoteInputs, fillInIntent, textResults)
            }
            sourceAction.dataOnlyRemoteInputs.orEmpty().forEach { input ->
                RemoteInput.getDataResultsFromIntent(incomingIntent, input.resultKey)
                    ?.let { RemoteInput.addDataResultToIntent(input, fillInIntent, it) }
            }
            return fillInIntent
        }
    }
}
