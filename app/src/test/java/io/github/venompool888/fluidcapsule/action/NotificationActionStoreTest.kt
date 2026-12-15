package io.github.venompool888.fluidcapsule.action

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationActionStoreTest {
    @Test
    fun putGetTakeAndEventRemovalBehaveDeterministically() {
        var now = 1_000L
        val store = BoundedActionStore<String>(maxEntries = 4, ttlMillis = 10_000L, clock = { now })

        val tokenA = store.put("ev-1", "action-a")
        val tokenB = store.put("ev-1", "action-b")
        val tokenC = store.put("ev-2", "action-c")

        assertEquals("action-a", store.get(tokenA))
        assertEquals("action-a", store.take(tokenA))
        assertNull(store.take(tokenA))
        assertNull(store.get(tokenA))

        store.removeForEvent("ev-1")
        assertNull(store.get(tokenB))
        assertEquals("action-c", store.get(tokenC))
    }

    @Test
    fun evictsOldestEntriesBeyondCapacityAndExpiresEntriesAfterTtl() {
        var now = 1_000L
        val store = BoundedActionStore<String>(maxEntries = 3, ttlMillis = 5_000L, clock = { now })

        val t1 = store.put("e1", "a1")
        val t2 = store.put("e2", "a2")
        val t3 = store.put("e3", "a3")
        val t4 = store.put("e4", "a4")

        assertEquals(3, store.size())
        assertNull(store.get(t1))
        assertEquals("a2", store.get(t2))
        assertEquals("a3", store.get(t3))
        assertEquals("a4", store.get(t4))

        now = 6_000L
        assertNull(store.get(t2))
        assertNull(store.take(t3))
        assertEquals(0, store.size())
    }
}
