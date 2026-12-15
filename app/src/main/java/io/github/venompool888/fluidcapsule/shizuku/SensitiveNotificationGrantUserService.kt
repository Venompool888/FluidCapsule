package io.github.venompool888.fluidcapsule.shizuku

import android.content.Context
import android.os.Binder
import android.os.Process
import androidx.annotation.Keep
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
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

    private val activeRebindLatch = AtomicReference<CountDownLatch?>(null)

    override fun destroy() {
        // Never kill the UserService mid-way between disallow_listener and allow_listener;
        // wait briefly for the recovery/allow step so the listener cannot be stranded off.
        activeRebindLatch.get()?.let { latch ->
            runCatching { latch.await(DESTROY_GRACE_MS, TimeUnit.MILLISECONDS) }
        }
        exitProcess(0)
    }

    override fun grantSensitiveNotifications(): String {
        val userId = resolveTargetUserId()
        return executeGrantFlow(
            userId = userId,
            commandRunner = { args -> runCommand(*args) },
            sleeper = { delayMs -> Thread.sleep(delayMs) },
            onEnterCriticalRebind = {
                val latch = CountDownLatch(1)
                activeRebindLatch.set(latch)
                latch
            },
            onExitCriticalRebind = { latch ->
                latch.countDown()
                activeRebindLatch.compareAndSet(latch, null)
            },
        )
    }

    internal data class CommandResult(
        val exitCode: Int,
        val output: String,
    )

    private fun runCommand(vararg command: String): CommandResult {
        return try {
            val process = ProcessBuilder(*command)
                .redirectErrorStream(true)
                .start()
            var captured = ""
            val readerThread = Thread(
                {
                    captured = runCatching {
                        readBoundedOutput(process.inputStream, MAX_OUTPUT_BYTES)
                    }.getOrDefault("")
                },
                "FcShizuku-stdout",
            ).apply {
                isDaemon = true
                start()
            }
            val finished = process.waitFor(COMMAND_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                readerThread.join(READER_JOIN_TIMEOUT_MS)
                return CommandResult(-1, "timeout")
            }
            readerThread.join(READER_JOIN_NORMAL_MS)
            CommandResult(process.exitValue(), captured.trim())
        } catch (t: Throwable) {
            CommandResult(-1, t.message.orEmpty().ifBlank { t.javaClass.simpleName })
        }
    }

    companion object {
        const val APP_PACKAGE = "io.github.venompool888.fluidcapsule"
        const val LISTENER_COMPONENT =
            "io.github.venompool888.fluidcapsule/io.github.venompool888.fluidcapsule.notification.CapsuleNotificationListenerService"
        internal const val BIN_CMD = "/system/bin/cmd"
        internal const val BIN_SETTINGS = "/system/bin/settings"
        private const val OP_RECEIVE_SENSITIVE_NOTIFICATIONS = "RECEIVE_SENSITIVE_NOTIFICATIONS"
        private const val PER_USER_RANGE = 100_000
        internal const val COMMAND_TIMEOUT_MS = 2_000L
        internal const val REBIND_DELAY_MS = 200L
        internal const val MAX_OUTPUT_BYTES = 2 * 1024
        internal const val MAX_COMMANDS = 4
        internal const val WORST_CASE_TOTAL_MS = (COMMAND_TIMEOUT_MS * MAX_COMMANDS) + REBIND_DELAY_MS
        private const val READER_JOIN_TIMEOUT_MS = 150L
        private const val READER_JOIN_NORMAL_MS = 250L
        private const val DESTROY_GRACE_MS = 2_500L

        const val RESULT_OK_REBOUND = "OK:rebound"
        const val RESULT_OK_APPOPS_ONLY = "OK:appops_only"

        internal fun resolveTargetUserId(
            callingUid: Int = runCatching { Binder.getCallingUid() }.getOrDefault(-1),
            myUid: Int = runCatching { Process.myUid() }.getOrDefault(0),
        ): Int {
            val effectiveUid = if (callingUid > 0) callingUid else myUid
            return (effectiveUid / PER_USER_RANGE).coerceAtLeast(0)
        }

        internal fun buildAppOpsCommand(userId: Int): Array<String> = arrayOf(
            BIN_CMD,
            "appops",
            "set",
            "--user",
            userId.toString(),
            APP_PACKAGE,
            OP_RECEIVE_SENSITIVE_NOTIFICATIONS,
            "allow",
        )

        internal fun buildGetListenersCommand(userId: Int): Array<String> = arrayOf(
            BIN_SETTINGS,
            "--user",
            userId.toString(),
            "get",
            "secure",
            "enabled_notification_listeners",
        )

        internal fun buildDisallowListenerCommand(userId: Int): Array<String> = arrayOf(
            BIN_CMD,
            "notification",
            "disallow_listener",
            LISTENER_COMPONENT,
            userId.toString(),
        )

        internal fun buildAllowListenerCommand(userId: Int): Array<String> = arrayOf(
            BIN_CMD,
            "notification",
            "allow_listener",
            LISTENER_COMPONENT,
            userId.toString(),
        )

        internal fun readBoundedOutput(input: InputStream, maxBytes: Int = MAX_OUTPUT_BYTES): String {
            val captured = ByteArrayOutputStream()
            val buffer = ByteArray(512)
            input.use { stream ->
                while (true) {
                    val count = stream.read(buffer)
                    if (count < 0) break
                    val remaining = maxBytes - captured.size()
                    if (remaining > 0) {
                        captured.write(buffer, 0, minOf(count, remaining))
                    }
                    // Continue draining any surplus stdout so the child process cannot deadlock on a full pipe.
                }
            }
            return captured.toString(Charsets.UTF_8.name())
        }

        internal fun executeGrantFlow(
            userId: Int,
            commandRunner: (Array<String>) -> CommandResult,
            sleeper: (Long) -> Unit = { Thread.sleep(it) },
            onEnterCriticalRebind: () -> CountDownLatch = { CountDownLatch(1) },
            onExitCriticalRebind: (CountDownLatch) -> Unit = { it.countDown() },
        ): String {
            val appOpsResult = commandRunner(buildAppOpsCommand(userId))
            if (appOpsResult.exitCode != 0) {
                return "ERROR:appops_set_failed:${appOpsResult.exitCode}:${appOpsResult.output}"
            }

            val listenersResult = commandRunner(buildGetListenersCommand(userId))
            if (listenersResult.exitCode != 0 ||
                !containsEnabledListenerComponent(listenersResult.output, LISTENER_COMPONENT)
            ) {
                return RESULT_OK_APPOPS_ONLY
            }

            // Toggle listener off/on so NotificationManagerService recomputes mTrustedListenerUids.
            val criticalLatch = onEnterCriticalRebind()
            var disallowed = false
            try {
                val disallowResult = commandRunner(buildDisallowListenerCommand(userId))
                if (disallowResult.exitCode != 0) {
                    return "ERROR:disallow_failed:${disallowResult.exitCode}:${disallowResult.output}"
                }
                disallowed = true
                try {
                    sleeper(REBIND_DELAY_MS)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
                val allowResult = commandRunner(buildAllowListenerCommand(userId))
                disallowed = false
                if (allowResult.exitCode != 0) {
                    return "ERROR:rebind_failed:${allowResult.exitCode}:${allowResult.output}"
                }
                return RESULT_OK_REBOUND
            } finally {
                if (disallowed) {
                    // Always attempt recovery so an unexpected error/interruption never leaves
                    // NotificationListenerService disabled.
                    runCatching { commandRunner(buildAllowListenerCommand(userId)) }
                }
                onExitCriticalRebind(criticalLatch)
            }
        }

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
