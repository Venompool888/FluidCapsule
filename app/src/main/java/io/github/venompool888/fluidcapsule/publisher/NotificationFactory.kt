package io.github.venompool888.fluidcapsule.publisher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.action.CopyOtpReceiver
import io.github.venompool888.fluidcapsule.action.DismissCapsuleReceiver
import io.github.venompool888.fluidcapsule.action.ForwardNotificationActionReceiver
import io.github.venompool888.fluidcapsule.action.NotificationActionStore
import io.github.venompool888.fluidcapsule.action.OpenOriginalActivity
import io.github.venompool888.fluidcapsule.action.ReplyActivity
import io.github.venompool888.fluidcapsule.core.CapsuleAction
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.core.CapsulePrivacy
import io.github.venompool888.fluidcapsule.core.DownloadStatus
import io.github.venompool888.fluidcapsule.notification.MessageDisplayFormatter
import io.github.venompool888.fluidcapsule.notification.TencentMessageAccumulator
import io.github.venompool888.fluidcapsule.settings.EmailAppClassifier

internal enum class ForwardActionTarget {
    OPEN_ORIGINAL_ACTIVITY,
    BROADCAST_RECEIVER,
}

internal enum class NotifyOutcome {
    PRIMARY_POSTED,
    FALLBACK_ICON_POSTED,
    FAILED,
}

internal class ChannelLocaleCache {
    @Volatile
    private var lastLocaleKey: String? = null

    @Synchronized
    fun shouldCreate(localeKey: String): Boolean = lastLocaleKey != localeKey

    @Synchronized
    fun markCreated(localeKey: String) {
        lastLocaleKey = localeKey
    }

    @Synchronized
    fun reset() {
        lastLocaleKey = null
    }
}

internal object NotificationFactory {
    const val CAPSULE_CHANNEL_ID = "capsule_events"
    const val CAPSULE_QUIET_CHANNEL_ID = "capsule_events_quiet"
    const val KEEP_ALIVE_CHANNEL_ID = "keep_alive"
    const val CAPSULE_NOTIFICATION_ID = 2001
    const val KEEP_ALIVE_NOTIFICATION_ID = 1001
    /** FluidCapsule brand Fluid Indigo primary (#3253FF). */
    const val DEFAULT_ACCENT_COLOR: Int = 0xFF3253FF.toInt()
    const val BIG_TEXT_THRESHOLD_CHARS = 48

    private val channelLocaleCache = ChannelLocaleCache()

    fun resolveAccentColor(accentColor: Int): Int =
        if (accentColor != Notification.COLOR_DEFAULT && accentColor != 0) {
            accentColor or OPAQUE_ALPHA_MASK
        } else {
            DEFAULT_ACCENT_COLOR
        }

    fun resolveWhenMillis(
        event: CapsuleEvent,
        nowMillis: Long = System.currentTimeMillis(),
    ): Long = event.sourcePostedAtMillis.takeIf { it > 0L }
        ?: event.createdAtMillis.takeIf { it > 0L }
        ?: nowMillis

    fun resolveContentText(event: CapsuleEvent): String =
        if (event.privacy == CapsulePrivacy.SHOW_FULL && event.action is CapsuleAction.CopySensitiveText) {
            "${event.shortText} · ${event.body}"
        } else {
            event.body
        }

    fun resolveSubText(event: CapsuleEvent): String? =
        event.sourceLabel?.trim()?.takeIf(String::isNotEmpty)

    fun formatShortCriticalText(
        text: String,
        maxChars: Int = MessageDisplayFormatter.MAX_CHIP_CHARS,
    ): String = MessageDisplayFormatter.compactChipText(text, maxChars)

    fun resolveForwardActionTarget(isActivityAction: Boolean): ForwardActionTarget =
        if (isActivityAction) {
            ForwardActionTarget.OPEN_ORIGINAL_ACTIVITY
        } else {
            ForwardActionTarget.BROADCAST_RECEIVER
        }

    fun resolveForwardActionFlags(hasRemoteInputs: Boolean): Int =
        PendingIntent.FLAG_UPDATE_CURRENT or
            if (hasRemoteInputs) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE

    fun notifyWithFallbackIcon(
        notifyPrimary: () -> Unit,
        notifyFallback: () -> Unit,
    ): NotifyOutcome {
        if (runCatching(notifyPrimary).isSuccess) {
            return NotifyOutcome.PRIMARY_POSTED
        }
        return if (runCatching(notifyFallback).isSuccess) {
            NotifyOutcome.FALLBACK_ICON_POSTED
        } else {
            NotifyOutcome.FAILED
        }
    }

    fun resolveBigText(
        event: CapsuleEvent,
        contentText: String = resolveContentText(event),
    ): String? {
        val expanded = event.expandedBody?.takeIf(String::isNotBlank)
        return when {
            expanded != null -> expanded
            contentText.length > BIG_TEXT_THRESHOLD_CHARS -> contentText
            else -> null
        }
    }

    fun applyServiceBranding(
        builder: Notification.Builder,
        deviceProfile: NotificationDeviceProfile = NotificationDeviceProfile.detect(
            Build.MANUFACTURER, Build.BRAND, Build.MODEL,
        ),
    ): Notification.Builder {
        builder.setColor(DEFAULT_ACCENT_COLOR)
        if (deviceProfile.preferSourceSmallIcon) {
            builder.addExtras(Bundle().apply { putBoolean(EXTRA_PREFER_SMALL_ICON, true) })
        }
        return builder
    }

    fun resolveCapsuleChannelId(suppressHeadsUp: Boolean): String =
        if (suppressHeadsUp) CAPSULE_QUIET_CHANNEL_ID else CAPSULE_CHANNEL_ID

    fun ensureChannels(context: Context) {
        val localeKey = runCatching {
            context.resources.configuration.locales.toLanguageTags()
        }.getOrDefault("")
        if (!channelLocaleCache.shouldCreate(localeKey)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        synchronized(channelLocaleCache) {
            if (!channelLocaleCache.shouldCreate(localeKey)) return
            manager.createNotificationChannel(
                NotificationChannel(
                    CAPSULE_CHANNEL_ID,
                    context.getString(R.string.channel_capsule_name),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = context.getString(R.string.channel_capsule_desc)
                    setSound(null, null)
                    enableVibration(false)
                },
            )
            manager.createNotificationChannel(
                NotificationChannel(
                    CAPSULE_QUIET_CHANNEL_ID,
                    context.getString(R.string.channel_capsule_quiet_name),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = context.getString(R.string.channel_capsule_quiet_desc)
                    setSound(null, null)
                    enableVibration(false)
                },
            )
            manager.createNotificationChannel(
                NotificationChannel(
                    KEEP_ALIVE_CHANNEL_ID,
                    context.getString(R.string.channel_keepalive_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = context.getString(R.string.channel_keepalive_desc)
                },
            )
            channelLocaleCache.markCreated(localeKey)
        }
    }

    fun baseBuilder(
        context: Context,
        event: CapsuleEvent,
        onlyAlertOnce: Boolean = true,
        suppressHeadsUp: Boolean = false,
        deviceProfile: NotificationDeviceProfile = NotificationDeviceProfile.detect(
            Build.MANUFACTURER, Build.BRAND, Build.MODEL,
        ),
    ): Notification.Builder {
        val channelId = resolveCapsuleChannelId(suppressHeadsUp)
        val showFull = event.privacy == CapsulePrivacy.SHOW_FULL
        val accentColor = resolveAccentColor(event.accentColor)
        val nowMillis = System.currentTimeMillis()
        val whenMillis = resolveWhenMillis(event, nowMillis)
        val timeoutAfter = (event.expiresAtMillis - nowMillis).coerceAtLeast(1_000L)
        // Android also sends the delete intent when the capsule times out, so it carries the
        // timeout; the Dismiss button gets its own intent that always counts as the user's choice.
        val deleteIntent = dismissPendingIntent(context, event, nowMillis + timeoutAfter)
        val dismissIntent = dismissPendingIntent(context, event, timesOutAtMillis = null)
        val clickIntent = when (val action = event.action) {
            is CapsuleAction.CopySensitiveText -> PendingIntent.getBroadcast(
                context,
                event.eventId.hashCode(),
                Intent(context, CopyOtpReceiver::class.java)
                    .setAction(CopyOtpReceiver.ACTION_COPY_OTP)
                    .setIdentifier("${event.eventId}:copy")
                    .putExtra(CopyOtpReceiver.EXTRA_OTP, action.value)
                    .putExtra(CopyOtpReceiver.EXTRA_EVENT_ID, event.eventId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            is CapsuleAction.OpenVerificationLink -> verificationPendingIntent(context, event, action.url)
            is CapsuleAction.OpenOriginal -> PendingIntent.getActivity(
                context,
                event.eventId.hashCode(),
                Intent(context, OpenOriginalActivity::class.java)
                    .setAction(OpenOriginalActivity.ACTION_OPEN_ORIGINAL)
                    .setIdentifier("${event.eventId}:open")
                    .putExtra(OpenOriginalActivity.EXTRA_ORIGINAL_INTENT, action.pendingIntent)
                    .putExtra(OpenOriginalActivity.EXTRA_SOURCE_PACKAGE, event.sourcePackage)
                    .putExtra(OpenOriginalActivity.EXTRA_EVENT_ID, event.eventId)
                    .putExtra(
                        OpenOriginalActivity.EXTRA_CONSUME_ON_OPEN,
                        event.downloadProgress?.status != DownloadStatus.ACTIVE,
                    ),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            CapsuleAction.None -> null
        }

        val contentText = resolveContentText(event)
        val subText = resolveSubText(event)

        val builder = Notification.Builder(context, channelId)
            .setContentTitle(event.title)
            .setContentText(contentText)
            .setSubText(subText)
            .setContentIntent(clickIntent)
            .setDeleteIntent(deleteIntent)
            .setColor(accentColor)
            .setCategory(
                when {
                    event.downloadProgress != null -> Notification.CATEGORY_PROGRESS
                    event.kind == CapsuleKind.NOTIFICATION -> Notification.CATEGORY_MESSAGE
                    else -> Notification.CATEGORY_STATUS
                },
            )
            .setVisibility(
                if (showFull) Notification.VISIBILITY_PUBLIC else Notification.VISIBILITY_PRIVATE,
            )
            .setOngoing(
                event.downloadProgress?.status != DownloadStatus.COMPLETED &&
                    event.downloadProgress?.status != DownloadStatus.FAILED,
            )
            .setOnlyAlertOnce(onlyAlertOnce)
            .setAllowSystemGeneratedContextualActions(true)
            .setWhen(whenMillis)
            .setShowWhen(true)
            .setTimeoutAfter(timeoutAfter)

        // Pixel and Samsung One UI 9 (Android 17) otherwise replace smallIcon with our launcher
        // logo in the shade and promoted/Now Bar chips. This SystemUI hint is verified on
        // Pixel Android 17 and Samsung SM-S948B One UI 9.0; older versions safely ignore it.
        if (deviceProfile.preferSourceSmallIcon) {
            builder.addExtras(Bundle().apply { putBoolean(EXTRA_PREFER_SMALL_ICON, true) })
        }
        event.sourceSmallIcon?.let(builder::setSmallIcon) ?: builder.setSmallIcon(R.drawable.ic_capsule)
        event.sourceLargeIcon?.let(builder::setLargeIcon)
        addVisibleActions(context, builder, event, clickIntent, dismissIntent)

        if (!showFull) {
            val publicTitle = when (event.kind) {
                CapsuleKind.OTP -> context.getString(R.string.notif_public_otp_title)
                CapsuleKind.VERIFICATION -> context.getString(R.string.notif_public_verification_title)
                else -> context.getString(R.string.notif_public_other_title, event.title)
            }
            builder.setPublicVersion(
                Notification.Builder(context, channelId)
                    .also {
                        if (deviceProfile.preferSourceSmallIcon) {
                            it.addExtras(Bundle().apply { putBoolean(EXTRA_PREFER_SMALL_ICON, true) })
                        }
                        event.sourceSmallIcon?.let(it::setSmallIcon)
                            ?: it.setSmallIcon(R.drawable.ic_capsule)
                    }
                    .setColor(accentColor)
                    .setContentTitle(publicTitle)
                    .setContentText(context.getString(R.string.notif_public_unlock_hint))
                    .setShowWhen(false)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .build(),
            )
        }
        return builder
    }

    private fun addVisibleActions(
        context: Context,
        builder: Notification.Builder,
        event: CapsuleEvent,
        primaryIntent: PendingIntent?,
        dismissIntent: PendingIntent,
    ) {
        var count = 0
        var hasReply = false
        if (event.action is CapsuleAction.CopySensitiveText &&
            primaryIntent != null &&
            count < MAX_VISIBLE_ACTIONS
        ) {
            builder.addAction(copyAction(context, primaryIntent))
            count++
        }
        if (event.kind == CapsuleKind.OTP && event.verificationUrl != null && count < MAX_VISIBLE_ACTIONS) {
            builder.addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.ic_open_in_new),
                    context.getString(R.string.notif_action_open_link),
                    verificationPendingIntent(context, event, event.verificationUrl),
                ).build(),
            )
            count++
        }
        if (event.kind == CapsuleKind.VERIFICATION && primaryIntent != null && count < MAX_VISIBLE_ACTIONS) {
            val (labelRes, iconRes) = when {
                event.action is CapsuleAction.OpenVerificationLink ->
                    R.string.notif_action_open_link to R.drawable.ic_open_in_new
                EmailAppClassifier.isEmailApp(event.sourcePackage, emptySet()) ->
                    R.string.notif_action_view_email to R.drawable.ic_mail
                else ->
                    R.string.notif_action_view_message to R.drawable.ic_message
            }
            builder.addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, iconRes),
                    context.getString(labelRes),
                    primaryIntent,
                ).build(),
            )
            count++
        }
        if (event.kind == CapsuleKind.NOTIFICATION) {
            event.sourceActions.forEach { sourceAction ->
                if (count >= MAX_VISIBLE_ACTIONS) return@forEach
                val isReply =
                    sourceAction.semanticAction == Notification.Action.SEMANTIC_ACTION_REPLY ||
                        !sourceAction.remoteInputs.isNullOrEmpty()
                hasReply = hasReply || isReply
                builder.addAction(
                    if (isReply) {
                        replyActivityAction(context, event, sourceAction)
                    } else {
                        forwardedAction(context, event, sourceAction)
                    },
                )
                count++
            }
            if (!hasReply &&
                count < MAX_VISIBLE_ACTIONS &&
                event.sourcePackage in OPEN_REPLY_PACKAGES &&
                primaryIntent != null
            ) {
                builder.addAction(
                    Notification.Action.Builder(
                        Icon.createWithResource(context, R.drawable.ic_reply),
                        context.getString(R.string.notif_action_open_reply),
                        primaryIntent,
                    ).build(),
                )
                count++
            }
        }
        if (event.sourceActions.isEmpty() && count < MAX_VISIBLE_ACTIONS) {
            builder.addAction(dismissAction(context, dismissIntent))
        }
    }

    private fun copyAction(
        context: Context,
        pendingIntent: PendingIntent,
    ): Notification.Action =
        Notification.Action.Builder(
            Icon.createWithResource(context, R.drawable.ic_content_copy),
            context.getString(R.string.notif_action_copy_otp),
            pendingIntent,
        ).build()

    private fun verificationPendingIntent(
        context: Context,
        event: CapsuleEvent,
        url: String,
    ): PendingIntent = PendingIntent.getActivity(
        context,
        "${event.eventId}:verify-link".hashCode(),
        Intent(context, OpenOriginalActivity::class.java)
            .setAction(OpenOriginalActivity.ACTION_OPEN_VERIFICATION_LINK)
            .setIdentifier("${event.eventId}:verify-link")
            .putExtra(OpenOriginalActivity.EXTRA_VERIFICATION_URL, url)
            .putExtra(OpenOriginalActivity.EXTRA_SOURCE_PACKAGE, event.sourcePackage)
            .putExtra(OpenOriginalActivity.EXTRA_EVENT_ID, event.eventId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun dismissPendingIntent(context: Context, event: CapsuleEvent, timesOutAtMillis: Long?): PendingIntent {
        val identifier = if (timesOutAtMillis == null) {
            "${event.eventId}:dismiss-action"
        } else {
            "${event.eventId}:dismiss"
        }
        val dismissIntent = Intent(context, DismissCapsuleReceiver::class.java)
            .setAction(DismissCapsuleReceiver.ACTION_DISMISS_CAPSULE)
            .setIdentifier(identifier)
            .putExtra(DismissCapsuleReceiver.EXTRA_EVENT_ID, event.eventId)
        timesOutAtMillis?.let { dismissIntent.putExtra(DismissCapsuleReceiver.EXTRA_TIMES_OUT_AT, it) }
        return PendingIntent.getBroadcast(
            context,
            identifier.hashCode(),
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun dismissAction(
        context: Context,
        pendingIntent: PendingIntent,
    ): Notification.Action =
        Notification.Action.Builder(
            Icon.createWithResource(context, R.drawable.ic_close),
            context.getString(R.string.notif_action_dismiss),
            pendingIntent,
        )
            .setSemanticAction(Notification.Action.SEMANTIC_ACTION_DELETE)
            .build()

    private fun forwardedAction(
        context: Context,
        event: CapsuleEvent,
        sourceAction: Notification.Action,
    ): Notification.Action {
        val requestKey = "${event.eventId}:${sourceAction.semanticAction}:${sourceAction.title}"
        val actionToken = NotificationActionStore.put(event.eventId, sourceAction)
        val hasRemoteInputs = !sourceAction.remoteInputs.isNullOrEmpty() ||
            !sourceAction.dataOnlyRemoteInputs.isNullOrEmpty()
        val isActivityAction = sourceAction.actionIntent != null &&
            runCatching { sourceAction.actionIntent.isActivity }.getOrDefault(false)
        val pendingFlags = resolveForwardActionFlags(hasRemoteInputs)
        val wrapper = when (resolveForwardActionTarget(isActivityAction)) {
            ForwardActionTarget.OPEN_ORIGINAL_ACTIVITY -> PendingIntent.getActivity(
                context,
                requestKey.hashCode(),
                OpenOriginalActivity.createForwardActionIntent(
                    context = context,
                    actionToken = actionToken,
                    sourcePackage = event.sourcePackage,
                    eventId = event.eventId,
                    identifier = requestKey,
                ),
                pendingFlags,
            )
            ForwardActionTarget.BROADCAST_RECEIVER -> PendingIntent.getBroadcast(
                context,
                requestKey.hashCode(),
                Intent(context, ForwardNotificationActionReceiver::class.java)
                    .setAction(ForwardNotificationActionReceiver.ACTION_FORWARD_NOTIFICATION_ACTION)
                    .setIdentifier(requestKey)
                    .putExtra(ForwardNotificationActionReceiver.EXTRA_ACTION_TOKEN, actionToken)
                    .putExtra(ForwardNotificationActionReceiver.EXTRA_SOURCE_PACKAGE, event.sourcePackage)
                    .putExtra(ForwardNotificationActionReceiver.EXTRA_EVENT_ID, event.eventId),
                pendingFlags,
            )
        }
        val actionBuilder = Notification.Action.Builder(
            sourceAction.getIcon() ?: Icon.createWithResource(context, R.drawable.ic_message),
            sourceAction.title,
            wrapper,
        )
            .setAllowGeneratedReplies(sourceAction.allowGeneratedReplies)
            .setSemanticAction(sourceAction.semanticAction)
        sourceAction.remoteInputs.orEmpty().forEach(actionBuilder::addRemoteInput)
        sourceAction.dataOnlyRemoteInputs.orEmpty().forEach(actionBuilder::addRemoteInput)
        if (Build.VERSION.SDK_INT >= 29) {
            actionBuilder.setContextual(sourceAction.isContextual)
        }
        if (Build.VERSION.SDK_INT >= 31) {
            actionBuilder.setAuthenticationRequired(sourceAction.isAuthenticationRequired)
        }
        return actionBuilder.build()
    }

    private fun replyActivityAction(
        context: Context,
        event: CapsuleEvent,
        sourceAction: Notification.Action,
    ): Notification.Action {
        val replyIntent = Intent(context, ReplyActivity::class.java)
            .setAction(ReplyActivity.ACTION_REPLY)
            .setIdentifier("${event.eventId}:reply")
            .putExtra(ReplyActivity.EXTRA_SOURCE_ACTION, sourceAction)
            .putExtra(ReplyActivity.EXTRA_CONVERSATION_TITLE, event.title)
            .putExtra(ReplyActivity.EXTRA_SOURCE_LABEL, event.sourceLabel)
            .putExtra(ReplyActivity.EXTRA_SOURCE_PACKAGE, event.sourcePackage)
            .putExtra(ReplyActivity.EXTRA_EVENT_ID, event.eventId)
            .putExtra(
                ReplyActivity.EXTRA_ORIGINAL_MESSAGE,
                if (event.privacy == CapsulePrivacy.SHOW_FULL) {
                    event.body
                } else {
                    context.getString(R.string.notif_content_hidden)
                },
            )
            .putStringArrayListExtra(
                ReplyActivity.EXTRA_SMART_REPLIES,
                ArrayList(event.smartReplies.take(3)),
            )
        val pendingIntent = PendingIntent.getActivity(
            context,
            "${event.eventId}:reply".hashCode(),
            replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val actionBuilder = Notification.Action.Builder(
            sourceAction.getIcon() ?: Icon.createWithResource(context, R.drawable.ic_reply),
            sourceAction.title,
            pendingIntent,
        )
            .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
        if (Build.VERSION.SDK_INT >= 31) {
            actionBuilder.setAuthenticationRequired(sourceAction.isAuthenticationRequired)
        }
        return actionBuilder.build()
    }

    private const val MAX_VISIBLE_ACTIONS = 2
    private const val OPAQUE_ALPHA_MASK: Int = 0xFF000000.toInt()
    internal const val EXTRA_PREFER_SMALL_ICON = "android.app.preferSmallIcon"
    private val OPEN_REPLY_PACKAGES = setOf(
        TencentMessageAccumulator.WECHAT_PACKAGE,
        TencentMessageAccumulator.QQ_PACKAGE,
    )
}
