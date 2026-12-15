package io.github.venompool888.fluidcapsule.parser

import io.github.venompool888.fluidcapsule.rules.LiteralRule
import io.github.venompool888.fluidcapsule.rules.RulePack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VerificationLinkParserTest {
    @Test
    fun remoteVerificationRequestBindsOnlyOneAdjacentUrl() {
        val rules = RulePack.EMPTY.copy(
            verificationRequests = listOf(LiteralRule("confirm", "Complete email confirmation")),
        )
        val url = "https://account.example.test/confirm?token=example"
        assertEquals(url, VerificationLinkParser.parse("Complete email confirmation: $url", rules)?.url)
        assertEquals(null, VerificationLinkParser.parse(
            "Complete email confirmation in the app. Privacy policy: https://example.test/privacy", rules,
        )?.url)
        assertEquals(null, VerificationLinkParser.parse(
            "Complete email confirmation: $url https://account.example.test/other", rules,
        )?.url)
    }

    @Test
    fun remoteLinkExclusionSuppressesAction() {
        val rules = RulePack.EMPTY.copy(
            verificationRequests = listOf(LiteralRule("confirm", "Complete email confirmation")),
            linkExclusions = listOf(LiteralRule("deny", "read details")),
        )
        assertNull(VerificationLinkParser.parse(
            "Complete email confirmation: read details https://example.test/info", rules,
        ))
    }

    @Test
    fun extractsUrlBoundToEmailVerificationRequest() {
        assertEquals(
            "https://accounts.example.test/verify?token=fake-token",
            VerificationLinkParser.parse(
                "Please click the following link to verify your email address: " +
                    "https://accounts.example.test/verify?token=fake-token",
            )?.url,
        )
    }

    @Test
    fun extractsChineseVerificationLinkWithoutTrailingPunctuation() {
        assertEquals(
            "https://example.test/confirm?token=fake-token",
            VerificationLinkParser.parse(
                "请点击以下链接验证邮箱：https://example.test/confirm?token=fake-token。",
            )?.url,
        )
    }

    @Test
    fun recognizesVerificationCtaWithoutVisibleUrl() {
        assertEquals(null, VerificationLinkParser.parse("Verify your work rights")?.url)
    }

    @Test
    fun rejectsCompletedVerificationAndOrdinaryLinks() {
        listOf(
            "Your email address has been verified.",
            "How to verify your account: https://example.test/help",
            "You do not need to verify your account: https://example.test/info",
            "Please do not verify your account: https://example.test/info",
            "You no longer need to verify your account: https://example.test/info",
            "已完成验证邮箱：https://example.test/account",
            "请勿验证邮箱：https://example.test/account",
            "邮箱已验证：https://example.test/account",
            "Your package is ready. Track it at https://example.test/track/1234",
            "Read the verification guide at https://example.test/help",
            "https://example.test/verify?token=fake-token",
        ).forEach { assertNull(it, VerificationLinkParser.parse(it)) }
    }

    @Test
    fun keepsVerificationUrlWhenFooterHasUnrelatedLink() {
        assertEquals(
            "https://accounts.example.test/verify?token=fake-token",
            VerificationLinkParser.parse(
                "Verify your account by clicking https://accounts.example.test/verify?token=fake-token\n" +
                    "Privacy policy: https://example.test/privacy",
            )?.url,
        )
    }

    @Test
    fun doesNotUseUnrelatedFooterUrlAsVerificationTarget() {
        assertEquals(
            null,
            VerificationLinkParser.parse(
                "Verify your account in the app.\nPrivacy policy: https://example.test/privacy",
            )?.url,
        )
    }

    @Test
    fun doesNotBindDetailsLinkInAnotherSentence() {
        assertEquals(
            null,
            VerificationLinkParser.parse(
                "Verify your account in the app. Read details at https://example.test/info",
            )?.url,
        )
    }

    @Test
    fun doesNotBindOrdinaryLinkDespiteNearbyVerificationWording() {
        assertEquals(
            null,
            VerificationLinkParser.parse(
                "Verify your email by opening the app and read details at https://example.test/info",
            )?.url,
        )
        assertEquals(
            null,
            VerificationLinkParser.parse(
                "Verify your account. Track a package at https://example.test/track/1234",
            )?.url,
        )
    }

    @Test
    fun doesNotChooseBetweenTwoVerificationUrls() {
        assertEquals(
            null,
            VerificationLinkParser.parse(
                "Please verify your account using one of these links:\n" +
                    "https://a.example.test/verify/one\nhttps://b.example.test/verify/two",
            )?.url,
        )
    }

    @Test
    fun recognizesMagicSignInAndPasswordResetLinksAndCtas() {
        val magicCta = VerificationLinkParser.parse(
            "Your secure link to App is here.\n" +
                "Click the button below to finish signing in. This link expires in 10 minutes.",
        )
        assertEquals(VerificationLinkRequest(url = null), magicCta)

        val resetCta = VerificationLinkParser.parse(
            "Reset your password\nTap the button below to reset your store account password.",
        )
        assertEquals(VerificationLinkRequest(url = null), resetCta)

        val resetWithUrl = VerificationLinkParser.parse(
            "Activate your account\n" +
                "Please reset your password via the link https://portal.example.test/change-password/token123 to activate",
        )
        assertEquals("https://portal.example.test/change-password/token123", resetWithUrl?.url)

        assertEquals(
            "https://portal.example.test/magic?token=abc",
            VerificationLinkParser.parse(
                "请点击以下按钮完成登录：https://portal.example.test/magic?token=abc",
            )?.url,
        )
        assertEquals(
            "https://portal.example.test/reset?token=xyz",
            VerificationLinkParser.parse(
                "请点击以下链接重置您的密码：https://portal.example.test/reset?token=xyz。",
            )?.url,
        )
    }

    @Test
    fun rejectsInformationalSecondFactorAndInPersonIdNotices() {
        listOf(
            "2-Step Verification turned on. When you sign in on a new device, you'll need your second factor to verify your identity.",
            "Please make sure to bring a government issued document to verify your identity on collection.",
            "New device login. If this wasn't you, reset your password below.",
            "Your monthly statement is available. Please tap the link below or log in to your account and navigate to Statements.",
        ).forEach { assertNull(it, VerificationLinkParser.parse(it)) }
    }

    @Test
    fun parsesRussianVerificationLinksCtasAndRejectsCompletedNotices() {
        assertEquals(
            "https://portal.example.test/confirm?token=ru1",
            VerificationLinkParser.parse(
                "Подтвердите ваш email по ссылке: https://portal.example.test/confirm?token=ru1.",
            )?.url,
        )
        assertEquals(
            VerificationLinkRequest(url = null),
            VerificationLinkParser.parse("Нажмите на кнопку ниже для сброса пароля вашего аккаунта."),
        )
        assertEquals(
            "https://portal.example.test/reset?token=ru2",
            VerificationLinkParser.parse(
                "Перейдите по ссылке для сброса пароля https://portal.example.test/reset?token=ru2",
            )?.url,
        )
        listOf(
            "Ваш email уже подтверждён.",
            "Пожалуйста, не подтверждайте вход: https://example.test/help",
            "Ваш заказ готов к выдаче: https://example.test/order/42",
        ).forEach { assertNull(it, VerificationLinkParser.parse(it)) }
    }

    @Test
    fun stopsUrlAtCjkBoundaryAndDisambiguatesVerificationHostOrPathFromGenericUrls() {
        assertEquals(
            "https://example.com/v",
            VerificationLinkParser.parse("请点击https://example.com/v完成验证")?.url,
        )
        assertEquals(
            "https://example.com/confirm?token=abc",
            VerificationLinkParser.parse("请打开https://example.com/confirm?token=abc完成邮箱验证")?.url,
        )

        // When >1 URL exists and exactly one clearly matches a verification host/path, select it.
        assertEquals(
            "https://auth.acme.test/verify?token=abc",
            VerificationLinkParser.parse(
                "Verify your email for https://acme.test by clicking https://auth.acme.test/verify?token=abc",
            )?.url,
        )
        assertEquals(
            "https://acme.test/activate/xyz",
            VerificationLinkParser.parse(
                "Activate your account at https://acme.test/activate/xyz (powered by https://acme.test)",
            )?.url,
        )
    }

    @Test
    fun fixesNonRequestLeadAndSuppressesUrlLessMarketingPromotions() {
        listOf(
            "How to quickly verify your account: https://example.test/help",
            "You don't have to verify your account: https://example.test/info",
            "We will never ask you to verify your account via email.",
            "If this wasn't you, please verify your identity in settings.",
            "您已成功验证您的邮箱",
            "无需再验证您的邮箱",
            "Пожалуйста, не нужно подтверждать ваш email.",
            // URL-less promotional / marketing notices must not become priority-90 VERIFICATION.
            "立即激活您的会员账户，享限时红包优惠！",
            "Activate your account today for a 50% off coupon!",
            "Подтвердите аккаунт и получите скидку 20% по промокоду",
        ).forEach { rejected ->
            assertNull("Should reject: $rejected", VerificationLinkParser.parse(rejected))
        }

        // A negative warning in an earlier sentence must not suppress a real request in the next sentence.
        assertEquals(
            "https://auth.example.test/verify?token=ok",
            VerificationLinkParser.parse(
                "If you didn't request this, ignore it. Please verify your email: https://auth.example.test/verify?token=ok",
            )?.url,
        )
    }
}
