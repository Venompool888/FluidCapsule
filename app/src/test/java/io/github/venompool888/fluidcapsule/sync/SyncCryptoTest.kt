package io.github.venompool888.fluidcapsule.sync

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.Locale
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class SyncCryptoTest {
    private val sender = keyPair()
    private val receiver = keyPair()
    private val senderKey = Base64.getEncoder().encodeToString(sender.public.encoded)
    private val context = EnvelopeContext("phone:event-123", "fluid-target", senderKey)
    private val payload = JSONObject().put("kind", "sms").put("type", 1)
        .put("address", "+61412345678").put("body", "验证码 482913，5 分钟内有效 🔒")
        .put("timestamp", 1794900000000L).put("subscriptionId", 2)

    @Test fun decryptsExactReferenceEnvelopeWithJvmPrivateKey() {
        val decrypted = SyncEnvelope.decrypt(receiver.private, context, encrypt())
        assertEquals(payload.toString(), decrypted.toString())
    }

    @Test fun rejectsSenderKeyDifferentFromServerRegistration() {
        val impostorKey = Base64.getEncoder().encodeToString(keyPair().public.encoded)
        val error = assertThrows(SecurityException::class.java) {
            SyncEnvelope.decrypt(receiver.private, context.copy(registeredSourceKey = impostorKey), encrypt())
        }
        assertEquals("Sender public key does not match server record", error.message)

        val zhError = assertThrows(SecurityException::class.java) {
            SyncEnvelope.decrypt(receiver.private, context.copy(registeredSourceKey = impostorKey), encrypt(), Locale.SIMPLIFIED_CHINESE)
        }
        assertEquals("发送设备公钥与服务器记录不一致", zhError.message)

        val ruError = assertThrows(SecurityException::class.java) {
            SyncEnvelope.decrypt(receiver.private, context.copy(registeredSourceKey = impostorKey), encrypt(), Locale.forLanguageTag("ru"))
        }
        assertEquals("Открытый ключ отправителя не совпадает с записью сервера", ruError.message)
    }

    @Test fun rejectsChangedEventIdAndWrongRecipientPrivateKey() {
        val envelope = encrypt()
        assertThrows(AEADBadTagException::class.java) {
            SyncEnvelope.decrypt(receiver.private, context.copy(eventId = "changed-event"), envelope)
        }
        assertThrows(AEADBadTagException::class.java) {
            SyncEnvelope.decrypt(keyPair().private, context, envelope)
        }
    }

    @Test fun rejectsRecipientIdRebindingAndTamperedCiphertext() {
        val rebound = encrypt()
        rebound.getJSONObject("wrappedKeys").put("another-target",
            rebound.getJSONObject("wrappedKeys").getJSONObject(context.deviceId))
        assertThrows(AEADBadTagException::class.java) {
            SyncEnvelope.decrypt(receiver.private, context.copy(deviceId = "another-target"), rebound)
        }
        val tampered = encrypt()
        val ciphertext = Base64.getDecoder().decode(tampered.getString("ciphertext"))
        ciphertext[0] = (ciphertext[0].toInt() xor 1).toByte()
        tampered.put("ciphertext", encode(ciphertext))
        assertThrows(AEADBadTagException::class.java) { SyncEnvelope.decrypt(receiver.private, context, tampered) }
    }

    @Test fun rejectsUnsupportedEnvelopeVersionAndAlgorithm() {
        assertThrows(IllegalArgumentException::class.java) {
            SyncEnvelope.decrypt(receiver.private, context, encrypt().put("version", 2))
        }
        assertThrows(IllegalArgumentException::class.java) {
            SyncEnvelope.decrypt(receiver.private, context, encrypt().put("algorithm", "A256GCM"))
        }
    }

    @Test fun enforcesStrict12ByteGcmIvLengthForWrappedKeyAndPayload() {
        for (badLength in listOf(0, 8, 11, 13, 16)) {
            val badIv = encode(ByteArray(badLength) { 1 })

            val badWrap = encrypt()
            badWrap.getJSONObject("wrappedKeys").getJSONObject(context.deviceId).put("iv", badIv)
            assertThrows("wrap iv len=$badLength", IllegalArgumentException::class.java) {
                SyncEnvelope.decrypt(receiver.private, context, badWrap)
            }

            val badPayloadIv = encrypt(payloadIvOverride = ByteArray(badLength) { 2 })
            assertThrows("payload iv len=$badLength", IllegalArgumentException::class.java) {
                SyncEnvelope.decrypt(receiver.private, context, badPayloadIv)
            }
        }
    }

    @Test fun sessionCachesPerSenderEcdhAndRejectsUseAfterClose() {
        val secondSender = keyPair()
        val secondSenderKey = Base64.getEncoder().encodeToString(secondSender.public.encoded)
        val ctx1 = EnvelopeContext("phone:event-1", "fluid-target", senderKey)
        val ctx2 = EnvelopeContext("phone:event-2", "fluid-target", senderKey)
        val ctx3 = EnvelopeContext("phone:event-3", "fluid-target", secondSenderKey)

        val session = SyncEnvelope.Session(receiver.private)
        session.use { s ->
            assertEquals(payload.toString(), s.decrypt(ctx1, encrypt(senderPair = sender, envContext = ctx1)).toString())
            assertEquals(1, s.ecdhAgreementCount)
            assertEquals(payload.toString(), s.decrypt(ctx2, encrypt(senderPair = sender, envContext = ctx2)).toString())
            assertEquals(1, s.ecdhAgreementCount)
            assertEquals(payload.toString(), s.decrypt(ctx3, encrypt(senderPair = secondSender, envContext = ctx3)).toString())
            assertEquals(2, s.ecdhAgreementCount)
        }
        assertThrows(IllegalStateException::class.java) {
            session.decrypt(ctx1, encrypt(senderPair = sender, envContext = ctx1))
        }
    }

    @Test fun safetyNumberFormatIsDeterministicAndSensitiveToKeyChanges() {
        val fp = SyncCrypto.safetyNumber(senderKey)
        assertTrue("Unexpected safety number format: $fp", Regex("^[0-9A-F]{4} [0-9A-F]{4} [0-9A-F]{4} [0-9A-F]{4}$").matches(fp))
        assertEquals(fp, SyncCrypto.safetyNumber("  $senderKey  "))
        assertEquals("", SyncCrypto.safetyNumber("   "))

        val mutatedBytes = sender.public.encoded.clone().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 1).toByte() }
        val mutatedFp = SyncCrypto.safetyNumber(encode(mutatedBytes))
        assertNotEquals(fp, mutatedFp)
    }

    @Test fun tokenAadBindsServerAndDeviceIdAgainstCrossEndpointReplay() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val nonce = iv()
        val aad = SyncConfig.tokenAad("https://relay-a.example.com", "dev-1")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, nonce))
            updateAAD(aad)
        }
        val ciphertext = cipher.doFinal("secret-device-token".toByteArray(Charsets.UTF_8))

        // Valid AAD decrypts cleanly.
        val decrypted = Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, nonce))
            updateAAD(SyncConfig.tokenAad("https://relay-a.example.com", "dev-1"))
            String(doFinal(ciphertext), Charsets.UTF_8)
        }
        assertEquals("secret-device-token", decrypted)

        // Swapping server or deviceId MUST fail GCM authentication.
        assertThrows(AEADBadTagException::class.java) {
            Cipher.getInstance("AES/GCM/NoPadding").run {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, nonce))
                updateAAD(SyncConfig.tokenAad("https://relay-b.example.com", "dev-1"))
                doFinal(ciphertext)
            }
        }
        assertThrows(AEADBadTagException::class.java) {
            Cipher.getInstance("AES/GCM/NoPadding").run {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, nonce))
                updateAAD(SyncConfig.tokenAad("https://relay-a.example.com", "dev-2"))
                doFinal(ciphertext)
            }
        }
    }

    // This encryptor mirrors CloudCrypto.java independently of the production decryption helpers.
    private fun encrypt(
        senderPair: KeyPair = sender,
        envContext: EnvelopeContext = context,
        payloadIvOverride: ByteArray? = null,
    ): JSONObject {
        val contentKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val payloadIv = payloadIvOverride ?: iv()
        val effectivePayloadIvForEncrypt = if (payloadIv.isEmpty()) iv() else payloadIv
        val payloadCiphertext = aes(contentKey, effectivePayloadIvForEncrypt, envContext.eventId, payload.toString().toByteArray(Charsets.UTF_8))
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(senderPair.private)
        agreement.doPhase(receiver.public, true)
        val shared = agreement.generateSecret()
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update("capsule-wrap-v1\n".toByteArray(Charsets.UTF_8))
        digest.update(shared)
        digest.update("\n${envContext.eventId}\n${envContext.deviceId}".toByteArray(Charsets.UTF_8))
        val wrappingKey = SecretKeySpec(digest.digest(), "AES")
        val wrapIv = iv()
        val wrapped = aes(wrappingKey, wrapIv, "${envContext.eventId}\n${envContext.deviceId}", contentKey.encoded)
        return JSONObject().put("version", 1).put("algorithm", "ECDH-P256+A256GCM")
            .put("senderPublicKey", encode(senderPair.public.encoded))
            .put("payloadIv", encode(payloadIv)).put("ciphertext", encode(payloadCiphertext))
            .put("wrappedKeys", JSONObject().put(envContext.deviceId, JSONObject().put("iv", encode(wrapIv)).put("ciphertext", encode(wrapped))))
    }

    private fun aes(key: SecretKey, nonce: ByteArray, aad: String, plaintext: ByteArray): ByteArray =
        Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, nonce))
            updateAAD(aad.toByteArray(Charsets.UTF_8))
            doFinal(plaintext)
        }
    private fun iv() = ByteArray(12).also { SecureRandom().nextBytes(it) }
    private fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    private fun keyPair(): KeyPair = KeyPairGenerator.getInstance("EC").apply {
        initialize(ECGenParameterSpec("secp256r1"))
    }.generateKeyPair()
}
