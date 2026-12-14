package io.github.venompool888.fluidcapsule.shizuku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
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
}
