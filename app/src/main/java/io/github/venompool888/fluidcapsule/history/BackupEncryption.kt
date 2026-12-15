package io.github.venompool888.fluidcapsule.history

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.Reader
import java.io.StringReader
import java.io.StringWriter
import java.io.Writer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class BackupPassphraseRequiredException(
    message: String = "Passphrase is required to decrypt this backup",
) : IllegalStateException(message)

class BackupDecryptionException(
    message: String = "Unable to decrypt backup; check passphrase or file integrity",
    cause: Throwable? = null,
) : GeneralSecurityException(message, cause)

class BackupSizeLimitExceededException(
    message: String = "Backup file exceeds maximum allowed size",
) : IOException(message)

/**
 * Passphrase-based AEAD encryption helper shared by Notification History and Settings backups.
 *
 * Security invariants:
 * - KDF: PBKDF2WithHmacSHA256 with >= 210,000 iterations (bounded <= 2,000,000 on decrypt to avoid CPU DoS)
 * - Random 16-byte salt and random 12-byte GCM nonce per encryption
 * - AES-256-GCM (128-bit auth tag) with envelope metadata bound into AAD
 * - Expected [payloadFormat] is authenticated via AAD and checked fail-closed to prevent cross-type replay
 * - Derived key bytes and copied passphrase characters are zeroized in finally blocks
 */
object BackupEncryption {
    const val ENVELOPE_FORMAT = "fluidcapsule.encrypted-backup.v1"
    const val ENVELOPE_SCHEMA_VERSION = 1
    const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
    const val CIPHER_ALGORITHM = "AES-256-GCM"
    const val MIN_KDF_ITERATIONS = 210_000
    const val DEFAULT_KDF_ITERATIONS = 210_000
    const val MAX_KDF_ITERATIONS = 2_000_000
    const val SALT_BYTES = 16
    const val IV_BYTES = 12
    const val KEY_BITS = 256
    const val GCM_TAG_BITS = 128

    /** Max accepted backup file size on import staging (64 MiB). */
    const val MAX_BACKUP_FILE_BYTES = 64L * 1024L * 1024L

    /** Max plaintext size before AES-GCM encryption (48 MiB fits within 64 MiB base64 envelope). */
    const val MAX_PLAINTEXT_BYTES = 48 * 1024 * 1024

    private val NON_NEGATIVE_INT_REGEX = Regex("0|[1-9][0-9]*")
    private val secureRandom = SecureRandom()

    fun encryptToString(
        plaintext: ByteArray,
        payloadFormat: String,
        passphrase: CharArray,
        iterations: Int = DEFAULT_KDF_ITERATIONS,
    ): String {
        val writer = StringWriter()
        encryptToWriter(plaintext, payloadFormat, passphrase, writer, iterations)
        return writer.toString()
    }

    fun encryptToWriter(
        plaintext: ByteArray,
        payloadFormat: String,
        passphrase: CharArray,
        output: Writer,
        iterations: Int = DEFAULT_KDF_ITERATIONS,
    ) {
        require(passphrase.isNotEmpty()) { "Passphrase must not be empty" }
        require(payloadFormat.isNotBlank()) { "payloadFormat must not be blank" }
        require(iterations in MIN_KDF_ITERATIONS..MAX_KDF_ITERATIONS) {
            "KDF iterations must be between $MIN_KDF_ITERATIONS and $MAX_KDF_ITERATIONS"
        }
        if (plaintext.size > MAX_PLAINTEXT_BYTES) {
            throw BackupSizeLimitExceededException("Plaintext backup exceeds maximum encrypted size")
        }

        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }
        val saltBase64 = Base64.getEncoder().encodeToString(salt)
        val ivBase64 = Base64.getEncoder().encodeToString(iv)
        val aad = buildAad(payloadFormat, iterations, saltBase64)

        val keyBytes = deriveKey(passphrase, salt, iterations)
        val ciphertext = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(aad)
            cipher.doFinal(plaintext)
        } finally {
            keyBytes.fill(0)
        }

        val ciphertextBase64 = Base64.getEncoder().encodeToString(ciphertext)
        StrictJsonWriter(output).use { json ->
            json.beginObject()
            json.name("format").value(ENVELOPE_FORMAT)
            json.name("schemaVersion").value(ENVELOPE_SCHEMA_VERSION)
            json.name("payloadFormat").value(payloadFormat)
            json.name("kdf").value(KDF_ALGORITHM)
            json.name("iterations").value(iterations)
            json.name("salt").value(saltBase64)
            json.name("cipher").value(CIPHER_ALGORITHM)
            json.name("iv").value(ivBase64)
            json.name("ciphertext").value(ciphertextBase64)
            json.endObject()
        }
    }

    fun decrypt(
        envelopeJson: String,
        expectedPayloadFormat: String,
        passphrase: CharArray?,
    ): ByteArray = decrypt(StringReader(envelopeJson), expectedPayloadFormat, passphrase)

    fun decrypt(
        file: File,
        expectedPayloadFormat: String,
        passphrase: CharArray?,
    ): ByteArray {
        if (file.length() > MAX_BACKUP_FILE_BYTES) {
            throw BackupSizeLimitExceededException()
        }
        return NotificationHistoryBackupCodec.utf8Reader(file.inputStream()).use { reader ->
            decrypt(reader, expectedPayloadFormat, passphrase)
        }
    }

    fun decrypt(
        input: Reader,
        expectedPayloadFormat: String,
        passphrase: CharArray?,
    ): ByteArray {
        if (passphrase == null || passphrase.isEmpty()) {
            throw BackupPassphraseRequiredException()
        }
        require(expectedPayloadFormat.isNotBlank()) { "expectedPayloadFormat must not be blank" }

        val envelope = parseEnvelope(input)
        if (envelope.payloadFormat != expectedPayloadFormat) {
            throw BackupDecryptionException("Encrypted backup payload format mismatch")
        }

        val salt = decodeStrictBase64(envelope.saltBase64, "salt")
        if (salt.size != SALT_BYTES) {
            throw BackupDecryptionException("Encrypted backup has invalid salt length")
        }
        val iv = decodeStrictBase64(envelope.ivBase64, "iv")
        if (iv.size != IV_BYTES) {
            throw BackupDecryptionException("Encrypted backup has invalid IV length")
        }
        val ciphertext = decodeStrictBase64(envelope.ciphertextBase64, "ciphertext")
        if (ciphertext.size < GCM_TAG_BITS / 8) {
            throw BackupDecryptionException("Encrypted backup ciphertext is truncated")
        }

        val aad = buildAad(envelope.payloadFormat, envelope.iterations, envelope.saltBase64)
        val keyBytes = deriveKey(passphrase, salt, envelope.iterations)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(aad)
            cipher.doFinal(ciphertext)
        } catch (error: GeneralSecurityException) {
            throw BackupDecryptionException(cause = error)
        } finally {
            keyBytes.fill(0)
        }
    }

    /**
     * Inspects top-level `"format"` without loading large string values into memory.
     * Returns `true` iff the document is a JSON object whose top-level `"format"` equals [ENVELOPE_FORMAT].
     */
    fun isEncryptedEnvelope(file: File): Boolean {
        if (!file.exists() || file.length() > MAX_BACKUP_FILE_BYTES) return false
        return runCatching {
            NotificationHistoryBackupCodec.utf8Reader(file.inputStream()).use(::detectEncryptedFormat)
        }.getOrDefault(false)
    }

    fun isEncryptedEnvelope(content: String): Boolean {
        if (content.length > MAX_BACKUP_FILE_BYTES) return false
        return runCatching {
            StringReader(content).use(::detectEncryptedFormat)
        }.getOrDefault(false)
    }

    /**
     * Copies from [input] to [output], aborting immediately if more than [maxBytes] are read.
     */
    fun copyWithLimit(
        input: InputStream,
        output: OutputStream,
        maxBytes: Long = MAX_BACKUP_FILE_BYTES,
    ): Long {
        require(maxBytes >= 0L) { "maxBytes must be non-negative" }
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) return total
            total += read
            if (total > maxBytes) {
                throw BackupSizeLimitExceededException("Backup stream exceeds maximum size of $maxBytes bytes")
            }
            output.write(buffer, 0, read)
        }
    }

    private fun detectEncryptedFormat(input: Reader): Boolean {
        StrictJsonReader(
            input = input,
            maxStringLength = MAX_BACKUP_FILE_BYTES.toInt(),
            maxNestingDepth = StrictJsonInput.DEFAULT_MAX_NESTING_DEPTH,
        ).use { json ->
            if (json.peek() != StrictJsonToken.BEGIN_OBJECT) return false
            json.beginObject()
            while (json.hasNextObjectEntry()) {
                val name = json.nextName()
                if (name == "format") {
                    return json.peek() == StrictJsonToken.STRING && json.nextString() == ENVELOPE_FORMAT
                }
                json.skipValue()
            }
            return false
        }
    }

    private data class ParsedEnvelope(
        val payloadFormat: String,
        val iterations: Int,
        val saltBase64: String,
        val ivBase64: String,
        val ciphertextBase64: String,
    )

    private fun parseEnvelope(input: Reader): ParsedEnvelope {
        val requiredFields = setOf(
            "format",
            "schemaVersion",
            "payloadFormat",
            "kdf",
            "iterations",
            "salt",
            "cipher",
            "iv",
            "ciphertext",
        )
        StrictJsonReader(
            input = input,
            maxStringLength = MAX_BACKUP_FILE_BYTES.toInt(),
            maxNestingDepth = 4,
        ).use { json ->
            require(json.peek() == StrictJsonToken.BEGIN_OBJECT) { "Encrypted backup root must be a JSON object" }
            val seen = mutableSetOf<String>()
            var payloadFormat: String? = null
            var iterations: Int? = null
            var saltBase64: String? = null
            var ivBase64: String? = null
            var ciphertextBase64: String? = null

            json.beginObject()
            while (json.hasNextObjectEntry()) {
                val name = json.nextName()
                require(seen.add(name)) { "Encrypted backup contains duplicate field '$name'" }
                when (name) {
                    "format" -> {
                        val fmt = readRequiredString(json, 128)
                        require(fmt == ENVELOPE_FORMAT) { "Not an encrypted FluidCapsule backup" }
                    }
                    "schemaVersion" -> {
                        val version = readNonNegativeLong(json)
                        require(version == ENVELOPE_SCHEMA_VERSION.toLong()) {
                            "Unsupported encrypted backup schema version"
                        }
                    }
                    "payloadFormat" -> payloadFormat = readRequiredString(json, 128)
                    "kdf" -> {
                        val kdf = readRequiredString(json, 64)
                        require(kdf == KDF_ALGORITHM) { "Unsupported KDF algorithm" }
                    }
                    "iterations" -> {
                        val iter = readNonNegativeLong(json)
                        require(iter in MIN_KDF_ITERATIONS.toLong()..MAX_KDF_ITERATIONS.toLong()) {
                            "Encrypted backup KDF iteration count out of allowed range"
                        }
                        iterations = iter.toInt()
                    }
                    "salt" -> saltBase64 = readRequiredString(json, 128)
                    "cipher" -> {
                        val cipher = readRequiredString(json, 64)
                        require(cipher == CIPHER_ALGORITHM) { "Unsupported cipher algorithm" }
                    }
                    "iv" -> ivBase64 = readRequiredString(json, 128)
                    "ciphertext" -> ciphertextBase64 = readRequiredString(json, MAX_BACKUP_FILE_BYTES.toInt())
                    else -> throw IllegalArgumentException("Unexpected field '$name' in encrypted backup envelope")
                }
            }
            json.endObject()
            require(seen.containsAll(requiredFields)) { "Encrypted backup is missing required fields" }
            json.expectEndDocument()
            return ParsedEnvelope(
                payloadFormat = payloadFormat!!,
                iterations = iterations!!,
                saltBase64 = saltBase64!!,
                ivBase64 = ivBase64!!,
                ciphertextBase64 = ciphertextBase64!!,
            )
        }
    }

    private fun readRequiredString(json: StrictJsonReader, maxLen: Int): String {
        require(json.peek() == StrictJsonToken.STRING) { "Expected string field in encrypted backup" }
        val value = json.nextString()
        require(value.isNotEmpty() && value.length <= maxLen) { "Invalid string field length in encrypted backup" }
        return value
    }

    private fun readNonNegativeLong(json: StrictJsonReader): Long {
        require(json.peek() == StrictJsonToken.NUMBER) { "Expected integer field in encrypted backup" }
        val raw = json.nextNumberRaw()
        require(NON_NEGATIVE_INT_REGEX.matches(raw)) { "Encrypted backup integer must be non-negative" }
        return requireNotNull(raw.toLongOrNull()) { "Encrypted backup integer out of range" }
    }

    private fun decodeStrictBase64(encoded: String, fieldName: String): ByteArray = try {
        Base64.getDecoder().decode(encoded)
    } catch (error: IllegalArgumentException) {
        throw BackupDecryptionException("Invalid base64 in encrypted backup field '$fieldName'", error)
    }

    private fun buildAad(payloadFormat: String, iterations: Int, saltBase64: String): ByteArray =
        "$ENVELOPE_FORMAT\n$ENVELOPE_SCHEMA_VERSION\n$payloadFormat\n$KDF_ALGORITHM\n$iterations\n$CIPHER_ALGORITHM\n$saltBase64"
            .toByteArray(Charsets.UTF_8)

    private fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val passphraseCopy = passphrase.copyOf()
        val spec = PBEKeySpec(passphraseCopy, salt, iterations, KEY_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance(KDF_ALGORITHM)
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            passphraseCopy.fill('\u0000')
        }
    }
}
