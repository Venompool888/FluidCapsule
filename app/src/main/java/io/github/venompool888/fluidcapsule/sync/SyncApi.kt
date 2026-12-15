package io.github.venompool888.fluidcapsule.sync

import android.content.Context
import android.security.NetworkSecurityPolicy
import io.github.venompool888.fluidcapsule.settings.AppLocaleBucket
import io.github.venompool888.fluidcapsule.settings.activeLocale
import io.github.venompool888.fluidcapsule.settings.appLocaleBucket
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale

class SyncApi(
    private val server: String,
    private val token: String,
    private val versionName: String,
    private val locale: Locale = Locale.ENGLISH,
    private val connectionFactory: (URL) -> HttpURLConnection = { url -> url.openConnection() as HttpURLConnection },
) {
    fun get(path: String): JSONObject = request("GET", path)
    fun post(path: String, body: JSONObject): JSONObject = request("POST", path, body)
    fun put(path: String, body: JSONObject): JSONObject = request("PUT", path, body)

    // Match the relay server's 25s long-poll timeout with generous readTimeout headroom.
    fun waitForMessages(onOpen: (HttpURLConnection) -> Unit): Boolean =
        request(
            method = "GET",
            path = "/api/v1/messages/wait?timeout=$WAIT_TIMEOUT_SECONDS",
            readTimeoutMs = WAIT_READ_TIMEOUT_MS,
            onOpen = onOpen,
        ).getBoolean("available")

    /**
     * Acknowledges a batch of delivery IDs via `POST /api/v1/messages/ack`, transparently
     * falling back to single-message `POST /api/v1/messages/{id}/ack` if an older relay
     * server returns HTTP 404 for the batch endpoint.
     */
    fun acknowledgeDeliveries(deliveryIds: List<Long>) {
        if (deliveryIds.isEmpty()) return
        val distinct = deliveryIds.distinct()
        var batchUnsupported = false
        for (chunk in distinct.chunked(MAX_ACK_BATCH)) {
            if (!batchUnsupported) {
                try {
                    post(
                        "/api/v1/messages/ack",
                        JSONObject().put("deliveryIds", JSONArray(chunk)),
                    )
                    continue
                } catch (error: ApiException) {
                    if (error.status != 404) throw error
                    batchUnsupported = true
                }
            }
            for (deliveryId in chunk) {
                try {
                    post("/api/v1/messages/$deliveryId/ack", JSONObject())
                } catch (error: ApiException) {
                    // The previous ack may have reached the server even if its response was lost.
                    if (error.status != 404) throw error
                }
            }
        }
    }

    private fun request(
        method: String,
        path: String,
        body: JSONObject? = null,
        readTimeoutMs: Int = DEFAULT_READ_TIMEOUT_MS,
        onOpen: ((HttpURLConnection) -> Unit)? = null,
    ): JSONObject {
        val connection = connectionFactory(URI(server + path).toURL())
        try {
            connection.connectTimeout = DEFAULT_CONNECT_TIMEOUT_MS
            connection.readTimeout = readTimeoutMs
            connection.useCaches = false
            connection.instanceFollowRedirects = false
            connection.requestMethod = method
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "FluidCapsule-Android/$versionName")
            if (token.isNotBlank()) connection.setRequestProperty("Authorization", "Bearer $token")
            onOpen?.invoke(connection)
            if (body != null) writeBody(connection, body)
            val status = connection.responseCode
            val isError = status >= 400
            val maxBytes = if (isError) MAX_ERROR_RESPONSE_BYTES else MAX_RESPONSE_BYTES
            val declaredLength = connection.contentLengthLong
            if (!isError && declaredLength > maxBytes) {
                throw IOException(responseTooLargeMessage(locale))
            }
            val stream = if (isError) connection.errorStream else connection.inputStream
            val response = if (isError) {
                readBoundedErrorUtf8(stream, maxBytes)
            } else {
                readBoundedUtf8(stream, maxBytes, locale)
            }
            if (status !in 200..299) {
                val rawMessage = runCatching { JSONObject(response).optString("message") }.getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: when (locale.appLocaleBucket()) {
                    AppLocaleBucket.ZH -> "服务器返回 $status"
                    AppLocaleBucket.RU -> "Ответ сервера: $status"
                    AppLocaleBucket.EN -> "Server returned $status"
                }
                throw ApiException(status, sanitizeErrorMessage(rawMessage))
            }
            return if (response.isBlank()) JSONObject() else JSONObject(response)
        } finally {
            connection.disconnect()
        }
    }

    private fun writeBody(connection: HttpURLConnection, body: JSONObject) {
        val encoded = body.toString().toByteArray(Charsets.UTF_8)
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        connection.setFixedLengthStreamingMode(encoded.size)
        connection.outputStream.use { it.write(encoded) }
    }

    class ApiException(val status: Int, message: String) : Exception(message)

    companion object {
        const val WAIT_TIMEOUT_SECONDS = 25
        const val WAIT_READ_TIMEOUT_MS = (WAIT_TIMEOUT_SECONDS + 10) * 1_000
        const val DEFAULT_CONNECT_TIMEOUT_MS = 15_000
        const val DEFAULT_READ_TIMEOUT_MS = 15_000
        const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
        const val MAX_ERROR_RESPONSE_BYTES = 64 * 1024
        const val MAX_ERROR_MESSAGE_CHARS = 512
        const val MAX_ACK_BATCH = 500

        internal fun readBoundedUtf8(
            stream: InputStream?,
            maxBytes: Int = MAX_RESPONSE_BYTES,
            locale: Locale = Locale.ENGLISH,
        ): String {
            if (stream == null) return ""
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8_192)
            stream.use { input ->
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) {
                        throw IOException(responseTooLargeMessage(locale))
                    }
                    output.write(buffer, 0, read)
                }
            }
            return output.toString(Charsets.UTF_8.name())
        }

        private fun readBoundedErrorUtf8(stream: InputStream?, maxBytes: Int): String {
            if (stream == null) return ""
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(4_096)
            stream.use { input ->
                var remaining = maxBytes
                while (remaining > 0) {
                    val read = input.read(buffer, 0, minOf(buffer.size, remaining))
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    remaining -= read
                }
            }
            return output.toString(Charsets.UTF_8.name())
        }

        internal fun sanitizeErrorMessage(raw: String): String {
            val cleaned = raw
                .replace('\r', ' ')
                .replace('\n', ' ')
                .trim()
            return if (cleaned.length <= MAX_ERROR_MESSAGE_CHARS) {
                cleaned
            } else {
                cleaned.take(MAX_ERROR_MESSAGE_CHARS - 1) + "…"
            }
        }

        private fun responseTooLargeMessage(locale: Locale): String = when (locale.appLocaleBucket()) {
            AppLocaleBucket.ZH -> "服务器响应超过 2 MiB 安全上限"
            AppLocaleBucket.RU -> "Ответ сервера превышает лимит 2 МиБ"
            AppLocaleBucket.EN -> "Server response exceeds 2 MiB safety limit"
        }

        /**
         * Validates a server address. Plain HTTP is accepted only where the network security
         * config permits cleartext (debug builds allow loopback for the dev server); anywhere
         * else the request would fail at connect time, so it is rejected here with a clear reason.
         */
        fun normalizeServer(
            raw: String,
            cleartextPermitted: (String) -> Boolean = { NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted(it) },
            locale: Locale = Locale.ENGLISH,
        ): String {
            val bucket = locale.appLocaleBucket()
            val server = raw.trim().trimEnd('/')
            val uri = try {
                URI.create(server).also {
                    require(it.scheme.equals("https", true) || it.scheme.equals("http", true))
                    require(it.host != null && it.rawUserInfo == null && it.rawQuery == null && it.rawFragment == null)
                }
            } catch (error: IllegalArgumentException) {
                val msg = when (bucket) {
                    AppLocaleBucket.ZH -> "服务器地址必须是完整的 HTTP(S) 地址"
                    AppLocaleBucket.RU -> "Адрес сервера должен быть полным HTTP(S) URL"
                    AppLocaleBucket.EN -> "Server URL must be a complete HTTP(S) URL"
                }
                throw IllegalArgumentException(msg, error)
            }
            require(!uri.scheme.equals("http", true) || cleartextPermitted(uri.host)) {
                when (bucket) {
                    AppLocaleBucket.ZH -> "这个地址使用未加密的 HTTP。为保护注册码和密码，请使用 HTTPS 地址。"
                    AppLocaleBucket.RU -> "Используется незашифрованный HTTP. Укажите адрес HTTPS для защиты кода и пароля."
                    AppLocaleBucket.EN -> "This URL uses unencrypted HTTP. Use HTTPS to protect enrollment codes and passwords."
                }
            }
            return server
        }

        fun forConfig(context: Context, config: SyncConfig): SyncApi {
            val locale = context.activeLocale()
            val validatedServer = normalizeServer(config.server, locale = locale)
            return SyncApi(
                server = validatedServer,
                token = config.token(),
                versionName = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty(),
                locale = locale,
            )
        }

        fun forConnect(context: Context, server: String): SyncApi {
            val locale = context.activeLocale()
            val validatedServer = normalizeServer(server, locale = locale)
            return SyncApi(
                server = validatedServer,
                token = "",
                versionName = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty(),
                locale = locale,
            )
        }
    }
}
