package io.github.venompool888.fluidcapsule.rules

import android.content.Context
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

class VerifiedManifest internal constructor(
    val manifest: RuleManifest,
    manifestBytes: ByteArray,
    signatureBytes: ByteArray,
) {
    private val originalManifest = manifestBytes.clone()
    private val originalSignature = signatureBytes.clone()
    val manifestBytes: ByteArray get() = originalManifest.clone()
    val signatureBytes: ByteArray get() = originalSignature.clone()
}

class VerifiedRuleBundle internal constructor(
    val verifiedManifest: VerifiedManifest,
    packBytes: ByteArray,
    val pack: RulePack,
) {
    private val originalPack = packBytes.clone()
    val packBytes: ByteArray get() = originalPack.clone()
}

class RuleTrust(
    private val publicKeysById: Map<String, PublicKey>,
    private val defaultKeyId: String = DEFAULT_KEY_ID,
) {
    constructor(publicKey: PublicKey) : this(mapOf(DEFAULT_KEY_ID to publicKey), DEFAULT_KEY_ID)

    init {
        require(publicKeysById.isNotEmpty()) { "At least one signing public key is required" }
        require(defaultKeyId in publicKeysById) { "defaultKeyId must exist in publicKeysById" }
    }

    fun verifyManifest(bytes: ByteArray, base64Signature: ByteArray): VerifiedManifest {
        require(bytes.size <= 8_192) { "Manifest too large" }
        require(base64Signature.size <= 256) { "Signature too large" }
        val signatureBytes = try {
            Base64.getDecoder().decode(base64Signature.toString(Charsets.US_ASCII).trim())
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid signature encoding", e)
        }
        val selectedKeyId = RuleManifestCodec.peekOptionalKeyId(bytes) ?: defaultKeyId
        val publicKey = publicKeysById[selectedKeyId]
            ?: throw IllegalArgumentException("Unknown signing keyId: $selectedKeyId")
        val verifier = Signature.getInstance(ALGORITHM_ED25519)
        verifier.initVerify(publicKey)
        verifier.update(bytes)
        require(verifier.verify(signatureBytes)) { "Invalid manifest signature" }
        val manifest = RuleManifestCodec.decode(bytes)
        require((manifest.keyId ?: defaultKeyId) == selectedKeyId) { "Manifest keyId mismatch" }
        return VerifiedManifest(manifest, bytes, base64Signature)
    }

    fun verifyPack(manifest: VerifiedManifest, packBytes: ByteArray): VerifiedRuleBundle {
        require(packBytes.size <= 65_536) { "Pack too large" }
        val actualHash = MessageDigest.getInstance("SHA-256").digest(packBytes)
            .joinToString("") { "%02x".format(it) }
        require(actualHash == manifest.manifest.packSha256) { "Pack hash mismatch" }
        val pack = RulePackCodec.decode(packBytes)
        require(pack.version == manifest.manifest.version) { "Pack version mismatch" }
        return VerifiedRuleBundle(manifest, packBytes, pack)
    }

    companion object {
        const val DEFAULT_KEY_ID = "v1"
        private const val ALGORITHM_ED25519 = "Ed25519"
        @Volatile private var cachedOfficial: RuleTrust? = null

        fun official(context: Context): RuleTrust {
            cachedOfficial?.let { return it }
            return synchronized(this) {
                cachedOfficial ?: run {
                    val bytes = context.applicationContext.assets.open("rule_signing_public.der").use { it.readBytes() }
                    val key = KeyFactory.getInstance(ALGORITHM_ED25519)
                        .generatePublic(X509EncodedKeySpec(bytes))
                    RuleTrust(key).also { cachedOfficial = it }
                }
            }
        }
    }
}
