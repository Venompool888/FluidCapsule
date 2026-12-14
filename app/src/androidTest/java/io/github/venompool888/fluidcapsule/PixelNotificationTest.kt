package io.github.venompool888.fluidcapsule

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.venompool888.fluidcapsule.core.CapsuleAction
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.core.CapsulePrivacy
import io.github.venompool888.fluidcapsule.notification.NotificationNormalizer
import io.github.venompool888.fluidcapsule.notification.TencentMessageAccumulator
import io.github.venompool888.fluidcapsule.publisher.AospLiveUpdatePublisher
import io.github.venompool888.fluidcapsule.publisher.NotificationDeviceProfile
import io.github.venompool888.fluidcapsule.publisher.NotificationFactory
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PixelNotificationTest {
    @Test
    fun uppercaseHttpSchemeIsValidForVerificationAction() {
        assertEquals("https", io.github.venompool888.fluidcapsule.action.OpenOriginalActivity
            .safeVerificationUri("HTTPS://example.test/verify")?.scheme)
        assertEquals("http", io.github.venompool888.fluidcapsule.action.OpenOriginalActivity
            .safeVerificationUri("HtTp://example.test/verify")?.scheme)
        assertNull(io.github.venompool888.fluidcapsule.action.OpenOriginalActivity
            .safeVerificationUri("javascript:alert(1)"))
    }

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun senderAvatarWinsOverGenericLargeIcon() {
        val source = messageNotification(latestHasAvatar = true, accentColor = 0xFF1A73E8.toInt())
        val normalized = NotificationNormalizer.normalize(source)
        assertNotNull(normalized.senderIcon)
        assertNotNull(normalized.largeIcon)
        assertSame(normalized.senderIcon, normalized.preferredLargeIcon)
        assertEquals("latest", normalized.primaryText)
        assertEquals(0xFF1A73E8.toInt(), normalized.accentColor)
    }

    @Test
    fun missingLatestAvatarDoesNotBorrowAnotherSendersFace() {
        val normalized = NotificationNormalizer.normalize(messageNotification(latestHasAvatar = false))
        assertNull(normalized.senderIcon)
        assertSame(normalized.largeIcon, normalized.preferredLargeIcon)
        assertEquals(Notification.COLOR_DEFAULT, normalized.accentColor)
    }

    @Test
    fun sourceIconHintPreservesPromotionAvatarAccentColorAndPrivacyVersion() {
        val now = System.currentTimeMillis()
        val postedAt = now - 30_000L
        val sourceColor = 0xFF0088CC.toInt()
        val avatar = icon()
        val builder = NotificationFactory.baseBuilder(
            context = context,
            event = CapsuleEvent(
                sourcePackage = "test.only",
                sourceLabel = "TEST ONLY",
                sourceSmallIcon = Icon.createWithResource(context, R.drawable.ic_content_copy),
                sourceLargeIcon = avatar,
                eventId = "test-only:pixel",
                kind = CapsuleKind.NOTIFICATION,
                title = "TEST ONLY",
                shortText = "TEST",
                body = "NO ACTION REQUIRED",
                action = CapsuleAction.None,
                privacy = CapsulePrivacy.HIDE_SENSITIVE,
                createdAtMillis = now,
                expiresAtMillis = now + 60_000,
                dedupeKey = "test-only:pixel",
                accentColor = sourceColor,
                sourcePostedAtMillis = postedAt,
            ),
            onlyAlertOnce = false,
        )
        val notification = builder.addExtras(Bundle().apply {
            putBoolean("android.requestPromotedOngoing", true)
        }).build()
        val expected = NotificationDeviceProfile.detect(
            Build.MANUFACTURER, Build.BRAND, Build.MODEL,
        ).preferSourceSmallIcon
        assertEquals(expected, notification.extras.getBoolean(NotificationFactory.EXTRA_PREFER_SMALL_ICON))
        assertEquals(expected, notification.publicVersion.extras.getBoolean(NotificationFactory.EXTRA_PREFER_SMALL_ICON))
        assertEquals(R.drawable.ic_content_copy, notification.smallIcon.resId)
        assertNotNull(notification.getLargeIcon())
        assertNull(notification.publicVersion.getLargeIcon())
        assertEquals(sourceColor, notification.color)
        assertEquals(sourceColor, notification.publicVersion.color)
        assertFalse(notification.extras.getBoolean(Notification.EXTRA_COLORIZED))
        assertEquals(0, notification.flags and Notification.FLAG_ONLY_ALERT_ONCE)
        assertEquals(postedAt, notification.`when`)
        assertTrue(notification.extras.getBoolean(Notification.EXTRA_SHOW_WHEN))
        assertFalse(notification.publicVersion.extras.getBoolean(Notification.EXTRA_SHOW_WHEN))
        val requestedExtra = notification.extras.getBoolean("android.requestPromotedOngoing")
        assertTrue(requestedExtra)
        assertTrue(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
        // Stock API 36 used the earlier colorized eligibility rule. Pixel API 37
        // uses the explicit promotion request, while this test's icon/privacy
        // assertions apply to both versions.
        if (Build.VERSION.SDK_INT >= 37) assertTrue(notification.hasPromotableCharacteristics())
        assertEquals(
            context.getString(R.string.notif_public_unlock_hint),
            notification.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT),
        )
    }

    @Test
    fun pixelOtpOmitsFakeProgressBarAndStaysPromotable() {
        val now = System.currentTimeMillis()
        val event = CapsuleEvent(
            sourcePackage = "test.only",
            sourceLabel = null,
            eventId = "test-only:pixel-otp",
            kind = CapsuleKind.OTP,
            title = "测试验证码",
            shortText = "482913",
            body = "5 分钟内有效 · 点击复制",
            action = CapsuleAction.CopySensitiveText("482913"),
            privacy = CapsulePrivacy.SHOW_FULL,
            createdAtMillis = now,
            expiresAtMillis = now + 60_000,
            dedupeKey = "test-only:pixel-otp",
        )
        val pixelNotification = AospLiveUpdatePublisher.buildNotification(
            context = context,
            event = event,
            onlyAlertOnce = false,
            deviceProfile = NotificationDeviceProfile.PIXEL,
        )
        assertEquals(NotificationFactory.DEFAULT_ACCENT_COLOR, pixelNotification.color)
        assertFalse(pixelNotification.extras.getBoolean(Notification.EXTRA_COLORIZED))
        assertNull(pixelNotification.extras.getCharSequence(Notification.EXTRA_SUB_TEXT))
        assertNotEquals(
            Notification.ProgressStyle::class.java.name,
            pixelNotification.extras.getString(Notification.EXTRA_TEMPLATE),
        )
        assertEquals(0, pixelNotification.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
        assertEquals(
            listOf(R.drawable.ic_content_copy, R.drawable.ic_close),
            pixelNotification.actions.map { it.getIcon().resId },
        )
        if (Build.VERSION.SDK_INT >= 37) assertTrue(pixelNotification.hasPromotableCharacteristics())

        val oppoNotification = AospLiveUpdatePublisher.buildNotification(
            context = context,
            event = event,
            onlyAlertOnce = true,
            deviceProfile = NotificationDeviceProfile.OPPO,
        )
        assertEquals(
            Notification.ProgressStyle::class.java.name,
            oppoNotification.extras.getString(Notification.EXTRA_TEMPLATE),
        )
        assertTrue(oppoNotification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
    }

    @Test
    fun multilineNotificationUsesPromotableBigTextStyle() {
        val now = System.currentTimeMillis()
        val notification = AospLiveUpdatePublisher.buildNotification(
            context = context,
            event = CapsuleEvent(
                sourcePackage = "com.whatsapp",
                sourceLabel = "WhatsApp",
                eventId = "test-only:big-text",
                kind = CapsuleKind.NOTIFICATION,
                title = "Elva",
                shortText = "Elva",
                body = "第一条消息 · 第二条消息",
                expandedBody = "第一条消息\n第二条消息",
                action = CapsuleAction.None,
                privacy = CapsulePrivacy.SHOW_FULL,
                createdAtMillis = now,
                expiresAtMillis = now + 60_000,
                dedupeKey = "test-only:big-text",
                accentColor = 0xFF25D366.toInt(),
            ),
            deviceProfile = NotificationDeviceProfile.PIXEL,
        )
        assertEquals(
            Notification.BigTextStyle::class.java.name,
            notification.extras.getString(Notification.EXTRA_TEMPLATE),
        )
        assertEquals(
            "第一条消息\n第二条消息",
            notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
        )
        assertEquals(0xFF25D366.toInt(), notification.color)
        assertFalse(notification.extras.getBoolean(Notification.EXTRA_COLORIZED))
        if (Build.VERSION.SDK_INT >= 37) assertTrue(notification.hasPromotableCharacteristics())
    }

    @Test
    fun progressNotificationUsesColoredProgressStyleAndStaysPromotable() {
        val now = System.currentTimeMillis()
        val notification = AospLiveUpdatePublisher.buildNotification(
            context = context,
            event = CapsuleEvent(
                sourcePackage = "com.sankuai.meituan",
                sourceLabel = "美团",
                eventId = "test-only:progress",
                kind = CapsuleKind.CUSTOM,
                title = "美团订单",
                shortText = "配送中",
                body = "骑手正在配送中",
                action = CapsuleAction.None,
                privacy = CapsulePrivacy.SHOW_FULL,
                createdAtMillis = now,
                expiresAtMillis = now + 60_000,
                dedupeKey = "test-only:progress",
                progress = 72,
                progressMax = 100,
                accentColor = 0xFFFFB000.toInt(),
            ),
            deviceProfile = NotificationDeviceProfile.PIXEL,
        )
        assertEquals(
            Notification.ProgressStyle::class.java.name,
            notification.extras.getString(Notification.EXTRA_TEMPLATE),
        )
        assertFalse(notification.extras.getBoolean(Notification.EXTRA_COLORIZED))
        if (Build.VERSION.SDK_INT >= 37) assertTrue(notification.hasPromotableCharacteristics())
    }

    @Test
    fun verificationAndReplyActionsUseSemanticIcons() {
        val now = System.currentTimeMillis()
        val original = PendingIntent.getActivity(
            context,
            9200,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val linkNotification = NotificationFactory.baseBuilder(context, CapsuleEvent(
            sourcePackage = "test.only",
            sourceLabel = "TEST ONLY",
            eventId = "test-only:verify-link",
            kind = CapsuleKind.VERIFICATION,
            title = "验证请求",
            shortText = "待验证",
            body = "点击打开验证链接",
            action = CapsuleAction.OpenVerificationLink("https://example.test/verify?token=fake"),
            privacy = CapsulePrivacy.HIDE_SENSITIVE,
            createdAtMillis = now,
            expiresAtMillis = now + 60_000,
            dedupeKey = "test-only:verify-link",
        )).build()
        assertEquals(context.getString(R.string.notif_action_open_link), linkNotification.actions.first().title.toString())
        assertEquals(R.drawable.ic_open_in_new, linkNotification.actions.first().getIcon().resId)
        assertEquals(R.drawable.ic_close, linkNotification.actions[1].getIcon().resId)
        assertNotNull(linkNotification.contentIntent)

        val emailNotification = NotificationFactory.baseBuilder(context, CapsuleEvent(
            sourcePackage = "com.google.android.gm",
            sourceLabel = "Gmail",
            eventId = "test-only:verify-email",
            kind = CapsuleKind.VERIFICATION,
            title = "验证请求 · Gmail",
            shortText = "待验证",
            body = "点击查看验证邮件",
            action = CapsuleAction.OpenOriginal(original),
            privacy = CapsulePrivacy.HIDE_SENSITIVE,
            createdAtMillis = now,
            expiresAtMillis = now + 60_000,
            dedupeKey = "test-only:verify-email",
        )).build()
        assertEquals(context.getString(R.string.notif_action_view_email), emailNotification.actions.first().title.toString())
        assertEquals(R.drawable.ic_mail, emailNotification.actions.first().getIcon().resId)

        val messageNotification = NotificationFactory.baseBuilder(context, CapsuleEvent(
            sourcePackage = "test.messenger",
            sourceLabel = "Messenger",
            eventId = "test-only:verify-msg",
            kind = CapsuleKind.VERIFICATION,
            title = "验证请求 · Messenger",
            shortText = "待验证",
            body = "点击查看验证消息",
            action = CapsuleAction.OpenOriginal(original),
            privacy = CapsulePrivacy.HIDE_SENSITIVE,
            createdAtMillis = now,
            expiresAtMillis = now + 60_000,
            dedupeKey = "test-only:verify-msg",
        )).build()
        assertEquals(context.getString(R.string.notif_action_view_message), messageNotification.actions.first().title.toString())
        assertEquals(R.drawable.ic_message, messageNotification.actions.first().getIcon().resId)

        val wechatNotification = NotificationFactory.baseBuilder(context, CapsuleEvent(
            sourcePackage = TencentMessageAccumulator.WECHAT_PACKAGE,
            sourceLabel = "微信",
            eventId = "test-only:wechat-reply",
            kind = CapsuleKind.NOTIFICATION,
            title = "微信好友",
            shortText = "微信好友",
            body = "在吗",
            action = CapsuleAction.OpenOriginal(original),
            privacy = CapsulePrivacy.SHOW_FULL,
            createdAtMillis = now,
            expiresAtMillis = now + 60_000,
            dedupeKey = "test-only:wechat-reply",
        )).build()
        assertEquals(
            listOf(
                context.getString(R.string.notif_action_open_reply),
                context.getString(R.string.notif_action_dismiss),
            ),
            wechatNotification.actions.map { it.title.toString() },
        )
        assertEquals(
            listOf(R.drawable.ic_reply, R.drawable.ic_close),
            wechatNotification.actions.map { it.getIcon().resId },
        )
    }

    @Test
    fun otpWithVerificationLinkOffersCopyAndOpenActions() {
        val now = System.currentTimeMillis()
        val notification = NotificationFactory.baseBuilder(context, CapsuleEvent(
            sourcePackage = "test.only",
            eventId = "test-only:otp-and-link",
            kind = CapsuleKind.OTP,
            title = "验证码",
            shortText = "482913",
            body = "点击复制",
            action = CapsuleAction.CopySensitiveText("482913"),
            privacy = CapsulePrivacy.HIDE_SENSITIVE,
            createdAtMillis = now,
            expiresAtMillis = now + 60_000,
            dedupeKey = "test-only:otp-and-link",
            verificationUrl = "https://example.test/verify?token=fake",
        )).build()
        assertEquals(
            listOf(
                context.getString(R.string.notif_action_copy_otp),
                context.getString(R.string.notif_action_open_link),
            ),
            notification.actions.map { it.title.toString() },
        )
        assertEquals(
            listOf(R.drawable.ic_content_copy, R.drawable.ic_open_in_new),
            notification.actions.map { it.getIcon().resId },
        )
    }

    @Test
    fun serviceBrandingAppliesAccentColorAndPixelSmallIconHint() {
        val pixelServiceNotification = NotificationFactory.applyServiceBranding(
            Notification.Builder(context, NotificationFactory.KEEP_ALIVE_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_capsule)
                .setContentTitle("流体胶囊正在运行"),
            deviceProfile = NotificationDeviceProfile.PIXEL,
        ).build()
        assertEquals(NotificationFactory.DEFAULT_ACCENT_COLOR, pixelServiceNotification.color)
        assertFalse(pixelServiceNotification.extras.getBoolean(Notification.EXTRA_COLORIZED))
        assertTrue(pixelServiceNotification.extras.getBoolean(NotificationFactory.EXTRA_PREFER_SMALL_ICON))

        val samsungServiceNotification = NotificationFactory.applyServiceBranding(
            Notification.Builder(context, NotificationFactory.KEEP_ALIVE_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_capsule)
                .setContentTitle("流体胶囊正在运行"),
            deviceProfile = NotificationDeviceProfile.SAMSUNG,
        ).build()
        assertEquals(NotificationFactory.DEFAULT_ACCENT_COLOR, samsungServiceNotification.color)
        assertFalse(samsungServiceNotification.extras.getBoolean(NotificationFactory.EXTRA_PREFER_SMALL_ICON))
    }

    private fun messageNotification(
        latestHasAvatar: Boolean,
        accentColor: Int = Notification.COLOR_DEFAULT,
    ): StatusBarNotification {
        val first = Person.Builder().setName("First").setIcon(icon()).build()
        val latest = Person.Builder().setName("Latest")
            .also { if (latestHasAvatar) it.setIcon(icon()) }.build()
        val notification = Notification.Builder(context, NotificationFactory.CAPSULE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_capsule)
            .setLargeIcon(icon())
            .setColor(accentColor)
            .setStyle(Notification.MessagingStyle(Person.Builder().setName("Me").build())
                .addMessage("first", 1, first)
                .addMessage("latest", 2, latest))
            .build()
        return StatusBarNotification(context.packageName, context.packageName, 1, null,
            Process.myUid(), Process.myPid(), 0, notification, Process.myUserHandle(), 2)
    }

    private fun icon() = Icon.createWithBitmap(Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888))
}
