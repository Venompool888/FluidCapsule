package io.github.venompool888.fluidcapsule.sync

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import java.util.Locale
import javax.crypto.AEADBadTagException

class SyncTofuAndPullTest {
    private val keyA = Base64.getEncoder().encodeToString("peer-public-key-A".toByteArray())
    private val keyB = Base64.getEncoder().encodeToString("peer-public-key-B".toByteArray())

    private class MemoryPinStore : PeerKeyPinStore {
        val pins = linkedMapOf<String, String>()
        override fun pinnedKey(deviceId: String): String? = pins[deviceId]
        override fun pinKey(deviceId: String, publicKey: String) { pins[deviceId] = publicKey }
        override fun clearPinnedKey(deviceId: String) { pins.remove(deviceId) }
    }

    @Test fun tofuPinsOnFirstTrustAndRejectsKeyChangeWithoutOverwritingPin() {
        val store = MemoryPinStore()
        assertEquals(keyA, PeerKeyTofu.verifyOrPin(store, "dev-1", "Pixel", keyA))
        assertEquals(keyA, store.pinnedKey("dev-1"))
        assertEquals(keyA, PeerKeyTofu.verifyOrPin(store, "dev-1", "Pixel", keyA))

        val error = assertThrows(PeerKeyMismatchException::class.java) {
            PeerKeyTofu.verifyOrPin(store, "dev-1", "Pixel", keyB, Locale.ENGLISH)
        }
        assertEquals("dev-1", error.deviceId)
        assertEquals(SyncCrypto.safetyNumber(keyA), error.expectedFingerprint)
        assertEquals(SyncCrypto.safetyNumber(keyB), error.actualFingerprint)
        assertTrue(error.message!!.contains(error.expectedFingerprint))
        assertTrue(error.message!!.contains(error.actualFingerprint))
        // Pin must never be overwritten on mismatch.
        assertEquals(keyA, store.pinnedKey("dev-1"))

        val zhError = assertThrows(PeerKeyMismatchException::class.java) {
            PeerKeyTofu.verifyOrPin(store, "dev-1", "Pixel", keyB, Locale.SIMPLIFIED_CHINESE)
        }
        assertTrue(zhError.message!!.contains("安全警告"))

        val ruError = assertThrows(PeerKeyMismatchException::class.java) {
            PeerKeyTofu.verifyOrPin(store, "dev-1", "Pixel", keyB, Locale.forLanguageTag("ru"))
        }
        assertTrue(ruError.message!!.contains("Предупреждение безопасности"))
    }

    @Test fun pullRejectsUnauthorizedAndReceiveOnlySourcesWithoutDecryptingOrAcking() {
        val pinStore = MemoryPinStore()
        val unrouted = SyncDevice("dev-unrouted", "Unrouted Phone", "android-16", keyA, 100L)
        val receiveOnly = SyncDevice("dev-ro", "Another Fluid", RECEIVE_ONLY_PLATFORM, keyB, 100L)
        val state = SyncDeviceState(
            currentDeviceId = "self",
            account = "user",
            devices = listOf(unrouted, receiveOnly),
            receiveFrom = setOf("dev-ro"), // even if server listed receive-only device in receiveFrom
        )
        val messages = JSONArray()
            .put(rawMessage(1L, "ev-1", "dev-unrouted"))
            .put(rawMessage(2L, "ev-2", "dev-ro"))
            .put(rawMessage(3L, "ev-3", "dev-missing"))
        var decryptCalls = 0
        val acked = mutableListOf<Long>()
        val processed = linkedSetOf<String>()
        val errors = mutableListOf<String>()

        val outcome = SyncEngine.processPullPages(
            state = state,
            currentDeviceId = "self",
            pinStore = pinStore,
            processed = processed,
            locale = Locale.ENGLISH,
            fetchPage = { JSONObject().put("messages", messages).put("nextCursor", 3L) },
            decryptEnvelope = { _, _, _, _ -> decryptCalls++; JSONObject() },
            publishPayload = { _, _, _ -> true },
            persistProcessedBatch = { ids, newly -> ids.addAll(newly) },
            acknowledgeBatch = { acked.addAll(it) },
            reportMessageError = { errors.add(it) },
            reportSkipped = { errors.add(it) },
        )

        assertEquals(0, decryptCalls)
        assertEquals(0, outcome.published)
        assertEquals(3, outcome.unacknowledged)
        assertTrue(acked.isEmpty())
        assertTrue(processed.isEmpty())
        assertEquals(3, errors.size)
        assertTrue(pinStore.pins.isEmpty())
    }

    @Test fun pullHoldsKeyMismatchUnackedWhilePublishingAndBatchAckingValidSiblings() {
        val pinStore = MemoryPinStore()
        pinStore.pinKey("dev-compromised", keyA) // previously trusted keyA

        val trustedPeer = SyncDevice("dev-good", "Good Phone", "android-17", keyA, 100L)
        val rotatedPeer = SyncDevice("dev-compromised", "Compromised Phone", "android-17", keyB, 100L)
        val state = SyncDeviceState(
            currentDeviceId = "self",
            account = "user",
            devices = listOf(trustedPeer, rotatedPeer),
            receiveFrom = setOf("dev-good", "dev-compromised"),
        )
        val messages = JSONArray()
            .put(rawMessage(10L, "ev-good-1", "dev-good"))
            .put(rawMessage(11L, "ev-bad-key", "dev-compromised"))
            .put(rawMessage(12L, "ev-good-2", "dev-good"))
        val publishedEvents = mutableListOf<String>()
        val ackedBatches = mutableListOf<List<Long>>()
        val processed = linkedSetOf<String>()
        val errors = mutableListOf<String>()

        val outcome = SyncEngine.processPullPages(
            state = state,
            currentDeviceId = "self",
            pinStore = pinStore,
            processed = processed,
            locale = Locale.ENGLISH,
            fetchPage = { JSONObject().put("messages", messages).put("nextCursor", 12L) },
            decryptEnvelope = { eventId, _, _, _ -> JSONObject().put("eventId", eventId) },
            publishPayload = { eventId, _, _ -> publishedEvents.add(eventId); true },
            persistProcessedBatch = { ids, newly -> ids.addAll(newly) },
            acknowledgeBatch = { ackedBatches.add(it) },
            reportMessageError = { errors.add(it) },
            reportSkipped = { errors.add(it) },
        )

        assertEquals(2, outcome.published)
        assertEquals(1, outcome.unacknowledged)
        assertEquals(listOf("ev-good-1", "ev-good-2"), publishedEvents)
        assertEquals(listOf(listOf(10L, 12L)), ackedBatches)
        assertTrue("ev-good-1" in processed && "ev-good-2" in processed)
        assertFalse("ev-bad-key" in processed)
        assertEquals(keyA, pinStore.pinnedKey("dev-compromised"))
        assertEquals(keyA, pinStore.pinnedKey("dev-good"))
        assertTrue(errors.any { it.contains("Security alert") })
    }

    @Test fun pullAcksPoisonedCiphertextFromVerifiedAuthorizedPeerAndPaginatesWithCursor() {
        val pinStore = MemoryPinStore()
        val peer = SyncDevice("dev-1", "Pixel", "android-17", keyA, 100L)
        val state = SyncDeviceState("self", "user", listOf(peer), setOf("dev-1"))

        val page1 = JSONArray().apply {
            for (i in 1..100) put(rawMessage(i.toLong(), "ev-$i", "dev-1"))
        }
        val page2 = JSONArray()
            .put(rawMessage(101L, "ev-poison", "dev-1"))
            .put(rawMessage(102L, "ev-102", "dev-1"))

        val requestedCursors = mutableListOf<Long>()
        val ackedBatches = mutableListOf<List<Long>>()
        val skipped = mutableListOf<String>()
        val processed = linkedSetOf<String>()

        val outcome = SyncEngine.processPullPages(
            state = state,
            currentDeviceId = "self",
            pinStore = pinStore,
            processed = processed,
            locale = Locale.ENGLISH,
            fetchPage = { after ->
                requestedCursors.add(after)
                when (after) {
                    0L -> JSONObject().put("messages", page1).put("nextCursor", 100L)
                    100L -> JSONObject().put("messages", page2).put("nextCursor", 102L)
                    else -> JSONObject().put("messages", JSONArray()).put("nextCursor", after)
                }
            },
            decryptEnvelope = { eventId, _, _, _ ->
                if (eventId == "ev-poison") throw AEADBadTagException("corrupt tag")
                JSONObject().put("eventId", eventId)
            },
            publishPayload = { _, _, _ -> true },
            persistProcessedBatch = { ids, newly -> ids.addAll(newly) },
            acknowledgeBatch = { ackedBatches.add(it) },
            reportMessageError = { },
            reportSkipped = { skipped.add(it) },
        )

        assertEquals(listOf(0L, 100L), requestedCursors)
        assertEquals(101, outcome.published)
        assertEquals(0, outcome.unacknowledged)
        assertEquals(2, ackedBatches.size)
        assertEquals(100, ackedBatches[0].size)
        assertEquals(listOf(101L, 102L), ackedBatches[1])
        assertEquals(1, skipped.size)
        assertTrue(skipped.single().contains("ev-poison"))
    }

    private fun rawMessage(deliveryId: Long, eventId: String, sourceDeviceId: String): JSONObject =
        JSONObject()
            .put("deliveryId", deliveryId)
            .put("eventId", eventId)
            .put("sourceDeviceId", sourceDeviceId)
            .put("envelope", JSONObject().put("version", 1))
}
