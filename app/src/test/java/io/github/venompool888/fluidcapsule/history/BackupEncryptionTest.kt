package io.github.venompool888.fluidcapsule.history

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64

class BackupEncryptionTest {
    private val samplePayload = """{"hello":"世界🙂","code":"482913"}""".toByteArray(Charsets.UTF_8)
    private val passphrase = "correct-horse-battery-staple".toCharArray()

    @Test
    fun encryptAndDecryptRoundTripMeetsEnvelopeAndCryptoInvariants() {
        val encrypted = BackupEncryption.encryptToString(
            plaintext = samplePayload,
            payloadFormat = NotificationHistoryBackupCodec.FORMAT,
            passphrase = passphrase,
        )

        assertTrue(BackupEncryption.isEncryptedEnvelope(encrypted))
        assertFalse(encrypted.contains("482913"))
        assertFalse(encrypted.contains("世界"))

        val json = JSONObject(encrypted)
        assertEquals(BackupEncryption.ENVELOPE_FORMAT, json.getString("format"))
        assertEquals(1, json.getInt("schemaVersion"))
        assertEquals(NotificationHistoryBackupCodec.FORMAT, json.getString("payloadFormat"))
        assertEquals(BackupEncryption.KDF_ALGORITHM, json.getString("kdf"))
        assertTrue(json.getInt("iterations") >= 210_000)
        assertEquals(BackupEncryption.CIPHER_ALGORITHM, json.getString("cipher"))
        assertEquals(16, Base64.getDecoder().decode(json.getString("salt")).size)
        assertEquals(12, Base64.getDecoder().decode(json.getString("iv")).size)

        val decrypted = BackupEncryption.decrypt(
            envelopeJson = encrypted,
            expectedPayloadFormat = NotificationHistoryBackupCodec.FORMAT,
            passphrase = passphrase,
        )
        assertArrayEquals(samplePayload, decrypted)
    }

    @Test
    fun encryptingSamePlaintextTwiceProducesFreshSaltIvAndCiphertext() {
        val first = JSONObject(
            BackupEncryption.encryptToString(samplePayload, NotificationHistoryBackupCodec.FORMAT, passphrase),
        )
        val second = JSONObject(
            BackupEncryption.encryptToString(samplePayload, NotificationHistoryBackupCodec.FORMAT, passphrase),
        )

        assertNotEquals(first.getString("salt"), second.getString("salt"))
        assertNotEquals(first.getString("iv"), second.getString("iv"))
        assertNotEquals(first.getString("ciphertext"), second.getString("ciphertext"))
    }

    @Test
    fun rejectsMissingEmptyOrWrongPassphrase() {
        val encrypted = BackupEncryption.encryptToString(
            samplePayload,
            NotificationHistoryBackupCodec.FORMAT,
            passphrase,
        )

        assertThrows(IllegalArgumentException::class.java) {
            BackupEncryption.encryptToString(samplePayload, NotificationHistoryBackupCodec.FORMAT, charArrayOf())
        }
        assertThrows(BackupPassphraseRequiredException::class.java) {
            BackupEncryption.decrypt(encrypted, NotificationHistoryBackupCodec.FORMAT, null)
        }
        assertThrows(BackupPassphraseRequiredException::class.java) {
            BackupEncryption.decrypt(encrypted, NotificationHistoryBackupCodec.FORMAT, charArrayOf())
        }
        assertThrows(BackupDecryptionException::class.java) {
            BackupEncryption.decrypt(encrypted, NotificationHistoryBackupCodec.FORMAT, "wrong-passphrase".toCharArray())
        }
    }

    @Test
    fun rejectsTamperedCiphertextIvSaltPayloadFormatAndIterationBounds() {
        val encrypted = BackupEncryption.encryptToString(
            samplePayload,
            NotificationHistoryBackupCodec.FORMAT,
            passphrase,
        )

        // Cross-format replay fails closed via expectedPayloadFormat + AAD.
        assertThrows(BackupDecryptionException::class.java) {
            BackupEncryption.decrypt(encrypted, "fluidcapsule.settings-backup", passphrase)
        }

        // Flip 1 bit in ciphertext.
        val tamperedCipher = JSONObject(encrypted)
        val ctBytes = Base64.getDecoder().decode(tamperedCipher.getString("ciphertext"))
        ctBytes[0] = (ctBytes[0].toInt() xor 0x01).toByte()
        tamperedCipher.put("ciphertext", Base64.getEncoder().encodeToString(ctBytes))
        assertThrows(BackupDecryptionException::class.java) {
            BackupEncryption.decrypt(tamperedCipher.toString(), NotificationHistoryBackupCodec.FORMAT, passphrase)
        }

        // Flip 1 bit in IV.
        val tamperedIv = JSONObject(encrypted)
        val ivBytes = Base64.getDecoder().decode(tamperedIv.getString("iv"))
        ivBytes[0] = (ivBytes[0].toInt() xor 0x80).toByte()
        tamperedIv.put("iv", Base64.getEncoder().encodeToString(ivBytes))
        assertThrows(BackupDecryptionException::class.java) {
            BackupEncryption.decrypt(tamperedIv.toString(), NotificationHistoryBackupCodec.FORMAT, passphrase)
        }

        // Wrong IV length (11 bytes).
        val shortIv = JSONObject(encrypted)
            .put("iv", Base64.getEncoder().encodeToString(ByteArray(11)))
        assertThrows(BackupDecryptionException::class.java) {
            BackupEncryption.decrypt(shortIv.toString(), NotificationHistoryBackupCodec.FORMAT, passphrase)
        }

        // Wrong salt length (15 bytes).
        val shortSalt = JSONObject(encrypted)
            .put("salt", Base64.getEncoder().encodeToString(ByteArray(15)))
        assertThrows(BackupDecryptionException::class.java) {
            BackupEncryption.decrypt(shortSalt.toString(), NotificationHistoryBackupCodec.FORMAT, passphrase)
        }

        // Downgraded iterations (< 210,000) and DoS iterations (> 2,000,000) rejected before KDF runs.
        val lowIter = JSONObject(encrypted).put("iterations", 209_999)
        assertThrows(IllegalArgumentException::class.java) {
            BackupEncryption.decrypt(lowIter.toString(), NotificationHistoryBackupCodec.FORMAT, passphrase)
        }
        val highIter = JSONObject(encrypted).put("iterations", 2_000_001)
        assertThrows(IllegalArgumentException::class.java) {
            BackupEncryption.decrypt(highIter.toString(), NotificationHistoryBackupCodec.FORMAT, passphrase)
        }

        // Tampered iterations within valid range still fails GCM AAD authentication.
        val tweakedIter = JSONObject(encrypted).put("iterations", 210_001)
        assertThrows(BackupDecryptionException::class.java) {
            BackupEncryption.decrypt(tweakedIter.toString(), NotificationHistoryBackupCodec.FORMAT, passphrase)
        }

        // Trailing content or unexpected field rejected.
        assertThrows(IllegalArgumentException::class.java) {
            BackupEncryption.decrypt("$encrypted {}", NotificationHistoryBackupCodec.FORMAT, passphrase)
        }
        val extraField = JSONObject(encrypted).put("evil", "value")
        assertThrows(IllegalArgumentException::class.java) {
            BackupEncryption.decrypt(extraField.toString(), NotificationHistoryBackupCodec.FORMAT, passphrase)
        }
    }

    @Test
    fun isEncryptedEnvelopeHandlesArbitraryKeyOrderAndPlaintext() {
        val reordered = """{"schemaVersion":1,"ciphertext":"abc","format":"${BackupEncryption.ENVELOPE_FORMAT}"}"""
        assertTrue(BackupEncryption.isEncryptedEnvelope(reordered))
        assertFalse(BackupEncryption.isEncryptedEnvelope("""{"format":"fluidcapsule.notification-history"}"""))
        assertFalse(BackupEncryption.isEncryptedEnvelope("not json at all"))
        assertFalse(BackupEncryption.isEncryptedEnvelope(""))
    }

    @Test
    fun copyWithLimitEnforcesExactBoundaryWithoutExceedingCap() {
        val exact = ByteArray(1024) { (it % 251).toByte() }
        val outExact = ByteArrayOutputStream()
        assertEquals(1024L, BackupEncryption.copyWithLimit(ByteArrayInputStream(exact), outExact, 1024L))
        assertArrayEquals(exact, outExact.toByteArray())

        val emptyOut = ByteArrayOutputStream()
        assertEquals(0L, BackupEncryption.copyWithLimit(ByteArrayInputStream(ByteArray(0)), emptyOut, 0L))

        val oversized = ByteArray(1025) { 7 }
        val outOver = ByteArrayOutputStream()
        assertThrows(BackupSizeLimitExceededException::class.java) {
            BackupEncryption.copyWithLimit(ByteArrayInputStream(oversized), outOver, 1024L)
        }
        assertTrue(outOver.size() <= 1024)
    }
}
