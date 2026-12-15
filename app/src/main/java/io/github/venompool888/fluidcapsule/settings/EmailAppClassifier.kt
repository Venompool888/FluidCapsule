package io.github.venompool888.fluidcapsule.settings

object EmailAppClassifier {
    private val knownEmailPackages = setOf(
        "ch.protonmail.android",
        "com.android.email",
        "com.coloros.email",
        "com.fastmail.app",
        "com.fsck.k9",
        "com.google.android.gm",
        "com.heytap.email",
        "com.huawei.email",
        "com.microsoft.office.outlook",
        "com.microsoft.outlooklite",
        "com.netease.mail",
        "com.netease.mobimail",
        "com.readdle.spark",
        "com.samsung.android.email.provider",
        "com.tencent.androidqqmail",
        "com.xiaomi.email",
        "com.yahoo.mobile.client.android.mail",
        "com.zoho.mail",
        "de.tutao.tutanota",
        "eu.faircode.email",
        "me.bluemail.mail",
        "net.thunderbird.android",
        "net.thunderbird.android.beta",
        "ru.mail.mailapp",
        "ru.yandex.mail",
    )

    fun isEmailApp(packageName: String, mailtoHandlers: Set<String>): Boolean =
        packageName in mailtoHandlers || packageName in knownEmailPackages
}
