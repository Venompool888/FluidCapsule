package io.github.venompool888.fluidcapsule.shizuku

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.Locale

class SensitiveNotificationGrantManagerTest {
    @Test
    fun buildAdbGrantCommandFormatsThreeLineCommand() {
        val expected = listOf(
            "adb shell cmd appops set io.github.venompool888.fluidcapsule RECEIVE_SENSITIVE_NOTIFICATIONS allow",
            "adb shell cmd notification disallow_listener io.github.venompool888.fluidcapsule/io.github.venompool888.fluidcapsule.notification.CapsuleNotificationListenerService",
            "adb shell cmd notification allow_listener io.github.venompool888.fluidcapsule/io.github.venompool888.fluidcapsule.notification.CapsuleNotificationListenerService",
        ).joinToString("\n")

        assertEquals(expected, SensitiveNotificationGrantManager.buildAdbGrantCommand())
    }

    @Test
    fun resolveShizukuAvailabilityCoversAllStates() {
        assertEquals(
            ShizukuAvailability.NOT_INSTALLED,
            SensitiveNotificationGrantManager.resolveShizukuAvailability(
                installed = false,
                binderAlive = false,
                preV11 = false,
                permissionGranted = false,
            ),
        )
        assertEquals(
            ShizukuAvailability.NOT_RUNNING,
            SensitiveNotificationGrantManager.resolveShizukuAvailability(
                installed = true,
                binderAlive = false,
                preV11 = false,
                permissionGranted = false,
            ),
        )
        assertEquals(
            ShizukuAvailability.UNSUPPORTED_VERSION,
            SensitiveNotificationGrantManager.resolveShizukuAvailability(
                installed = true,
                binderAlive = true,
                preV11 = true,
                permissionGranted = false,
            ),
        )
        assertEquals(
            ShizukuAvailability.PERMISSION_REQUIRED,
            SensitiveNotificationGrantManager.resolveShizukuAvailability(
                installed = true,
                binderAlive = true,
                preV11 = false,
                permissionGranted = false,
            ),
        )
        assertEquals(
            ShizukuAvailability.READY,
            SensitiveNotificationGrantManager.resolveShizukuAvailability(
                installed = true,
                binderAlive = true,
                preV11 = false,
                permissionGranted = true,
            ),
        )
    }

    @Test
    fun parseGrantServiceResultHandlesSuccessAndErrorOutputs() {
        assertEquals(
            SensitiveGrantOutcome.Granted(listenerRebound = true),
            SensitiveNotificationGrantManager.parseGrantServiceResult("OK:rebound"),
        )
        assertEquals(
            SensitiveGrantOutcome.Granted(listenerRebound = false),
            SensitiveNotificationGrantManager.parseGrantServiceResult("OK:appops_only\n"),
        )
        assertEquals(
            SensitiveGrantOutcome.Failed("appops_set_failed:1:denied"),
            SensitiveNotificationGrantManager.parseGrantServiceResult("ERROR:appops_set_failed:1:denied"),
        )
        assertEquals(
            SensitiveGrantOutcome.Failed("Unexpected response from Shizuku service"),
            SensitiveNotificationGrantManager.parseGrantServiceResult(null),
        )
        assertEquals(
            SensitiveGrantOutcome.Failed("Unexpected response from Shizuku service"),
            SensitiveNotificationGrantManager.parseGrantServiceResult("unexpected"),
        )
        assertEquals(
            SensitiveGrantOutcome.Failed("Shizuku 服务返回了异常结果"),
            SensitiveNotificationGrantManager.parseGrantServiceResult(null, Locale.SIMPLIFIED_CHINESE),
        )
        assertEquals(
            SensitiveGrantOutcome.Failed("Неожиданный ответ службы Shizuku"),
            SensitiveNotificationGrantManager.parseGrantServiceResult(null, Locale.forLanguageTag("ru")),
        )
    }

    @Test
    fun containsEnabledListenerComponentMatchesColonSeparatedAndShortNames() {
        val target = SensitiveNotificationGrantUserService.LISTENER_COMPONENT
        assertTrue(SensitiveNotificationGrantUserService.containsEnabledListenerComponent(target))
        assertTrue(
            SensitiveNotificationGrantUserService.containsEnabledListenerComponent(
                "com.example/.Other:$target:com.foo/.Bar",
            ),
        )
        assertTrue(
            SensitiveNotificationGrantUserService.containsEnabledListenerComponent(
                "io.github.venompool888.fluidcapsule/.notification.CapsuleNotificationListenerService",
            ),
        )
        assertFalse(
            SensitiveNotificationGrantUserService.containsEnabledListenerComponent(
                "com.example/.Other:com.foo/.Bar",
            ),
        )
        assertFalse(SensitiveNotificationGrantUserService.containsEnabledListenerComponent(null))
        assertFalse(SensitiveNotificationGrantUserService.containsEnabledListenerComponent(""))
        assertFalse(SensitiveNotificationGrantUserService.containsEnabledListenerComponent("null"))
    }

    @Test
    fun userServiceCommandsUseAbsolutePathsAndDerivedUserId() {
        assertEquals(0, SensitiveNotificationGrantUserService.resolveTargetUserId(callingUid = 10250, myUid = 2000))
        assertEquals(10, SensitiveNotificationGrantUserService.resolveTargetUserId(callingUid = 1010250, myUid = 2000))
        assertEquals(11, SensitiveNotificationGrantUserService.resolveTargetUserId(callingUid = -1, myUid = 1110250))

        assertArrayEquals(
            arrayOf(
                "/system/bin/cmd",
                "appops",
                "set",
                "--user",
                "10",
                SensitiveNotificationGrantUserService.APP_PACKAGE,
                "RECEIVE_SENSITIVE_NOTIFICATIONS",
                "allow",
            ),
            SensitiveNotificationGrantUserService.buildAppOpsCommand(10),
        )
        assertArrayEquals(
            arrayOf(
                "/system/bin/settings",
                "--user",
                "10",
                "get",
                "secure",
                "enabled_notification_listeners",
            ),
            SensitiveNotificationGrantUserService.buildGetListenersCommand(10),
        )
        assertArrayEquals(
            arrayOf(
                "/system/bin/cmd",
                "notification",
                "disallow_listener",
                SensitiveNotificationGrantUserService.LISTENER_COMPONENT,
                "10",
            ),
            SensitiveNotificationGrantUserService.buildDisallowListenerCommand(10),
        )
        assertArrayEquals(
            arrayOf(
                "/system/bin/cmd",
                "notification",
                "allow_listener",
                SensitiveNotificationGrantUserService.LISTENER_COMPONENT,
                "10",
            ),
            SensitiveNotificationGrantUserService.buildAllowListenerCommand(10),
        )
    }

    @Test
    fun worstCaseUserServiceBudgetStaysStrictlyBelowServiceTimeout() {
        assertTrue(
            "Worst-case UserService duration (${SensitiveNotificationGrantUserService.WORST_CASE_TOTAL_MS}ms) " +
                "must stay below SERVICE_TIMEOUT_MS (${SensitiveNotificationGrantManager.SERVICE_TIMEOUT_MS}ms)",
            SensitiveNotificationGrantUserService.WORST_CASE_TOTAL_MS < SensitiveNotificationGrantManager.SERVICE_TIMEOUT_MS,
        )
    }

    @Test
    fun disallowFailureReturnsErrorAndExceptionAfterDisallowTriggersAllowRecovery() {
        val executed = mutableListOf<List<String>>()
        val disallowFail = SensitiveNotificationGrantUserService.executeGrantFlow(
            userId = 0,
            commandRunner = { cmd ->
                executed.add(cmd.toList())
                when {
                    cmd[1] == "appops" -> SensitiveNotificationGrantUserService.CommandResult(0, "")
                    cmd[0] == "/system/bin/settings" -> SensitiveNotificationGrantUserService.CommandResult(
                        0,
                        SensitiveNotificationGrantUserService.LISTENER_COMPONENT,
                    )
                    cmd.contains("disallow_listener") -> SensitiveNotificationGrantUserService.CommandResult(1, "permission denied")
                    else -> SensitiveNotificationGrantUserService.CommandResult(0, "")
                }
            },
            sleeper = { },
        )
        assertEquals("ERROR:disallow_failed:1:permission denied", disallowFail)
        assertFalse(executed.any { it.contains("allow_listener") })

        val recoveryCommands = mutableListOf<List<String>>()
        assertThrows(IllegalStateException::class.java) {
            SensitiveNotificationGrantUserService.executeGrantFlow(
                userId = 10,
                commandRunner = { cmd ->
                    recoveryCommands.add(cmd.toList())
                    if (cmd[0] == "/system/bin/settings") {
                        SensitiveNotificationGrantUserService.CommandResult(
                            0,
                            SensitiveNotificationGrantUserService.LISTENER_COMPONENT,
                        )
                    } else {
                        SensitiveNotificationGrantUserService.CommandResult(0, "")
                    }
                },
                sleeper = { throw IllegalStateException("interrupted mid-rebind") },
            )
        }
        assertTrue(
            "Expected allow_listener recovery in finally after mid-rebind failure",
            recoveryCommands.any { it.contains("allow_listener") && it.last() == "10" },
        )
    }

    @Test
    fun readBoundedOutputCapsAt2KiBAndDrainsEntireStream() {
        val payload = "A".repeat(16 * 1024).toByteArray(Charsets.UTF_8)
        val stream = ByteArrayInputStream(payload)
        val result = SensitiveNotificationGrantUserService.readBoundedOutput(stream)
        assertEquals(SensitiveNotificationGrantUserService.MAX_OUTPUT_BYTES, result.length)
        assertEquals(0, stream.available())
    }
}
