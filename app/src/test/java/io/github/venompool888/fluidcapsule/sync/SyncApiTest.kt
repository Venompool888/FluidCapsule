package io.github.venompool888.fluidcapsule.sync

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

class SyncApiTest {
    @Test fun normalizesWhitespaceAndTrailingSlashesAndPreservesBasePath() {
        assertEquals("https://example.com", SyncApi.normalizeServer("  https://example.com///  "))
        assertEquals("http://localhost:8080/sync", SyncApi.normalizeServer("http://localhost:8080/sync/", loopbackOnly))
        assertEquals("HTTPS://example.com", SyncApi.normalizeServer("HTTPS://example.com/"))
    }

    @Test fun rejectsMissingHostSchemeCredentialsQueryAndFragment() {
        listOf("", "example.com", "ftp://example.com", "https:///", "https://user:secret@example.com",
            "https://example.com?token=x", "https://example.com/#fragment", "https://bad host").forEach { server ->
            assertThrows(server, IllegalArgumentException::class.java) { SyncApi.normalizeServer(server) }
        }
    }

    @Test fun httpIsRejectedWhereCleartextIsNotPermitted() {
        assertEquals("http://127.0.0.1:8787", SyncApi.normalizeServer("http://127.0.0.1:8787", loopbackOnly))
        listOf("HTTP://example.com", "http://localhost.example.com", "http://192.168.1.2").forEach { server ->
            assertThrows(server, IllegalArgumentException::class.java) { SyncApi.normalizeServer(server, loopbackOnly) }
        }
        // HTTPS never consults the cleartext policy.
        assertEquals("https://example.com", SyncApi.normalizeServer("https://example.com", cleartextPermitted = { error("not consulted") }))
    }

    @Test fun waitForMessagesUses25SecondTimeoutAndHonorsAvailableFlag() {
        val requests = mutableListOf<FakeHttpConnection>()
        val api = SyncApi("https://relay.example.com", "tok", "1.7.1") { url ->
            val body = if (requests.isEmpty()) """{"available":false}""" else """{"available":true}"""
            FakeHttpConnection(url, 200, body.toByteArray()).also { requests.add(it) }
        }

        assertFalse(api.waitForMessages { })
        assertTrue(api.waitForMessages { })

        assertEquals("/api/v1/messages/wait?timeout=25", requests[0].url.file)
        assertEquals(SyncApi.WAIT_READ_TIMEOUT_MS, requests[0].readTimeout)
        assertFalse(requests[0].instanceFollowRedirects)
    }

    @Test fun enforcesTwoMiBResponseSizeCapOnStreamAndContentLength() {
        // Exact boundary passes readBoundedUtf8.
        val exactLimit = ByteArray(SyncApi.MAX_RESPONSE_BYTES) { 'a'.code.toByte() }
        assertEquals(SyncApi.MAX_RESPONSE_BYTES, SyncApi.readBoundedUtf8(ByteArrayInputStream(exactLimit)).length)

        // One byte over limit fails closed with IOException.
        val oversize = ByteArray(SyncApi.MAX_RESPONSE_BYTES + 1) { 'a'.code.toByte() }
        assertThrows(IOException::class.java) {
            SyncApi.readBoundedUtf8(ByteArrayInputStream(oversize))
        }

        // Declared Content-Length > 2 MiB fails before reading stream.
        val api = SyncApi("https://relay.example.com", "tok", "1.7.1") { url ->
            FakeHttpConnection(
                url = url,
                status = 200,
                body = "{}".toByteArray(),
                declaredContentLength = (SyncApi.MAX_RESPONSE_BYTES + 1).toLong(),
            )
        }
        assertThrows(IOException::class.java) { api.get("/api/v1/messages") }
    }

    @Test fun truncatesErrorMessagesTo512CharsAndStripsNewlines() {
        val hugeMessage = "line1\nline2\r" + "x".repeat(1_000)
        val errorJson = JSONObject().put("message", hugeMessage).toString().toByteArray()
        val api = SyncApi("https://relay.example.com", "tok", "1.7.1") { url ->
            FakeHttpConnection(url, 400, errorJson)
        }
        val thrown = assertThrows(SyncApi.ApiException::class.java) { api.get("/api/v1/devices") }
        assertEquals(400, thrown.status)
        assertEquals(SyncApi.MAX_ERROR_MESSAGE_CHARS, thrown.message!!.length)
        assertFalse(thrown.message!!.contains('\n'))
        assertFalse(thrown.message!!.contains('\r'))
        assertTrue(thrown.message!!.endsWith("…"))
    }

    @Test fun acknowledgeDeliveriesUsesBatchEndpointAndFallsBackToSingleOn404() {
        val batchCalls = mutableListOf<Pair<String, String>>()
        val batchApi = SyncApi("https://relay.example.com", "tok", "1.7.1") { url ->
            FakeHttpConnection(url, 200, """{"acknowledged":3}""".toByteArray()) { body ->
                batchCalls.add(url.path to body)
            }
        }
        batchApi.acknowledgeDeliveries(listOf(10L, 11L, 12L, 11L))
        assertEquals(1, batchCalls.size)
        assertEquals("/api/v1/messages/ack", batchCalls.single().first)
        val sentIds = JSONObject(batchCalls.single().second).getJSONArray("deliveryIds")
        assertEquals(listOf(10L, 11L, 12L), (0 until sentIds.length()).map { sentIds.getLong(it) })

        val fallbackPaths = mutableListOf<String>()
        val legacyApi = SyncApi("https://relay.example.com", "tok", "1.7.1") { url ->
            fallbackPaths.add(url.path)
            val status = when (url.path) {
                "/api/v1/messages/ack" -> 404
                "/api/v1/messages/11/ack" -> 404 // already acked, must be ignored cleanly
                else -> 204
            }
            FakeHttpConnection(url, status, ByteArray(0))
        }
        legacyApi.acknowledgeDeliveries(listOf(10L, 11L, 12L))
        assertEquals(
            listOf(
                "/api/v1/messages/ack",
                "/api/v1/messages/10/ack",
                "/api/v1/messages/11/ack",
                "/api/v1/messages/12/ack",
            ),
            fallbackPaths,
        )
    }

    private class FakeHttpConnection(
        url: URL,
        private val status: Int,
        private val body: ByteArray,
        private val declaredContentLength: Long = -1L,
        private val onBodyWritten: ((String) -> Unit)? = null,
    ) : HttpURLConnection(url) {
        private val out = object : ByteArrayOutputStream() {
            override fun close() {
                super.close()
                onBodyWritten?.invoke(toString(Charsets.UTF_8.name()))
            }
        }

        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getResponseCode(): Int = status
        override fun getContentLengthLong(): Long = declaredContentLength
        override fun getOutputStream(): OutputStream = out
        override fun getInputStream(): InputStream = ByteArrayInputStream(body)
        override fun getErrorStream(): InputStream = ByteArrayInputStream(body)
    }

    private val loopbackOnly: (String) -> Boolean = { it == "localhost" || it == "127.0.0.1" }
}
