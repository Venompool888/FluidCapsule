package io.github.venompool888.fluidcapsule.sync

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import io.github.venompool888.fluidcapsule.settings.AppLocaleBucket
import io.github.venompool888.fluidcapsule.settings.appLocaleBucket
import org.json.JSONObject
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Arrays
import java.util.Base64
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object SyncCrypto {
    private const val KEY_ALIAS = "fluidcapsule_sync_ecdh_v1"

    fun publicKeyBase64(): String = Base64.getEncoder().encodeToString(keyPair().public.encoded)

    fun decrypt(
        eventId: String,
        deviceId: String,
        registeredSourceKey: String,
        envelope: JSONObject,
        locale: Locale = Locale.ENGLISH,
    ): JSONObject =
        SyncEnvelope.decrypt(
            keyPair().private,
            EnvelopeContext(eventId, deviceId, registeredSourceKey),
            envelope,
            locale,
        )

    fun openSession(): SyncEnvelope.Session = SyncEnvelope.Session(keyPair().private)

    @Synchronized
    fun deleteKeyPair() {
        runCatching {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (store.containsAlias(KEY_ALIAS)) {
                store.deleteEntry(KEY_ALIAS)
            }
        }
    }

    /**
     * Short SHA-256 Safety Number (64-bit, 4 groups of 4 uppercase hex digits) for visually
     * verifying peer E2EE identity keys across devices.
     */
    fun safetyNumber(publicKeyBase64: String): String {
        val trimmed = publicKeyBase64.trim()
        if (trimmed.isEmpty()) return ""
        val keyBytes = runCatching { Base64.getDecoder().decode(trimmed) }
            .getOrElse { trimmed.toByteArray(Charsets.UTF_8) }
        val digest = MessageDigest.getInstance("SHA-256").digest(keyBytes)
        return buildString(19) {
            for (index in 0 until 8) {
                if (index > 0 && index % 2 == 0) append(' ')
                append("%02X".format(Locale.ROOT, digest[index]))
            }
        }
    }

    @Synchronized
    private fun keyPair(): KeyPair {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (store.containsAlias(KEY_ALIAS)) {
            return KeyPair(store.getCertificate(KEY_ALIAS).publicKey, store.getKey(KEY_ALIAS, null) as PrivateKey)
        }
        return KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply {
            initialize(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_AGREE_KEY)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1")).build())
        }.generateKeyPair()
    }
}

data class EnvelopeContext(val eventId: String, val deviceId: String, val registeredSourceKey: String)

/** Protocol math is independent of AndroidKeyStore so it can be checked on the JVM. */
object SyncEnvelope {
    private const val GCM_IV_BYTES = 12
    private const val CONTENT_KEY_BYTES = 32

    /**
     * Caches per-sender ECDH shared secrets for the duration of a single pull session and
     * zeroizes all cached secrets when closed.
     */
    class Session(private val privateKey: PrivateKey) : AutoCloseable {
        private val sharedSecrets = HashMap<String, ByteArray>()
        private var closed = false
        internal var ecdhAgreementCount = 0
            private set

        fun decrypt(
            context: EnvelopeContext,
            envelope: JSONObject,
            locale: Locale = Locale.ENGLISH,
        ): JSONObject {
            check(!closed) { "Decryption session is closed" }
            return decryptWithProvider(context, envelope, locale) { senderKey ->
                sharedSecrets.getOrPut(senderKey) {
                    ecdhAgreementCount++
                    computeSharedSecret(privateKey, senderKey)
                }
            }
        }

        override fun close() {
            if (closed) return
            closed = true
            sharedSecrets.values.forEach { secret -> Arrays.fill(secret, 0.toByte()) }
            sharedSecrets.clear()
        }
    }

    fun decrypt(
        privateKey: PrivateKey,
        context: EnvelopeContext,
        envelope: JSONObject,
        locale: Locale = Locale.ENGLISH,
    ): JSONObject {
        var singleShotShared: ByteArray? = null
        return try {
            decryptWithProvider(context, envelope, locale) { senderKey ->
                computeSharedSecret(privateKey, senderKey).also { singleShotShared = it }
            }
        } finally {
            singleShotShared?.let { Arrays.fill(it, 0.toByte()) }
        }
    }

    private fun decryptWithProvider(
        context: EnvelopeContext,
        envelope: JSONObject,
        locale: Locale,
        sharedSecretProvider: (String) -> ByteArray,
    ): JSONObject {
        val bucket = locale.appLocaleBucket()
        require(envelope.optInt("version") == 1 && envelope.optString("algorithm") == "ECDH-P256+A256GCM") {
            when (bucket) {
                AppLocaleBucket.ZH -> "不支持的加密信封"
                AppLocaleBucket.RU -> "Неподдерживаемый формат шифрования"
                AppLocaleBucket.EN -> "Unsupported encryption envelope"
            }
        }
        val senderKey = envelope.getString("senderPublicKey")
        if (!MessageDigest.isEqual(senderKey.toByteArray(Charsets.UTF_8), context.registeredSourceKey.toByteArray(Charsets.UTF_8))) {
            throw SecurityException(
                when (bucket) {
                    AppLocaleBucket.ZH -> "发送设备公钥与服务器记录不一致"
                    AppLocaleBucket.RU -> "Открытый ключ отправителя не совпадает с записью сервера"
                    AppLocaleBucket.EN -> "Sender public key does not match server record"
                },
            )
        }
        val wrapped = envelope.getJSONObject("wrappedKeys").getJSONObject(context.deviceId)
        var wrappingKeyBytes: ByteArray? = null
        var contentKey: ByteArray? = null
        var plaintext: ByteArray? = null
        return try {
            val shared = sharedSecretProvider(senderKey)
            wrappingKeyBytes = deriveWrappingKeyBytes(shared, context)
            val wrappingKey = SecretKeySpec(wrappingKeyBytes, "AES")
            contentKey = decryptBytes(
                key = wrappingKey,
                iv = wrapped.getString("iv"),
                aad = "${context.eventId}\n${context.deviceId}",
                ciphertext = wrapped.getString("ciphertext"),
                bucket = bucket,
            )
            require(contentKey.size == CONTENT_KEY_BYTES) {
                when (bucket) {
                    AppLocaleBucket.ZH -> "内容密钥长度无效"
                    AppLocaleBucket.RU -> "Недопустимая длина ключа содержимого"
                    AppLocaleBucket.EN -> "Invalid content key length"
                }
            }
            plaintext = decryptBytes(
                key = SecretKeySpec(contentKey, "AES"),
                iv = envelope.getString("payloadIv"),
                aad = context.eventId,
                ciphertext = envelope.getString("ciphertext"),
                bucket = bucket,
            )
            JSONObject(String(plaintext, Charsets.UTF_8))
        } finally {
            wrappingKeyBytes?.let { Arrays.fill(it, 0.toByte()) }
            contentKey?.let { Arrays.fill(it, 0.toByte()) }
            plaintext?.let { Arrays.fill(it, 0.toByte()) }
        }
    }

    private fun computeSharedSecret(privateKey: PrivateKey, senderKey: String): ByteArray {
        val publicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(decode(senderKey)))
        return KeyAgreement.getInstance("ECDH").apply {
            init(privateKey)
            doPhase(publicKey, true)
        }.generateSecret()
    }

    private fun deriveWrappingKeyBytes(shared: ByteArray, context: EnvelopeContext): ByteArray =
        MessageDigest.getInstance("SHA-256").apply {
            update("capsule-wrap-v1\n".toByteArray(Charsets.UTF_8))
            update(shared)
            update("\n${context.eventId}\n${context.deviceId}".toByteArray(Charsets.UTF_8))
        }.digest()

    private fun decryptBytes(
        key: SecretKeySpec,
        iv: String,
        aad: String,
        ciphertext: String,
        bucket: AppLocaleBucket,
    ): ByteArray {
        val ivBytes = decode(iv)
        require(ivBytes.size == GCM_IV_BYTES) {
            when (bucket) {
                AppLocaleBucket.ZH -> "加密随机数长度无效"
                AppLocaleBucket.RU -> "Недопустимая длина вектора инициализации"
                AppLocaleBucket.EN -> "Invalid encryption IV length"
            }
        }
        return Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, ivBytes))
            updateAAD(aad.toByteArray(Charsets.UTF_8))
            doFinal(decode(ciphertext))
        }
    }

    private fun decode(encoded: String): ByteArray = Base64.getDecoder().decode(encoded)
}
