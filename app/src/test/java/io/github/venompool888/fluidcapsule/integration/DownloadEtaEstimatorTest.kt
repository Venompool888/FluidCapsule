package io.github.venompool888.fluidcapsule.integration

import io.github.venompool888.fluidcapsule.core.CapsuleDownloadProgress
import io.github.venompool888.fluidcapsule.core.DownloadStatus
import io.github.venompool888.fluidcapsule.settings.DownloadRingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class DownloadEtaEstimatorTest {
    @Test
    fun requiresAtLeastOneProgressDeltaAndConvergesWithEwma() {
        val estimator = DownloadEtaEstimator()

        assertNull(estimator.update("dl-1", 0.10f, null, nowMillis = 0L))
        // Duplicate tick must hold null rather than hallucinating speed.
        assertNull(estimator.update("dl-1", 0.10f, null, nowMillis = 500L))

        // +10% in 1.0s => 0.10/s => 80% left => ~8s
        val firstEta = estimator.update("dl-1", 0.20f, null, nowMillis = 1_000L)
        assertEquals(8L, firstEta)

        // Duplicate tick within stall timeout holds previous ETA
        assertEquals(8L, estimator.update("dl-1", 0.20f, null, nowMillis = 2_000L))

        // Stall beyond timeout drops ETA back to null ("计算中")
        assertNull(estimator.update("dl-1", 0.20f, null, nowMillis = 15_000L))
    }

    @Test
    fun resetsOnBackwardProgressAndReturnsZeroNearCompletion() {
        val estimator = DownloadEtaEstimator()
        assertNull(estimator.update("dl-2", 0.40f, null, nowMillis = 0L))
        assertEquals(5L, estimator.update("dl-2", 0.50f, null, nowMillis = 1_000L))

        // Backward reset (e.g. next item in batch) clears old EWMA rate.
        assertNull(estimator.update("dl-2", 0.10f, null, nowMillis = 2_000L))

        assertEquals(0L, estimator.update("dl-2", 0.999f, null, nowMillis = 3_000L))
    }

    @Test
    fun prefersExplicitEtaWhenPresent() {
        val estimator = DownloadEtaEstimator()
        assertEquals(42L, estimator.update("dl-3", 0.25f, explicitEtaSeconds = 42L, nowMillis = 1_000L))
    }

    @Test
    fun formatsEtaCompactAndRingCenterAcrossModes() {
        assertEquals("Downloading", DownloadDisplayFormatter.formatEtaCompact(null, DownloadStatus.ACTIVE, indeterminate = true))
        assertEquals("Calculating", DownloadDisplayFormatter.formatEtaCompact(null, DownloadStatus.ACTIVE, indeterminate = false))
        assertEquals("Almost done", DownloadDisplayFormatter.formatEtaCompact(0L, DownloadStatus.ACTIVE, indeterminate = false))
        assertEquals("24s left", DownloadDisplayFormatter.formatEtaCompact(24L, DownloadStatus.ACTIVE, indeterminate = false))
        assertEquals("1m 20s left", DownloadDisplayFormatter.formatEtaCompact(80L, DownloadStatus.ACTIVE, indeterminate = false))
        assertEquals("15m left", DownloadDisplayFormatter.formatEtaCompact(900L, DownloadStatus.ACTIVE, indeterminate = false))
        assertEquals("1h 10m left", DownloadDisplayFormatter.formatEtaCompact(4200L, DownloadStatus.ACTIVE, indeterminate = false))
        assertEquals("Done", DownloadDisplayFormatter.formatEtaCompact(0L, DownloadStatus.COMPLETED, indeterminate = false))
        assertEquals("Failed", DownloadDisplayFormatter.formatEtaCompact(null, DownloadStatus.FAILED, indeterminate = false))

        assertEquals("剩 24秒", DownloadDisplayFormatter.formatEtaCompact(24L, DownloadStatus.ACTIVE, indeterminate = false, locale = Locale.SIMPLIFIED_CHINESE))
        assertEquals("剩 1分20秒", DownloadDisplayFormatter.formatEtaCompact(80L, DownloadStatus.ACTIVE, indeterminate = false, locale = Locale.SIMPLIFIED_CHINESE))
        assertEquals("已完成", DownloadDisplayFormatter.formatEtaCompact(0L, DownloadStatus.COMPLETED, indeterminate = false, locale = Locale.SIMPLIFIED_CHINESE))

        val ru = Locale.forLanguageTag("ru")
        assertEquals("Загрузка", DownloadDisplayFormatter.formatEtaCompact(null, DownloadStatus.ACTIVE, indeterminate = true, locale = ru))
        assertEquals("Расчёт", DownloadDisplayFormatter.formatEtaCompact(null, DownloadStatus.ACTIVE, indeterminate = false, locale = ru))
        assertEquals("Почти готово", DownloadDisplayFormatter.formatEtaCompact(0L, DownloadStatus.ACTIVE, indeterminate = false, locale = ru))
        assertEquals("Ост. 24 с", DownloadDisplayFormatter.formatEtaCompact(24L, DownloadStatus.ACTIVE, indeterminate = false, locale = ru))
        assertEquals("Ост. 1 м 20 с", DownloadDisplayFormatter.formatEtaCompact(80L, DownloadStatus.ACTIVE, indeterminate = false, locale = ru))
        assertEquals("Готово", DownloadDisplayFormatter.formatEtaCompact(0L, DownloadStatus.COMPLETED, indeterminate = false, locale = ru))
        assertEquals("Ошибка", DownloadDisplayFormatter.formatEtaCompact(null, DownloadStatus.FAILED, indeterminate = false, locale = ru))

        val withBytes = CapsuleDownloadProgress(
            status = DownloadStatus.ACTIVE,
            fraction = 0.4f,
            percent = 40,
            downloadedBytes = 48_000_000L,
            totalBytes = 120_000_000L,
            etaSeconds = 20L,
            itemLabel = "archive.zip",
        )
        assertEquals("40%", DownloadDisplayFormatter.formatRingCenter(withBytes, DownloadRingMode.PERCENT))
        assertEquals("48M", DownloadDisplayFormatter.formatRingCenter(withBytes, DownloadRingMode.SIZE))
        assertEquals("✓", DownloadDisplayFormatter.formatRingCenter(withBytes.copy(status = DownloadStatus.COMPLETED), DownloadRingMode.PERCENT))

        val withoutBytes = withBytes.copy(downloadedBytes = null, totalBytes = null)
        assertEquals("40%", DownloadDisplayFormatter.formatRingCenter(withoutBytes, DownloadRingMode.SIZE))

        val largeTotal = CapsuleDownloadProgress(
            status = DownloadStatus.ACTIVE,
            fraction = 0.5f,
            percent = 50,
            downloadedBytes = null,
            totalBytes = 4_000_000_000L,
            etaSeconds = 30L,
            itemLabel = "4gb.iso",
        )
        assertEquals("2G", DownloadDisplayFormatter.formatRingCenter(largeTotal, DownloadRingMode.SIZE))
    }
}
