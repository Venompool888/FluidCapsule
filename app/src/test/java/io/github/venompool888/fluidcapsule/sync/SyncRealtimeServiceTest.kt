package io.github.venompool888.fluidcapsule.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class SyncRealtimeServiceTest {
    @Test fun idleWaitTimeoutDoesNotTriggerExtraPulls() {
        val pulls = AtomicInteger(0)
        val waits = AtomicInteger(0)
        val active = AtomicBoolean(true)

        val runner = SyncRealtimeRunner(
            isCurrentConnection = { active.get() },
            isNetworkAvailable = { true },
            awaitNetwork = { true },
            pull = {
                pulls.incrementAndGet()
                PullOutcome(published = 0, unacknowledged = 0)
            },
            waitForMessages = {
                if (waits.incrementAndGet() >= 3) active.set(false)
                false
            },
            pauseBeforeRetry = { true },
            onRealtimeStateChanged = { _, _ -> },
            onTokenRevoked = { },
        )

        runner.run()

        assertEquals("Only initial connect pull should run across idle wait timeouts", 1, pulls.get())
        assertEquals(3, waits.get())
    }

    @Test fun waitAvailableTrueTriggersPullOncePerSignal() {
        val pulls = AtomicInteger(0)
        val waitResponses = ArrayDeque(listOf(false, true, false))
        val active = AtomicBoolean(true)

        val runner = SyncRealtimeRunner(
            isCurrentConnection = { active.get() },
            isNetworkAvailable = { true },
            awaitNetwork = { true },
            pull = {
                pulls.incrementAndGet()
                PullOutcome(published = 1, unacknowledged = 0)
            },
            waitForMessages = {
                val next = waitResponses.removeFirst()
                if (waitResponses.isEmpty()) active.set(false)
                next
            },
            pauseBeforeRetry = { true },
            onRealtimeStateChanged = { _, _ -> },
            onTokenRevoked = { },
        )

        runner.run()

        assertEquals(2, pulls.get())
    }

    @Test fun offlinePausesLoopWithoutPollingAndPullsImmediatelyOnNetworkRestore() {
        val pulls = AtomicInteger(0)
        val waits = AtomicInteger(0)
        val awaitCalls = AtomicInteger(0)
        val online = AtomicBoolean(false)
        val active = AtomicBoolean(true)
        val states = mutableListOf<Boolean>()

        val runner = SyncRealtimeRunner(
            isCurrentConnection = { active.get() },
            isNetworkAvailable = { online.get() },
            awaitNetwork = {
                awaitCalls.incrementAndGet()
                online.set(true)
                true
            },
            pull = {
                pulls.incrementAndGet()
                PullOutcome(published = 0, unacknowledged = 0)
            },
            waitForMessages = {
                waits.incrementAndGet()
                active.set(false)
                false
            },
            pauseBeforeRetry = { true },
            onRealtimeStateChanged = { connected, _ -> states.add(connected) },
            onTokenRevoked = { },
        )

        runner.run()

        assertEquals(1, awaitCalls.get())
        assertEquals(1, pulls.get())
        assertEquals(1, waits.get())
        assertFalse(states.first())
        assertTrue(states.last())
    }

    @Test fun revokedTokenStopsLoopImmediatelyWithNoBackoff() {
        val revoked = AtomicBoolean(false)
        val retries = AtomicInteger(0)

        val runner = SyncRealtimeRunner(
            isCurrentConnection = { true },
            isNetworkAvailable = { true },
            awaitNetwork = { true },
            pull = { throw SyncApi.ApiException(401, "revoked") },
            waitForMessages = { false },
            pauseBeforeRetry = { retries.incrementAndGet(); true },
            onRealtimeStateChanged = { _, _ -> },
            onTokenRevoked = { revoked.set(true) },
        )

        runner.run()

        assertTrue(revoked.get())
        assertEquals(0, retries.get())
    }

    @Test fun backoffAppliesJitterAndCapsAt60Seconds() {
        assertEquals(800L, SyncRealtimeRunner.computeBackoffDelayMs(1_000L, 0.0))
        assertEquals(1_000L, SyncRealtimeRunner.computeBackoffDelayMs(1_000L, 0.5))
        assertEquals(1_200L, SyncRealtimeRunner.computeBackoffDelayMs(1_000L, 1.0))
        assertEquals(60_000L, SyncRealtimeRunner.computeBackoffDelayMs(60_000L, 1.0))
        assertEquals(48_000L, SyncRealtimeRunner.computeBackoffDelayMs(60_000L, 0.0))

        var base = SyncRealtimeRunner.INITIAL_RETRY_MS
        repeat(10) { base = SyncRealtimeRunner.nextRetryBaseMs(base) }
        assertEquals(SyncRealtimeRunner.MAX_RETRY_MS, base)

        val recordedDelays = mutableListOf<Long>()
        val active = AtomicBoolean(true)
        val runner = SyncRealtimeRunner(
            isCurrentConnection = { active.get() },
            isNetworkAvailable = { true },
            awaitNetwork = { true },
            pull = { throw IOException("transient") },
            waitForMessages = { false },
            pauseBeforeRetry = { delay ->
                recordedDelays.add(delay)
                if (recordedDelays.size >= 3) active.set(false)
                true
            },
            onRealtimeStateChanged = { _, _ -> },
            onTokenRevoked = { },
            randomUnit = { 0.5 },
        )
        runner.run()
        assertEquals(listOf(1_000L, 2_000L, 4_000L), recordedDelays)
    }

    @Test fun disconnectReconnectRaceDoesNotStopNewConnection() {
        val guard = RealtimeLifecycleGuard()

        val genA = guard.onStart(startId = 1, deviceId = "device-A")!!
        assertTrue(guard.isCurrentGeneration(genA))
        // Duplicate onStartCommand for the same device does not spawn a second loop.
        assertNull(guard.onStart(startId = 2, deviceId = "device-A"))

        // User disconnects and immediately reconnects as device-B before loop A finishes.
        val genB = guard.onStart(startId = 3, deviceId = "device-B")!!
        assertFalse(guard.isCurrentGeneration(genA))
        assertTrue(guard.isCurrentGeneration(genB))

        // Exiting loop A must NOT stop the service or clear loop B!
        assertNull(guard.onLoopFinished(genA))
        assertTrue(guard.isCurrentGeneration(genB))

        // When loop B eventually ends cleanly, it stops using the latest startId (3).
        assertEquals(3, guard.onLoopFinished(genB))
        assertFalse(guard.isCurrentGeneration(genB))
        assertFalse(guard.isActive)

        // invalidateForStop clears isActive even while generation stays positive.
        val genC = guard.onStart(startId = 4, deviceId = "device-C")!!
        assertTrue(guard.isActive)
        assertEquals(5, guard.invalidateForStop(startId = 5))
        assertFalse(guard.isActive)
        assertFalse(guard.isCurrentGeneration(genC))
        assertNull(guard.onLoopFinished(genC))
    }
}
