package io.github.venompool888.fluidcapsule.cli

import io.github.venompool888.fluidcapsule.history.NotificationHistoryEntry
import io.github.venompool888.fluidcapsule.sync.RECEIVE_ONLY_PLATFORM
import io.github.venompool888.fluidcapsule.sync.SyncDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FluidCapsuleCliReceiverTest {
    @Test fun syncReceiveAllFiltersOutSelfAndReceiveOnlyDevices() {
        val devices = listOf(
            SyncDevice("self", "My Fluid", RECEIVE_ONLY_PLATFORM, "k0", 1L),
            SyncDevice("other-fluid", "Tablet Fluid", RECEIVE_ONLY_PLATFORM, "k1", 1L),
            SyncDevice("pixel", "Pixel 9", "android-17", "k2", 1L),
            SyncDevice("galaxy", "Galaxy S25", "android-16", "k3", 1L),
        )
        val selected = FluidCapsuleCliReceiver.selectReceiveAllDeviceIds(devices, "self")
        assertEquals(linkedSetOf("pixel", "galaxy"), selected)
    }

    @Test fun historyExportPacksMultipleRowsUnderLimitAndAdvancesCursor() {
        val entries = (1L..10L).map { id ->
            entry(id = id, text = "Message body $id " + "x".repeat(400))
        }
        val packed = FluidCapsuleCliReceiver.packHistoryExportPage(
            afterId = 0L,
            limit = 10,
            snapshotMaxId = 10L,
            entries = entries,
            pageHasMore = false,
            pageNextAfterId = null,
            maxBytes = 2_500,
        )
        val rawBytes = packed.toString().toByteArray(Charsets.UTF_8).size
        assertTrue("Expected <= 2500 bytes, got $rawBytes", rawBytes <= 2_500)
        val count = packed.getInt("count")
        assertTrue("Expected partial batch fit", count in 1..9)
        assertTrue(packed.getBoolean("hasMore"))
        assertEquals(count.toLong(), packed.getLong("nextAfterId"))
        assertFalse(packed.has("truncatedCount"))
    }

    @Test fun historyExportTruncatesOversizedSingleRowInsteadOfDeadlockingPagination() {
        val hugeBody = "验证码 123456 " + "长文本内容\"\\n".repeat(12_000)
        val oversized = entry(id = 42L, text = hugeBody)
        val nextNormal = entry(id = 43L, text = "Normal message after oversized")

        val packed = FluidCapsuleCliReceiver.packHistoryExportPage(
            afterId = 41L,
            limit = 25,
            snapshotMaxId = 50L,
            entries = listOf(oversized, nextNormal),
            pageHasMore = false,
            pageNextAfterId = null,
            maxBytes = FluidCapsuleCliReceiver.MAX_EXPORT_BYTES,
        )

        val encodedBytes = packed.toString().toByteArray(Charsets.UTF_8).size
        assertTrue("Export exceeded 64 KiB: $encodedBytes", encodedBytes <= FluidCapsuleCliReceiver.MAX_EXPORT_BYTES)
        assertEquals(1, packed.getInt("count"))
        assertEquals(1, packed.getInt("truncatedCount"))
        assertTrue(packed.getBoolean("hasMore"))
        // Cursor MUST advance to 42 so the caller moves past the oversized row to 43 without deadlocking.
        assertEquals(42L, packed.getLong("nextAfterId"))
        val exportedEntry = packed.getJSONArray("entries").getJSONObject(0)
        assertEquals(42L, exportedEntry.getLong("id"))
        assertTrue(exportedEntry.getBoolean("truncated"))
    }

    private fun entry(id: Long, text: String) = NotificationHistoryEntry(
        id = id,
        sourcePackage = "com.example.app",
        sourceLabel = "Example",
        title = "Title $id",
        primaryText = text,
        combinedText = text,
        postedAtMillis = 1_000L + id,
        capturedAtMillis = 2_000L + id,
        decision = "PUBLISHED",
        decisionDetail = "ok",
    )
}
