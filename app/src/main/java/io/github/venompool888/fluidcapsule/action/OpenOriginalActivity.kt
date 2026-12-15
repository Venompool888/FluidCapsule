package io.github.venompool888.fluidcapsule.action

import android.app.Activity
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Build
import android.os.Bundle
import io.github.venompool888.fluidcapsule.publisher.CapsuleCoordinator
import java.util.Locale

class OpenOriginalActivity : Activity() {
    private var handled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    override fun onPostResume() {
        super.onPostResume()
        if (handled) return
        handled = true

        // Take any stored forwarded action BEFORE consume(), which clears stored actions for eventId.
        val forwardedAction = if (intent.action == ACTION_FORWARD_ACTIVITY_ACTION) {
            NotificationActionStore.take(intent.getStringExtra(EXTRA_ACTION_TOKEN))
        } else {
            null
        }

        if (intent.getBooleanExtra(EXTRA_CONSUME_ON_OPEN, true)) {
            CapsuleCoordinator.consume(this, intent.getStringExtra(EXTRA_EVENT_ID))
        }

        val original = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(EXTRA_ORIGINAL_INTENT, PendingIntent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(EXTRA_ORIGINAL_INTENT)
            }
        }.getOrNull()
        val verificationUrl = intent.getStringExtra(EXTRA_VERIFICATION_URL)
        try {
            if (intent.action == ACTION_FORWARD_ACTIVITY_ACTION) {
                val actionIntent = forwardedAction?.actionIntent
                if (actionIntent != null) {
                    val fillInIntent = ForwardNotificationActionReceiver.buildFillInIntent(forwardedAction, intent)
                    sendWithBackgroundActivityStart(actionIntent, fillInIntent)
                } else {
                    openSourceApplication(this, intent)
                }
            } else if (intent.action == ACTION_OPEN_VERIFICATION_LINK && verificationUrl != null) {
                val uri = safeVerificationUri(verificationUrl)
                if (uri != null) {
                    startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
                } else {
                    openSourceApplication(this, intent)
                }
            } else if (original == null) {
                openSourceApplication(this, intent)
            } else {
                sendWithBackgroundActivityStart(original, null)
            }
        } catch (_: PendingIntent.CanceledException) {
            openSourceApplication(this, intent)
        } catch (_: ActivityNotFoundException) {
            openSourceApplication(this, intent)
        } catch (_: SecurityException) {
            openSourceApplication(this, intent)
        } finally {
            finish()
            if (Build.VERSION.SDK_INT >= 34) {
                overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
            } else {
                @Suppress("DEPRECATION")
                overridePendingTransition(0, 0)
            }
        }
    }

    private fun sendWithBackgroundActivityStart(
        pendingIntent: PendingIntent,
        fillInIntent: Intent?,
    ) {
        if (Build.VERSION.SDK_INT >= 34) {
            val options = ActivityOptions.makeBasic().apply {
                pendingIntentBackgroundActivityStartMode =
                    if (Build.VERSION.SDK_INT >= 36) {
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
                    } else {
                        @Suppress("DEPRECATION")
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    }
            }
            pendingIntent.send(
                this,
                0,
                fillInIntent,
                null,
                null,
                null,
                options.toBundle(),
            )
        } else {
            pendingIntent.send(this, 0, fillInIntent)
        }
    }

    private fun openSourceApplication(context: Context, sourceIntent: Intent) {
        val sourcePackage = sourceIntent.getStringExtra(EXTRA_SOURCE_PACKAGE) ?: return
        val launchIntent = context.packageManager.getLaunchIntentForPackage(sourcePackage)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: return
        try {
            context.startActivity(launchIntent)
        } catch (_: ActivityNotFoundException) {
            // App was uninstalled or has no launchable activity.
        } catch (_: SecurityException) {
            // Launch denied by system/profile policy.
        }
    }

    companion object {
        fun safeVerificationUri(url: String): Uri? {
            val parsed = Uri.parse(url)
            val scheme = parsed.scheme?.lowercase(Locale.ROOT)
            if (scheme !in setOf("https", "http") || parsed.host.isNullOrBlank() ||
                parsed.encodedUserInfo != null
            ) return null
            return parsed.buildUpon().scheme(scheme).build()
        }

        internal fun createForwardActionIntent(
            context: Context,
            actionToken: String,
            sourcePackage: String?,
            eventId: String?,
            presetReply: String? = null,
            identifier: String? = null,
        ): Intent = Intent(context, OpenOriginalActivity::class.java)
            .setAction(ACTION_FORWARD_ACTIVITY_ACTION)
            .apply {
                identifier?.let(::setIdentifier)
                putExtra(EXTRA_ACTION_TOKEN, actionToken)
                sourcePackage?.let { putExtra(EXTRA_SOURCE_PACKAGE, it) }
                eventId?.let { putExtra(EXTRA_EVENT_ID, it) }
                presetReply?.let { putExtra(ForwardNotificationActionReceiver.EXTRA_PRESET_REPLY, it) }
            }

        const val ACTION_OPEN_ORIGINAL = "io.github.venompool888.fluidcapsule.action.OPEN_ORIGINAL"
        const val ACTION_OPEN_VERIFICATION_LINK = "io.github.venompool888.fluidcapsule.action.OPEN_VERIFICATION_LINK"
        const val ACTION_FORWARD_ACTIVITY_ACTION = "io.github.venompool888.fluidcapsule.action.FORWARD_ACTIVITY_ACTION"
        const val EXTRA_ORIGINAL_INTENT = "original_intent"
        const val EXTRA_VERIFICATION_URL = "verification_url"
        const val EXTRA_ACTION_TOKEN = NotificationActionStore.EXTRA_ACTION_TOKEN
        const val EXTRA_SOURCE_PACKAGE = "source_package"
        const val EXTRA_EVENT_ID = "event_id"
        const val EXTRA_CONSUME_ON_OPEN = "consume_on_open"
    }
}
