package io.github.venompool888.fluidcapsule.rules

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

interface RuleSource {
    fun fetchManifest(): Pair<ByteArray, ByteArray>
    fun fetchPack(version: Int): ByteArray
}

/** Transient HTTP status (429 / 5xx) that should be treated as offline/retryable, not tampering. */
class RuleHttpRetryableException(val statusCode: Int, message: String) : IOException(message)

/** Only the official, fixed raw GitHub paths can be requested. */
class RuleHttpClient(
    private val connectionFactory: (URL) -> HttpURLConnection = { url -> url.openConnection() as HttpURLConnection },
) : RuleSource {
    private val base = "https://raw.githubusercontent.com/Venompool888/FluidCapsule/main/rules/stable/"

    override fun fetchManifest(): Pair<ByteArray, ByteArray> =
        get("manifest.json", 8_192) to get("manifest.sig", 256)

    override fun fetchPack(version: Int): ByteArray {
        require(version > 0) { "Invalid pack version" }
        return get("packs/$version.json", 65_536)
    }

    private fun get(path: String, maxBytes: Int): ByteArray {
        val url = URL(base + path)
        val connection = connectionFactory(url)
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            connection.requestMethod = "GET"
            connection.useCaches = false
            val code = connection.responseCode
            if (code == HTTP_TOO_MANY_REQUESTS || code in 500..599) {
                throw RuleHttpRetryableException(code, "Retryable rule response: HTTP $code")
            }
            require(code == HttpURLConnection.HTTP_OK) { "Unexpected rule response: HTTP $code" }
            require(connection.contentLengthLong <= maxBytes) { "Rule response too large" }
            val output = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(4_096)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    require(output.size() + count <= maxBytes) { "Rule response too large" }
                    output.write(buffer, 0, count)
                }
            }
            return output.toByteArray()
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val HTTP_TOO_MANY_REQUESTS = 429
    }
}
