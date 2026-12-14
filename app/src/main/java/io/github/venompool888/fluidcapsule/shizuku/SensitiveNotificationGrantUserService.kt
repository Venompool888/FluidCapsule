package io.github.venompool888.fluidcapsule.shizuku

import android.content.Context
import androidx.annotation.Keep
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Hardened one-shot Shizuku UserService running with shell/root privileges.
 *
 * Intentionally exposes a zero-parameter grant method targeting only FluidCapsule's own
 * package and NotificationListenerService component, and must never access app-private UI or prefs.
 */
@Keep
class SensitiveNotificationGrantUserService() : ISensitiveNotificationGrantService.Stub() {
    @Keep
    constructor(@Suppress("UNUSED_PARAMETER") context: Context) : this()

    override fun destroy() {
        exitProcess(0)
    }

    override fun grantSensitiveNotifications(): String {
        val appOpsResult = runCommand(
            "cmd",
            "appops",
            "set",
            APP_PACKAGE,
            OP_RECEIVE_SENSITIVE_NOTIFICATIONS,
            "allow",
        )
        if (appOpsResult.exitCode != 0) {
            return "ERROR:appops_set_failed:${appOpsResult.exitCode}:${appOpsResult.output}"
        }

        val listenersResult = runCommand(
            "settings",
            "get",
            "secure",
            "enabled_notification_listeners",
        )
        if (listenersResult.exitCode != 0 ||
            !containsEnabledListenerComponent(listenersResult.output, LISTENER_COMPONENT)
        ) {
            return RESULT_OK_APPOPS_ONLY
        }

        // Toggle listener off/on so NotificationManagerService recomputes mTrustedListenerUids.
        runCommand("cmd", "notification", "disallow_listener", LISTENER_COMPONENT)
        try {
            Thread.sleep(REBIND_DELAY_MS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        val allowListenerResult = runCommand("cmd", "notification", "allow_listener", LISTENER_COMPONENT)
        if (allowListenerResult.exitCode != 0) {
            return "ERROR:rebind_failed:${allowListenerResult.exitCode}:${allowListenerResult.output}"
        }
        return RESULT_OK_REBOUND
    }

    private data class CommandResult(
        val exitCode: Int,
        val output: String,
    )

    private fun runCommand(vararg command: String): CommandResult {
        return try {
            val process = ProcessBuilder(*command)
                .redirectErrorStream(true)
                .start()
            var captured = ""
            val readerThread = Thread {
                captured = runCatching {
                    process.inputStream.bufferedReader().use { it.readText() }
                }.getOrDefault("")
            }.apply {
                isDaemon = true
                start()
            }
            val finished = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                readerThread.join(250L)
                return CommandResult(-1, "timeout")
            }
            readerThread.join(500L)
            CommandResult(process.exitValue(), captured.trim())
        } catch (t: Throwable) {
            CommandResult(-1, t.message.orEmpty().ifBlank { t.javaClass.simpleName })
        }
    }

    companion object {
        const val APP_PACKAGE = "io.github.venompool888.fluidcapsule"
        const val LISTENER_COMPONENT =
            "io.github.venompool888.fluidcapsule/io.github.venompool888.fluidcapsule.notification.CapsuleNotificationListenerService"
        private const val OP_RECEIVE_SENSITIVE_NOTIFICATIONS = "RECEIVE_SENSITIVE_NOTIFICATIONS"
        private const val COMMAND_TIMEOUT_SECONDS = 5L
        private const val REBIND_DELAY_MS = 200L

        const val RESULT_OK_REBOUND = "OK:rebound"
        const val RESULT_OK_APPOPS_ONLY = "OK:appops_only"

        internal fun containsEnabledListenerComponent(
            rawSetting: String?,
            targetComponent: String = LISTENER_COMPONENT,
        ): Boolean {
            if (rawSetting.isNullOrBlank() || rawSetting.trim().equals("null", ignoreCase = true)) {
                return false
            }
            val normalizedTarget = normalizeComponent(targetComponent) ?: return false
            return rawSetting
                .split(':')
                .asSequence()
                .mapNotNull(::normalizeComponent)
                .any { it == normalizedTarget }
        }

        private fun normalizeComponent(component: String): Pair<String, String>? {
            val trimmed = component.trim()
            val slashIndex = trimmed.indexOf('/')
            if (slashIndex <= 0 || slashIndex >= trimmed.lastIndex) return null
            val pkg = trimmed.substring(0, slashIndex)
            val cls = trimmed.substring(slashIndex + 1)
            val fullCls = if (cls.startsWith('.')) "$pkg$cls" else cls
            return pkg to fullCls
        }
    }
}
