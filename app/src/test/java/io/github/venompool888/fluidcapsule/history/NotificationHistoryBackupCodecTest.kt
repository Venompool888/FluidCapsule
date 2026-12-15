package io.github.venompool888.fluidcapsule.history

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.StringReader
import java.io.StringWriter

class NotificationHistoryBackupCodecTest {
    private val fixedNow = 1_800_000_000_000L
    private val sampleText = "TEST ONLY · 中文🙂\n引号\"和反斜线\\\n" + "长正文".repeat(10_000)
    private val sampleEntry = NotificationHistoryBackupEntry(
        eventIdentity = "event-1",
        fingerprint = "a".repeat(64),
        sourcePackage = "com.example.bank",
        sourceLabel = "Example Bank",
        title = "Login Code",
        primaryText = sampleText,
        combinedText = "Login Code\n$sampleText",
        postedAtMillis = fixedNow - 60_000L,
        capturedAtMillis = fixedNow - 59_000L,
        decision = "PUBLISHED",
        decisionDetail = "OTP published",
    )

    @Test
    fun plaintextRoundTripPreservesUnicodeEscapesAndPrettyFormat() {
        val output = StringWriter()
        assertEquals(1L, NotificationHistoryBackupCodec.write(output, "1.7.1", fixedNow, sequenceOf(sampleEntry)))
        val raw = output.toString()
        assertTrue(raw.contains("\n  \"format\": \"fluidcapsule.notification-history\""))
        assertFalse(NotificationHistoryBackupCodec.isEncrypted(raw))

        val json = JSONObject(raw)
        val saved = json.getJSONArray("entries").getJSONObject(0)
        assertFalse(saved.has("id"))
        assertFalse(saved.has("active"))
        assertFalse(saved.has("notificationKey"))
        assertEquals(sampleText, saved.getString("primaryText"))

        val restored = mutableListOf<NotificationHistoryBackupEntry>()
        val meta = NotificationHistoryBackupCodec.readValidated(StringReader(raw), fixedNow, restored::add)
        assertEquals(listOf(sampleEntry), restored)
        assertEquals(NotificationHistoryBackupMetadata("1.7.1", fixedNow, 1L), meta)
    }

    @Test
    fun encryptedHistoryBackupRoundTripsAndPreservesPlaintextCompatibility() {
        val passphrase = "s3cr3t-backup-passphrase".toCharArray()
        val encryptedWriter = StringWriter()
        assertEquals(
            1L,
            NotificationHistoryBackupCodec.writeEncrypted(
                output = encryptedWriter,
                appVersion = "1.7.1",
                exportedAtMillis = fixedNow,
                entries = sequenceOf(sampleEntry),
                passphrase = passphrase,
            ),
        )
        val encrypted = encryptedWriter.toString()
        assertTrue(NotificationHistoryBackupCodec.isEncrypted(encrypted))
        assertFalse(encrypted.contains("com.example.bank"))
        assertFalse(encrypted.contains("Login Code"))

        // Auto-read decrypts with correct passphrase.
        val restored = mutableListOf<NotificationHistoryBackupEntry>()
        val meta = NotificationHistoryBackupCodec.readAuto(encrypted, passphrase, fixedNow, restored::add)
        assertEquals(listOf(sampleEntry), restored)
        assertEquals(NotificationHistoryBackupMetadata("1.7.1", fixedNow, 1L), meta)

        // Missing or wrong passphrase fails closed.
        assertThrows(BackupPassphraseRequiredException::class.java) {
            NotificationHistoryBackupCodec.readAuto(encrypted, null, fixedNow)
        }
        assertThrows(BackupDecryptionException::class.java) {
            NotificationHistoryBackupCodec.readAuto(encrypted, "wrong".toCharArray(), fixedNow)
        }

        // File-based readAuto works for both encrypted and legacy plaintext v1 files.
        val tempEncrypted = File.createTempFile("hist-enc-", ".json")
        val tempPlain = File.createTempFile("hist-plain-", ".json")
        try {
            tempEncrypted.writeText(encrypted, Charsets.UTF_8)
            val plainOut = StringWriter()
            NotificationHistoryBackupCodec.write(plainOut, "1.7.1", fixedNow, sequenceOf(sampleEntry))
            tempPlain.writeText(plainOut.toString(), Charsets.UTF_8)

            assertTrue(NotificationHistoryBackupCodec.isEncrypted(tempEncrypted))
            assertFalse(NotificationHistoryBackupCodec.isEncrypted(tempPlain))

            val fromEnc = mutableListOf<NotificationHistoryBackupEntry>()
            NotificationHistoryBackupCodec.readAuto(tempEncrypted, passphrase, fixedNow, fromEnc::add)
            assertEquals(listOf(sampleEntry), fromEnc)

            val fromPlain = mutableListOf<NotificationHistoryBackupEntry>()
            NotificationHistoryBackupCodec.readAuto(tempPlain, null, fixedNow, fromPlain::add)
            assertEquals(listOf(sampleEntry), fromPlain)
        } finally {
            tempEncrypted.delete()
            tempPlain.delete()
        }
    }

    @Test
    fun enforcesFutureTimestampBoundaryAt24Hours() {
        val maxAllowed = fixedNow + NotificationHistoryBackupCodec.MAX_FUTURE_TIMESTAMP_SKEW_MILLIS
        val tooFar = maxAllowed + 1L

        // Exact boundary (now + 24h) is accepted for exportedAt, postedAt, and capturedAt.
        val boundaryEntry = sampleEntry.copy(postedAtMillis = maxAllowed, capturedAtMillis = maxAllowed)
        val okWriter = StringWriter()
        NotificationHistoryBackupCodec.write(okWriter, "1.7.1", maxAllowed, sequenceOf(boundaryEntry))
        val okMeta = NotificationHistoryBackupCodec.readValidated(StringReader(okWriter.toString()), fixedNow)
        assertEquals(1L, okMeta.count)

        // Off-by-one (now + 24h + 1ms) is rejected for each timestamp field.
        val badExported = StringWriter().also {
            NotificationHistoryBackupCodec.write(it, "1.7.1", tooFar, sequenceOf(sampleEntry))
        }.toString()
        assertThrows(IllegalArgumentException::class.java) {
            NotificationHistoryBackupCodec.readValidated(StringReader(badExported), fixedNow)
        }

        val badPosted = StringWriter().also {
            NotificationHistoryBackupCodec.write(it, "1.7.1", fixedNow, sequenceOf(sampleEntry.copy(postedAtMillis = tooFar)))
        }.toString()
        assertThrows(IllegalArgumentException::class.java) {
            NotificationHistoryBackupCodec.readValidated(StringReader(badPosted), fixedNow)
        }

        val badCaptured = StringWriter().also {
            NotificationHistoryBackupCodec.write(it, "1.7.1", fixedNow, sequenceOf(sampleEntry.copy(capturedAtMillis = tooFar)))
        }.toString()
        assertThrows(IllegalArgumentException::class.java) {
            NotificationHistoryBackupCodec.readValidated(StringReader(badCaptured), fixedNow)
        }
    }

    @Test
    fun enforcesNestingDepth32AndStringLength2MiBAndRowCapacityBounds() {
        val baseOut = StringWriter()
        NotificationHistoryBackupCodec.write(baseOut, "1.7.1", fixedNow, emptySequence())
        val base = baseOut.toString()

        // Depth 32 inside an extension field: root { is depth 1, so 31 nested '[' reaches depth 32 -> accepted.
        val depth32Extension = "[".repeat(31) + "]".repeat(31)
        val depth32Json = base.replace("\"entries\": []", "\"ext\": $depth32Extension, \"entries\": []")
        assertEquals(0L, NotificationHistoryBackupCodec.readValidated(StringReader(depth32Json), fixedNow).count)

        // Depth 33: 32 nested '[' inside root { -> rejected!
        val depth33Extension = "[".repeat(32) + "]".repeat(32)
        val depth33Json = base.replace("\"entries\": []", "\"ext\": $depth33Extension, \"entries\": []")
        assertThrows(IllegalArgumentException::class.java) {
            NotificationHistoryBackupCodec.readValidated(StringReader(depth33Json), fixedNow)
        }

        // StrictJsonInput exact string length boundary (using a smaller limit to test exact off-by-one, plus 2 MiB default).
        val exact16 = "\"${"a".repeat(16)}\""
        val buf = CharArray(64)
        StrictJsonInput(StringReader(exact16), maxStringLength = 16).use { r ->
            while (r.read(buf) != -1) {
                // drain
            }
        }
        val over16 = "\"${"a".repeat(17)}\""
        assertThrows(IllegalArgumentException::class.java) {
            StrictJsonInput(StringReader(over16), maxStringLength = 16).use { r ->
                while (r.read(buf) != -1) {
                    // drain
                }
            }
        }

        // Default 2 MiB single-string cap rejects > 2 MiB string inside extension field.
        val over2MiB = "\"${"x".repeat(2 * 1024 * 1024 + 1)}\""
        val over2MiBJson = base.replace("\"entries\": []", "\"ext\": $over2MiB, \"entries\": []")
        assertThrows(IllegalArgumentException::class.java) {
            NotificationHistoryBackupCodec.readValidated(StringReader(over2MiBJson), fixedNow)
        }

        // Two strings individually < 2 MiB (1 MiB each) still exceed the 1.9 MiB per-row CursorWindow budget.
        val oneMiB = "y".repeat(1_000_000)
        val dualLargeEntry = sampleEntry.copy(primaryText = oneMiB, combinedText = oneMiB)
        val dualOut = StringWriter()
        NotificationHistoryBackupCodec.write(dualOut, "1.7.1", fixedNow, sequenceOf(dualLargeEntry))
        assertThrows(IllegalArgumentException::class.java) {
            NotificationHistoryBackupCodec.readValidated(StringReader(dualOut.toString()), fixedNow)
        }
    }

    @Test
    fun rejectsMalformedJsonInvalidEscapesDuplicatesAndBadFingerprints() {
        val output = StringWriter()
        NotificationHistoryBackupCodec.write(output, "1.7.1", fixedNow, sequenceOf(sampleEntry.copy(primaryText = "ok", combinedText = "ok")))
        val good = output.toString()

        val badInputs = listOf(
            good.replace("fluidcapsule.notification-history", "other.backup"),
            good.replace("\"schemaVersion\": 1", "\"schemaVersion\": 2"),
            good.replace("\"postedAtMillis\": ${sampleEntry.postedAtMillis}", "\"postedAtMillis\": \"100\""),
            good.replace("\"capturedAtMillis\": ${sampleEntry.capturedAtMillis}", "\"capturedAtMillis\": 1.5"),
            good.replace("\"capturedAtMillis\": ${sampleEntry.capturedAtMillis}", "\"capturedAtMillis\": -5"),
            good.replace("\"title\": \"Login Code\"", "\"title\": null"),
            good.dropLast(4),
            "$good {}",
            good.replace("\"appVersion\": \"1.7.1\",", ""),
            good.replace("\"schemaVersion\": 1,", "\"schemaVersion\": 1, \"schemaVersion\": 1,"),
            good.replace("\"title\": \"Login Code\"", "\"title\": \"bad\\q\""),
            good.replace("\"title\": \"Login Code\"", "\"title\": \"bad\nline\""),
            good.replace("\"appVersion\": \"1.7.1\",", "\"appVersion\": \"1.7.1\", \"extension\": \"bad\\q\","),
            good.replace("a".repeat(64), "a".repeat(63)),
            good.replace("a".repeat(64), "A".repeat(64)),
            good.replace("a".repeat(64), "g".repeat(64)),
            good.replace("\"eventIdentity\": \"event-1\"", "\"eventIdentity\": \"   \""),
            good.replace("\"sourcePackage\": \"com.example.bank\"", "\"sourcePackage\": \"\""),
        )
        for (bad in badInputs) {
            assertThrows("Expected rejection for malformed backup", Exception::class.java) {
                NotificationHistoryBackupCodec.readValidated(StringReader(bad), fixedNow)
            }
        }
    }

    @Test
    fun regexConstantsAreHoistedOutOfEntryLoops() {
        val fields = NotificationHistoryBackupCodec::class.java.declaredFields.associateBy { it.name }
        assertNotNull("HEX_64_REGEX must be hoisted as a field", fields["HEX_64_REGEX"])
        assertNotNull("INT_REGEX must be hoisted as a field", fields["INT_REGEX"])
        assertEquals(Regex::class.java, fields["HEX_64_REGEX"]?.type)
        assertEquals(Regex::class.java, fields["INT_REGEX"]?.type)
    }
}
