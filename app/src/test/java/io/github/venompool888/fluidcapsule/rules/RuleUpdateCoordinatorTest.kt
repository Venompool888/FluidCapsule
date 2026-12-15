package io.github.venompool888.fluidcapsule.rules

import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64

class RuleUpdateCoordinatorTest {
    private val keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    private val trust = RuleTrust(keys.public)
    private val pack = packBytes(2)
    private val manifest = manifestBytes(2, pack)
    private val signature = sign(manifest)
    private val state = FakeState()
    private val client = FakeClient(manifest to signature, pack)
    private var installed = 1
    private var activations = 0
    private var now = 1_000_000L

    @Test fun sixHourCacheSkipsSecondNetworkCheck() {
        val coordinator = coordinator()
        assertTrue(coordinator.check(false) is RuleCheckResult.Available)
        assertTrue(coordinator.check(false) is RuleCheckResult.Available)
        assertEquals(1, client.manifestCalls)
        assertEquals(0, client.packCalls)
        assertEquals(1, state.batchedManifestSaves)
    }

    @Test fun cachedManifestSurvivesCoordinatorRestart() {
        coordinator().check(false)
        val second = coordinator().check(false)
        assertTrue(second is RuleCheckResult.Available)
        assertEquals(1, client.manifestCalls)
        state.signature = "corrupt".toByteArray()
        coordinator().check(false)
        assertEquals(2, client.manifestCalls)
    }

    @Test fun manualCheckBypassesCache() {
        coordinator().check(false)
        coordinator().check(true)
        assertEquals(2, client.manifestCalls)
    }

    @Test fun incompatibleManifestNeverOffersInstall() {
        assertTrue(coordinator(appVersion = 37).check(false) is RuleCheckResult.Incompatible)
        assertEquals(0, client.packCalls)
    }

    @Test fun offlineAndRetryableHttpErrorsKeepCurrentVersionAndReportOffline() {
        client.failWith = IOException("offline")
        assertTrue(coordinator().check(false) is RuleCheckResult.Offline)
        client.failWith = RuleHttpRetryableException(429, "rate limited")
        assertTrue(coordinator().check(true) is RuleCheckResult.Offline)
        client.failWith = RuleHttpRetryableException(503, "service unavailable")
        assertTrue(coordinator().check(true) is RuleCheckResult.Offline)
        assertEquals(1, installed)
        assertEquals(0, activations)
    }

    @Test fun tamperedPackDoesNotInstall() {
        val available = coordinator().check(false) as RuleCheckResult.Available
        client.pack = pack + byteArrayOf(1)
        assertTrue(coordinator().install(available.manifest) is RuleInstallResult.Failed)
        assertEquals(1, installed)
        assertEquals(0, activations)
    }

    @Test fun installRequiresUserCall() {
        val coordinator = coordinator()
        val available = coordinator.check(false) as RuleCheckResult.Available
        assertEquals(0, client.packCalls)
        assertEquals(1, installed)
        assertTrue(coordinator.install(available.manifest) is RuleInstallResult.Installed)
        assertEquals(2, installed)
        assertEquals(1, activations)
    }

    @Test fun dismissedVersionPromptsOnlyOnceAndSubscriptionCanBeDisabled() {
        val coordinator = coordinator()
        assertTrue((coordinator.check(false) as RuleCheckResult.Available).shouldPrompt)
        coordinator.dismiss(2)
        assertFalse((coordinator.check(false) as RuleCheckResult.Available).shouldPrompt)
        state.subscriptionEnabled = false
        assertTrue(coordinator.check(false) is RuleCheckResult.Disabled)
        assertTrue(coordinator.check(true) is RuleCheckResult.Available)
    }

    @Test fun monotonicAntiDowngradeFloorPersistsAcrossRestoreBuiltIn() {
        val pack3 = packBytes(3)
        val manifest3 = manifestBytes(3, pack3)
        val sig3 = sign(manifest3)
        val pack4 = packBytes(4)
        val manifest4 = manifestBytes(4, pack4)
        val sig4 = sign(manifest4)

        client.manifest = manifest3 to sig3
        client.pack = pack3

        val coordinator = coordinator()
        val avail3 = coordinator.check(true) as RuleCheckResult.Available
        assertEquals(RuleInstallResult.Installed(3), coordinator.install(avail3.manifest))
        assertEquals(3, installed)
        assertEquals(3, state.highestInstalledVersion)

        // Restore back to built-in v1; anti-downgrade floor MUST remain 3.
        coordinator.restoreBuiltIn()
        assertEquals(1, installed)
        assertEquals(3, state.highestInstalledVersion)

        // Replay of older validly-signed v2 MUST be rejected on both check() and install()!
        client.manifest = manifest to signature
        client.pack = pack
        assertEquals(RuleCheckResult.Failed, coordinator.check(true))
        val verifiedV2 = trust.verifyManifest(manifest, signature)
        assertEquals(RuleInstallResult.Incompatible, coordinator.install(verifiedV2))
        assertEquals(1, installed)

        // Re-offering v3 is allowed without re-prompting, and upgrading to v4 succeeds & raises floor to 4.
        client.manifest = manifest3 to sig3
        client.pack = pack3
        val recheck3 = coordinator.check(true) as RuleCheckResult.Available
        assertFalse(recheck3.shouldPrompt)

        client.manifest = manifest4 to sig4
        client.pack = pack4
        val avail4 = coordinator.check(true) as RuleCheckResult.Available
        assertTrue(avail4.shouldPrompt)
        assertEquals(RuleInstallResult.Installed(4), coordinator.install(avail4.manifest))
        assertEquals(4, state.highestInstalledVersion)
    }

    @Test fun expiredManifestIsRejectedAndNeverServedFromCache() {
        val expiringManifest = manifestBytes(2, pack, expiresAt = now + 10_000L)
        client.manifest = expiringManifest to sign(expiringManifest)

        val coordinator = coordinator()
        val avail = coordinator.check(false) as RuleCheckResult.Available
        assertEquals(2, avail.manifest.manifest.version)

        // Advance clock past expiresAt: cached manifest is invalidated and network expired manifest fails.
        now += 10_001L
        assertEquals(RuleCheckResult.Failed, coordinator.check(false))
        assertEquals(2, client.manifestCalls)
        assertEquals(RuleInstallResult.Failed, coordinator.install(avail.manifest))
    }

    private fun packBytes(version: Int): ByteArray =
        """{"schemaVersion":1,"version":$version,"otpKeywords":[],"otpBindings":[],"verificationRequests":[],"otpExclusions":[],"linkExclusions":[]}""".toByteArray()

    private fun manifestBytes(version: Int, packBytes: ByteArray, expiresAt: Long? = null): ByteArray {
        val hash = MessageDigest.getInstance("SHA-256").digest(packBytes).joinToString("") { "%02x".format(it) }
        val expiryField = expiresAt?.let { ""","expiresAt":$it""" }.orEmpty()
        return """{"schemaVersion":1,"version":$version,"minAppVersionCode":38,"packSha256":"$hash","notes":"test"$expiryField}""".toByteArray()
    }

    private fun sign(manifestBytes: ByteArray): ByteArray = Signature.getInstance("Ed25519").run {
        initSign(keys.private)
        update(manifestBytes)
        Base64.getEncoder().encode(sign())
    }

    private fun coordinator(appVersion: Int = 38) = RuleUpdateCoordinator(
        client, trust, { installed }, { installed = it.pack.version; activations++ },
        { installed = 1 }, state, appVersion, { now },
    )

    private class FakeClient(var manifest: Pair<ByteArray, ByteArray>, var pack: ByteArray) : RuleSource {
        var manifestCalls = 0
        var packCalls = 0
        var failWith: Exception? = null
        override fun fetchManifest(): Pair<ByteArray, ByteArray> {
            manifestCalls++
            failWith?.let { throw it }
            return manifest
        }
        override fun fetchPack(version: Int): ByteArray { packCalls++; return pack }
    }

    private class FakeState : RuleUpdateStateStore {
        override var subscriptionEnabled = true
        override var lastSuccessfulCheckMillis = 0L
        override var manifest: ByteArray? = null
        override var signature: ByteArray? = null
        override var dismissedVersion = 0
        override var restoredVersion = 0
        override var highestInstalledVersion = 0
        var batchedManifestSaves = 0

        override fun saveVerifiedManifest(manifest: ByteArray, signature: ByteArray, checkedAtMillis: Long) {
            batchedManifestSaves++
            super.saveVerifiedManifest(manifest, signature, checkedAtMillis)
        }
    }
}
