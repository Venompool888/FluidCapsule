package io.github.venompool888.fluidcapsule.publisher

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.core.CapsulePrivacy

internal sealed interface LiveUpdateStyleSpec {
    data object Standard : LiveUpdateStyleSpec
    data class BigText(val text: String) : LiveUpdateStyleSpec
    data class IndeterminateProgress(val accentColor: Int) : LiveUpdateStyleSpec
    data class DeterminateProgress(
        val current: Int,
        val maximum: Int,
        val accentColor: Int,
    ) : LiveUpdateStyleSpec
    data object LegacyAlertProgress : LiveUpdateStyleSpec
}

object AospLiveUpdatePublisher : CapsulePublisher {
    internal fun selectStyle(
        event: CapsuleEvent,
        deviceProfile: NotificationDeviceProfile,
    ): LiveUpdateStyleSpec {
        val accentColor = NotificationFactory.resolveAccentColor(event.accentColor)
        if (event.progress != null || event.progressIndeterminate) {
            return if (event.progressIndeterminate && event.progress == null) {
                LiveUpdateStyleSpec.IndeterminateProgress(accentColor)
            } else {
                val maximum = event.progressMax.coerceAtLeast(1)
                val current = (event.progress ?: 0).coerceIn(0, maximum)
                LiveUpdateStyleSpec.DeterminateProgress(
                    current = current,
                    maximum = maximum,
                    accentColor = accentColor,
                )
            }
        }
        if ((event.kind == CapsuleKind.OTP || event.kind == CapsuleKind.VERIFICATION) &&
            deviceProfile.forceProgressStyleForAlerts
        ) {
            return LiveUpdateStyleSpec.LegacyAlertProgress
        }
        val bigText = NotificationFactory.resolveBigText(event)
        return if (bigText != null) {
            LiveUpdateStyleSpec.BigText(bigText)
        } else {
            LiveUpdateStyleSpec.Standard
        }
    }

    internal fun buildNotification(
        context: Context,
        event: CapsuleEvent,
        onlyAlertOnce: Boolean = true,
        suppressHeadsUp: Boolean = false,
        deviceProfile: NotificationDeviceProfile = NotificationDeviceProfile.detect(
            Build.MANUFACTURER, Build.BRAND, Build.MODEL,
        ),
    ): Notification {
        val builder = NotificationFactory.baseBuilder(
            context = context,
            event = event,
            onlyAlertOnce = onlyAlertOnce,
            suppressHeadsUp = suppressHeadsUp,
            deviceProfile = deviceProfile,
        ).setShortCriticalText(
            if (event.privacy == CapsulePrivacy.SHOW_FULL ||
                event.kind != CapsuleKind.OTP
            ) {
                event.shortText
            } else {
                context.getString(io.github.venompool888.fluidcapsule.R.string.notif_otp_chip_hidden)
            },
        )

        when (val style = selectStyle(event, deviceProfile)) {
            is LiveUpdateStyleSpec.IndeterminateProgress -> {
                builder.setStyle(
                    Notification.ProgressStyle()
                        .setProgressIndeterminate(true),
                )
            }
            is LiveUpdateStyleSpec.DeterminateProgress -> {
                builder.setStyle(
                    Notification.ProgressStyle()
                        .addProgressSegment(
                            Notification.ProgressStyle.Segment(style.maximum)
                                .setColor(style.accentColor),
                        )
                        .setStyledByProgress(true)
                        .setProgress(style.current),
                )
            }
            LiveUpdateStyleSpec.LegacyAlertProgress -> {
                builder.setProgress(100, 100, false)
                    .setStyle(
                        Notification.ProgressStyle()
                            .setStyledByProgress(false)
                            .setProgress(100),
                    )
            }
            is LiveUpdateStyleSpec.BigText -> {
                builder.setStyle(Notification.BigTextStyle().bigText(style.text))
            }
            LiveUpdateStyleSpec.Standard -> Unit
        }

        builder.addExtras(
            Bundle().apply {
                putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
            },
        )
        if (Build.VERSION.SDK_INT >= 37) {
            builder.setRequestPromotedOngoing(true)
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
        val notification = buildNotification(
            context = context,
            event = event,
            onlyAlertOnce = onlyAlertOnce,
            suppressHeadsUp = suppressHeadsUp,
        )
        manager.notify(NotificationFactory.CAPSULE_NOTIFICATION_ID, notification)
        return PublishResult(
            publisher = "AOSP_LIVE_UPDATE",
            detail = "promotable=${notification.hasPromotableCharacteristics()}, allowed=${manager.canPostPromotedNotifications()}, quiet=$suppressHeadsUp",
        )
    }

    private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
}
