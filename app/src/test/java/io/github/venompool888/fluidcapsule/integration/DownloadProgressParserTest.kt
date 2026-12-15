package io.github.venompool888.fluidcapsule.integration

import android.app.Notification
import io.github.venompool888.fluidcapsule.core.DownloadStatus
import io.github.venompool888.fluidcapsule.notification.NormalizedNotification
import io.github.venompool888.fluidcapsule.settings.DownloadRingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadProgressParserTest {
    @Test
    fun parsesRealGoogleDriveIntMaxValueIndeterminateDeterminateAndCompletion() {
        val initialDrive = notification(
            packageName = DownloadProgressParser.GOOGLE_DRIVE_PACKAGE,
            title = "Downloading 1 item",
            subText = "venompool886@gmail.com",
            progress = 0,
            progressMax = Int.MAX_VALUE,
            progressIndeterminate = true,
            hasProgress = true,
            isOngoing = true,
        )
        val first = DownloadProgressParser.parse(initialDrive, wasTracked = false)
        assertNotNull(first)
        requireNotNull(first)
        assertEquals(DownloadStatus.ACTIVE, first.status)
        assertTrue(first.indeterminate)
        assertNull(first.fraction)
        assertNull(first.percent)
        assertNull(first.downloadedBytes)
        assertNull(first.totalBytes)
        assertEquals("Downloading 1 item", first.itemLabel)

        val midDrive = initialDrive.copy(
            progress = 1_138_376_864,
            progressMax = Int.MAX_VALUE,
            progressIndeterminate = false,
        )
        val mid = DownloadProgressParser.parse(midDrive, wasTracked = true)
        assertNotNull(mid)
        requireNotNull(mid)
        assertEquals(DownloadStatus.ACTIVE, mid.status)
        assertFalse(mid.indeterminate)
        assertEquals(53, mid.percent)
        assertNotNull(mid.fraction)
        assertEquals(0.53f, mid.fraction!!, 0.01f)
        assertNull(mid.downloadedBytes)
        assertNull(mid.totalBytes)

        val completedDrive = initialDrive.copy(
            title = "Downloaded 1 file",
            progress = 0,
            progressMax = 0,
            progressIndeterminate = false,
            hasProgress = false,
            isOngoing = false,
        )
        val done = DownloadProgressParser.parse(completedDrive, wasTracked = true)
        assertNotNull(done)
        requireNotNull(done)
        assertEquals(DownloadStatus.COMPLETED, done.status)
        assertEquals(100, done.percent)
        assertEquals(1f, done.fraction)

        // Untracked completion without progress must not spuriously re-trigger.
        assertNull(DownloadProgressParser.parse(completedDrive, wasTracked = false))
    }

    @Test
    fun parsesChromeAndDownloadManagerByteProgressAndExplicitEta() {
        val chrome = notification(
            packageName = "com.android.chrome",
            title = "ubuntu-24.04.iso",
            primaryText = "48.2 MB / 120 MB · 1 min, 15 secs left",
            combinedText = "ubuntu-24.04.iso\n48.2 MB / 120 MB · 1 min, 15 secs left",
            progress = 40,
            progressMax = 100,
            progressIndeterminate = false,
            hasProgress = true,
            isOngoing = true,
        )
        val parsed = DownloadProgressParser.parse(chrome, wasTracked = false)
        assertNotNull(parsed)
        requireNotNull(parsed)
        assertEquals(DownloadStatus.ACTIVE, parsed.status)
        assertEquals(40, parsed.percent)
        assertEquals(48_200_000L, parsed.downloadedBytes)
        assertEquals(120_000_000L, parsed.totalBytes)
        assertEquals(75L, parsed.explicitEtaSeconds)
        assertEquals("ubuntu-24.04.iso", parsed.itemLabel)

        val trailingUnit = DownloadProgressParser.parseByteProgress("12.5 / 50.0 MB")
        assertNotNull(trailingUnit)
        assertEquals(12_500_000L, trailingUnit?.downloadedBytes)
        assertEquals(50_000_000L, trailingUnit?.totalBytes)

        val downloadManagerNoKeyword = notification(
            packageName = DownloadProgressParser.DOWNLOAD_MANAGER_PACKAGE,
            title = "archive.tar.gz",
            primaryText = "62%",
            combinedText = "archive.tar.gz\n62%",
            progress = 62,
            progressMax = 100,
            progressIndeterminate = false,
            hasProgress = true,
            isOngoing = true,
        )
        val dm = DownloadProgressParser.parse(downloadManagerNoKeyword, wasTracked = false)
        assertNotNull(dm)
        assertEquals(62, dm?.percent)
    }

    @Test
    fun rejectsUploadsMediaTransportAlarmsAndFilenameSizeSpoofing() {
        val driveUpload = notification(
            packageName = DownloadProgressParser.GOOGLE_DRIVE_PACKAGE,
            title = "Uploading 1 item",
            subText = "venompool886@gmail.com",
            progress = 50,
            progressMax = 100,
            hasProgress = true,
            isOngoing = true,
        )
        assertNull(DownloadProgressParser.parse(driveUpload, wasTracked = false))

        val mediaPlayback = notification(
            packageName = "com.spotify.music",
            title = "Downloading playlist",
            category = Notification.CATEGORY_TRANSPORT,
            progress = 30,
            progressMax = 100,
            hasProgress = true,
            isOngoing = true,
        )
        assertNull(DownloadProgressParser.parse(mediaPlayback, wasTracked = false))

        val localSend = notification(
            packageName = NotificationStageClassifier.LOCALSEND_PACKAGE,
            title = "Downloading file.zip",
            progress = 40,
            progressMax = 100,
            hasProgress = true,
            isOngoing = true,
        )
        assertNull(DownloadProgressParser.parse(localSend, wasTracked = false))

        // Filename containing "500MB" must NOT spoof downloadedBytes.
        val filenameWithSize = notification(
            packageName = "com.android.chrome",
            title = "backup_500MB.zip",
            primaryText = "Downloading… 10%",
            combinedText = "backup_500MB.zip\nDownloading… 10%",
            progress = 10,
            progressMax = 100,
            hasProgress = true,
            isOngoing = true,
        )
        val parsed = DownloadProgressParser.parse(filenameWithSize, wasTracked = false)
        assertNotNull(parsed)
        assertEquals(10, parsed?.percent)
        assertNull(parsed?.downloadedBytes)
        assertNull(parsed?.totalBytes)
    }

    @Test
    fun trackerAssignsNewSessionIdWhenReusingSameNotificationKeyAfterCompletion() {
        val tracker = DownloadProgressTracker()
        val active1 = notification(
            packageName = DownloadProgressParser.GOOGLE_DRIVE_PACKAGE,
            title = "Downloading 1 item",
            progress = 100,
            progressMax = 1000,
            hasProgress = true,
            isOngoing = true,
        )
        val firstEvent = tracker.process(active1, "Drive", nowMillis = 1_000L, ringMode = DownloadRingMode.PERCENT)!!
        val firstSessionId = firstEvent.downloadProgress!!.sessionId

        val active1Update = active1.copy(progress = 500)
        val midEvent = tracker.process(active1Update, "Drive", nowMillis = 2_000L, ringMode = DownloadRingMode.PERCENT)!!
        assertEquals(firstSessionId, midEvent.downloadProgress!!.sessionId)

        val completed1 = active1.copy(
            title = "Downloaded 1 file",
            progress = 0,
            progressMax = 0,
            hasProgress = false,
            isOngoing = false,
        )
        val doneEvent = tracker.process(completed1, "Drive", nowMillis = 3_000L, ringMode = DownloadRingMode.PERCENT)!!
        assertEquals(DownloadStatus.COMPLETED, doneEvent.downloadProgress!!.status)
        assertEquals(firstSessionId, doneEvent.downloadProgress!!.sessionId)

        val secondEvent = tracker.process(active1, "Drive", nowMillis = 10_000L, ringMode = DownloadRingMode.PERCENT)!!
        assertEquals(DownloadStatus.ACTIVE, secondEvent.downloadProgress!!.status)
        assertNotEquals(firstSessionId, secondEvent.downloadProgress!!.sessionId)
    }

    @Test
    fun parsesRussianDownloadsByteUnitsAndEta() {
        val ruDownload = notification(
            packageName = "com.android.chrome",
            title = "Загрузка: report.pdf",
            primaryText = "48,5 МБ из 120 МБ · Осталось 1 мин 20 сек",
            combinedText = "Загрузка: report.pdf\n48,5 МБ из 120 МБ · Осталось 1 мин 20 сек",
            progress = 40,
            progressMax = 100,
            progressIndeterminate = false,
            hasProgress = true,
            isOngoing = true,
        )
        val parsed = DownloadProgressParser.parse(ruDownload, wasTracked = false)!!
        assertEquals(DownloadStatus.ACTIVE, parsed.status)
        assertEquals(40, parsed.percent)
        assertEquals(48_500_000L, parsed.downloadedBytes)
        assertEquals(120_000_000L, parsed.totalBytes)
        assertEquals(80L, parsed.explicitEtaSeconds)

        val iecUnits = DownloadProgressParser.parseByteProgress("512 КиБ / 2 МиБ")!!
        assertEquals(524_288L, iecUnits.downloadedBytes)
        assertEquals(2_097_152L, iecUnits.totalBytes)

        assertEquals(24L, DownloadProgressParser.parseExplicitEtaSeconds("24 сек осталось"))

        val ruDone = notification(
            packageName = DownloadProgressParser.GOOGLE_DRIVE_PACKAGE,
            title = "Загрузка завершена",
            combinedText = "Файл скачан",
            isOngoing = false,
        )
        assertEquals(DownloadStatus.COMPLETED, DownloadProgressParser.parse(ruDone, wasTracked = true)?.status)
    }

    @Test
    fun ongoingOrIncompleteDownloadsWithParticipleKeywordsStayActiveInsteadOfFalseComplete() {
        // Chinese ongoing download containing "已下载" must remain ACTIVE, never 100% COMPLETED.
        val zhOngoing = notification(
            packageName = "com.android.chrome",
            title = "game-patch.apk",
            primaryText = "已下载 45 MB / 100 MB",
            combinedText = "game-patch.apk\n已下载 45 MB / 100 MB",
            progress = 45,
            progressMax = 100,
            hasProgress = true,
            isOngoing = true,
        )
        val zhParsed = DownloadProgressParser.parse(zhOngoing, wasTracked = false)!!
        assertEquals(DownloadStatus.ACTIVE, zhParsed.status)
        assertEquals(45, zhParsed.percent)

        // English ongoing download containing "downloaded" must remain ACTIVE.
        val enOngoing = notification(
            packageName = "com.android.chrome",
            title = "ubuntu.iso",
            primaryText = "20% downloaded",
            combinedText = "ubuntu.iso\n20% downloaded",
            progress = 20,
            progressMax = 100,
            hasProgress = true,
            isOngoing = true,
        )
        val enParsed = DownloadProgressParser.parse(enOngoing, wasTracked = false)!!
        assertEquals(DownloadStatus.ACTIVE, enParsed.status)
        assertEquals(20, enParsed.percent)

        // Russian ongoing download containing "скачано" must remain ACTIVE.
        val ruOngoing = notification(
            packageName = "com.android.chrome",
            title = "movie.mkv",
            primaryText = "Скачано 45 МБ из 100 МБ",
            combinedText = "movie.mkv\nСкачано 45 МБ из 100 МБ",
            progress = 45,
            progressMax = 100,
            hasProgress = true,
            isOngoing = true,
        )
        val ruParsed = DownloadProgressParser.parse(ruOngoing, wasTracked = false)!!
        assertEquals(DownloadStatus.ACTIVE, ruParsed.status)
        assertEquals(45, ruParsed.percent)

        // Non-ongoing but incomplete (< 0.999f) download with bare participle stays ACTIVE.
        val nonOngoingIncomplete = zhOngoing.copy(isOngoing = false, progress = 80, progressMax = 100)
        assertEquals(DownloadStatus.ACTIVE, DownloadProgressParser.parse(nonOngoingIncomplete, wasTracked = true)?.status)

        // Ongoing indeterminate download with bare participle stays ACTIVE.
        val ongoingIndeterminate = notification(
            packageName = "com.android.chrome",
            title = "stream.bin",
            primaryText = "45 MB downloaded",
            combinedText = "stream.bin\n45 MB downloaded",
            progressIndeterminate = true,
            hasProgress = true,
            isOngoing = true,
        )
        assertEquals(DownloadStatus.ACTIVE, DownloadProgressParser.parse(ongoingIndeterminate, wasTracked = false)?.status)

        // Non-ongoing 100% download with participle completes cleanly.
        val nonOngoingFull = enOngoing.copy(
            primaryText = "Downloaded 1 file",
            combinedText = "ubuntu.iso\nDownloaded 1 file",
            progress = 100,
            progressMax = 100,
            isOngoing = false,
        )
        val done = DownloadProgressParser.parse(nonOngoingFull, wasTracked = true)!!
        assertEquals(DownloadStatus.COMPLETED, done.status)
        assertEquals(100, done.percent)

        // Unambiguous terminal phrase still marks COMPLETED.
        val terminalPhrase = zhOngoing.copy(
            primaryText = "下载完成",
            combinedText = "game-patch.apk\n下载完成",
            progress = 100,
            progressMax = 100,
            isOngoing = false,
        )
        assertEquals(DownloadStatus.COMPLETED, DownloadProgressParser.parse(terminalPhrase, wasTracked = true)?.status)
    }

    @Test
    fun parsesExplicitEtaEvenAfterEarlierNonTimePrefixWords() {
        assertEquals(120L, DownloadProgressParser.parseExplicitEtaSeconds("约 50 MB · 剩余 2 分钟"))
        assertEquals(3_900L, DownloadProgressParser.parseExplicitEtaSeconds("约 120 MB · 剩余 1 小时 5 分钟"))
        assertEquals(130L, DownloadProgressParser.parseExplicitEtaSeconds("Примерно 50 МБ · Осталось 2 мин 10 сек"))
        assertEquals(75L, DownloadProgressParser.parseExplicitEtaSeconds("3 files left · 1 min, 15 secs left"))
        assertNull(DownloadProgressParser.parseExplicitEtaSeconds("约 50 MB / 100 MB"))
    }

    private fun notification(
        packageName: String,
        title: String,
        primaryText: String = "",
        combinedText: String = title,
        subText: String = "",
        infoText: String = "",
        progress: Int = 0,
        progressMax: Int = 0,
        progressIndeterminate: Boolean = false,
        hasProgress: Boolean = false,
        isOngoing: Boolean = false,
        category: String = "",
    ) = NormalizedNotification(
        packageName = packageName,
        notificationKey = "key:$packageName",
        title = title,
        primaryText = primaryText,
        messageTexts = emptyList(),
        combinedText = combinedText,
        postedAtMillis = 1_000L,
        contentIntent = null,
        smallIcon = null,
        largeIcon = null,
        senderIcon = null,
        actions = emptyList(),
        isGroupSummary = false,
        isOngoing = isOngoing,
        channelId = "test",
        accentColor = Notification.COLOR_DEFAULT,
        subText = subText,
        infoText = infoText,
        progress = progress,
        progressMax = progressMax,
        progressIndeterminate = progressIndeterminate,
        hasProgress = hasProgress,
        category = category,
    )
}
