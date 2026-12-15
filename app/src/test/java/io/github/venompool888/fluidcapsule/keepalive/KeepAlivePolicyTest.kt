package io.github.venompool888.fluidcapsule.keepalive

import android.content.Intent
import android.content.pm.ServiceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class KeepAlivePolicyTest {
    @Test
    fun keepAliveForegroundGuardUsesExplicitSpecialUseTypeAndHandlesRefusals() {
        assertEquals(
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            KeepAliveForegroundGuard.FOREGROUND_SERVICE_TYPE,
        )

        assertTrue(KeepAliveForegroundGuard.runStartSafely(startAction = {}))

        var refusedType: Class<*>? = null
        val illegalStateResult = KeepAliveForegroundGuard.runStartSafely(
            startAction = { throw IllegalStateException("background FGS blocked") },
            onRefused = { refusedType = it.javaClass },
        )
        assertFalse(illegalStateResult)
        assertEquals(IllegalStateException::class.java, refusedType)

        refusedType = null
        val securityResult = KeepAliveForegroundGuard.runStartSafely(
            startAction = { throw SecurityException("missing FGS specialUse permission") },
            onRefused = { refusedType = it.javaClass },
        )
        assertFalse(securityResult)
        assertEquals(SecurityException::class.java, refusedType)

        // Unrelated runtime errors must still propagate rather than being silently swallowed.
        try {
            KeepAliveForegroundGuard.runStartSafely(startAction = { throw IllegalArgumentException("bug") })
            fail("Unexpected RuntimeException should not be swallowed")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun bootReceiverPolicyHandlesExpectedActionsAndSurvivesSecurityException() {
        assertTrue(BootReceiverPolicy.isHandledAction(Intent.ACTION_BOOT_COMPLETED))
        assertTrue(BootReceiverPolicy.isHandledAction(Intent.ACTION_MY_PACKAGE_REPLACED))
        assertFalse(BootReceiverPolicy.isHandledAction("android.intent.action.USER_PRESENT"))
        assertFalse(BootReceiverPolicy.isHandledAction(null))

        var syncUpdated = false
        var keepAliveStarted = false
        assertFalse(
            BootReceiverPolicy.handleBootEvent(
                action = "android.intent.action.VIEW",
                keepAliveEnabled = { true },
                updateSyncService = { syncUpdated = true },
                startKeepAliveService = { keepAliveStarted = true },
            ),
        )
        assertFalse(syncUpdated)
        assertFalse(keepAliveStarted)

        // When keepAliveEnabled == false, updates sync service but does NOT start KeepAliveService.
        assertFalse(
            BootReceiverPolicy.handleBootEvent(
                action = Intent.ACTION_BOOT_COMPLETED,
                keepAliveEnabled = { false },
                updateSyncService = { syncUpdated = true },
                startKeepAliveService = { keepAliveStarted = true },
            ),
        )
        assertTrue(syncUpdated)
        assertFalse(keepAliveStarted)

        // When sync service throws SecurityException, KeepAliveService still attempts to start cleanly.
        val refusedErrors = mutableListOf<RuntimeException>()
        val startedAfterSyncRefusal = BootReceiverPolicy.handleBootEvent(
            action = Intent.ACTION_MY_PACKAGE_REPLACED,
            keepAliveEnabled = { true },
            updateSyncService = { throw SecurityException("sync FGS refused") },
            startKeepAliveService = { keepAliveStarted = true },
            onStartRefused = { refusedErrors.add(it) },
        )
        assertTrue(startedAfterSyncRefusal)
        assertTrue(keepAliveStarted)
        assertEquals(1, refusedErrors.size)
        assertTrue(refusedErrors[0] is SecurityException)

        // When KeepAliveService start itself throws SecurityException, returns false without crashing.
        refusedErrors.clear()
        val refusedKeepAlive = BootReceiverPolicy.handleBootEvent(
            action = Intent.ACTION_BOOT_COMPLETED,
            keepAliveEnabled = { true },
            updateSyncService = {},
            startKeepAliveService = { throw SecurityException("keepalive FGS refused") },
            onStartRefused = { refusedErrors.add(it) },
        )
        assertFalse(refusedKeepAlive)
        assertEquals(1, refusedErrors.size)
        assertTrue(refusedErrors[0] is SecurityException)
    }
}
