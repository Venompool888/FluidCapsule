package io.github.venompool888.fluidcapsule.rules

import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

data class RuleManifest(
    val schemaVersion: Int,
    val version: Int,
    val minAppVersionCode: Int,
    val packSha256: String,
    val notes: String,
    val expiresAt: Long? = null,
    val keyId: String? = null,
) {
    fun isExpired(nowMillis: Long): Boolean = expiresAt != null && nowMillis > expiresAt
}

object RuleManifestCodec {
    private val requiredFields = setOf("schemaVersion", "version", "minAppVersionCode", "packSha256", "notes")
    private val optionalFields = setOf("expiresAt", "keyId")
    private val allowedFields = requiredFields + optionalFields
    private val hashPattern = Regex("[0-9a-f]{64}")
    private val keyIdPattern = Regex("[a-z0-9._-]{1,32}")

    internal fun peekOptionalKeyId(bytes: ByteArray): String? {
        require(bytes.size <= 8_192) { "Manifest exceeds 8 KiB" }
        val content = decodeUtf8(bytes)
        val obj = try {
            JSONObject(content)
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid manifest", e)
        }
        if (!obj.has("keyId")) return null
        val value = (obj.get("keyId") as? String)
            ?: throw IllegalArgumentException("keyId must be a string")
        require(keyIdPattern.matches(value)) { "Invalid keyId" }
        return value
    }

    fun decode(bytes: ByteArray): RuleManifest {
        require(bytes.size <= 8_192) { "Manifest exceeds 8 KiB" }
        val content = decodeUtf8(bytes)
        try {
            val obj = JSONObject(content)
            val actualKeys = obj.keys().asSequence().toSet()
            require(actualKeys.containsAll(requiredFields) && allowedFields.containsAll(actualKeys)) {
                "Unknown or missing manifest field"
            }
            fun integer(key: String): Int {
                val value = obj.get(key)
                require(value is Int) { "$key must be an integer" }
                return value
            }
            fun optionalPositiveLong(key: String): Long? {
                if (!obj.has(key)) return null
                val value = obj.get(key)
                val parsed = when (value) {
                    is Long -> value
                    is Int -> value.toLong()
                    else -> throw IllegalArgumentException("$key must be an integer timestamp")
                }
                require(parsed > 0L) { "$key must be positive" }
                return parsed
            }
            fun string(key: String): String =
                (obj.get(key) as? String) ?: throw IllegalArgumentException("$key must be a string")
            fun optionalKeyId(): String? {
                if (!obj.has("keyId")) return null
                val value = string("keyId")
                require(keyIdPattern.matches(value)) { "Invalid keyId" }
                return value
            }

            val manifest = RuleManifest(
                schemaVersion = integer("schemaVersion"),
                version = integer("version"),
                minAppVersionCode = integer("minAppVersionCode"),
                packSha256 = string("packSha256"),
                notes = string("notes"),
                expiresAt = optionalPositiveLong("expiresAt"),
                keyId = optionalKeyId(),
            )
            require(manifest.schemaVersion == 1 && manifest.version > 0 && manifest.minAppVersionCode > 0)
            require(hashPattern.matches(manifest.packSha256))
            require(manifest.notes.length <= 1_000)
            return manifest
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid manifest", e)
        }
    }

    private fun decodeUtf8(bytes: ByteArray): String = try {
        StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
    } catch (e: Exception) {
        throw IllegalArgumentException("Invalid UTF-8", e)
    }
}
