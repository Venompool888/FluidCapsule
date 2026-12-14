package io.github.venompool888.fluidcapsule.sync

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import io.github.venompool888.fluidcapsule.settings.AppLocaleBucket
import io.github.venompool888.fluidcapsule.settings.activeLocale
import io.github.venompool888.fluidcapsule.settings.appLocaleBucket
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.Executors

/** FluidCapsule's own platform. The server never routes SMS from it, because it only receives. */
const val RECEIVE_ONLY_PLATFORM = "fluidcapsule-android"

data class SyncDevice(val id: String, val name: String, val platform: String, val publicKey: String, val lastSeenAt: Long) {
    /** Whether this device can send SMS here; receive-only devices are dropped from routes by the server. */
    val canSend: Boolean get() = platform != RECEIVE_ONLY_PLATFORM

    /** A readable platform, e.g. "Capsule SMS · Android 17" for Capsule SMS's "android-17". */
    val platformLabel: String
        get() = platformLabel(Locale.ENGLISH)

    fun platformLabel(locale: Locale = Locale.ENGLISH): String {
        val bucket = locale.appLocaleBucket()
        val prefix = when (bucket) {
            AppLocaleBucket.ZH -> "胶囊短信 · Android"
            AppLocaleBucket.RU, AppLocaleBucket.EN -> "Capsule SMS · Android"
        }
        return when {
            platform.isBlank() -> when (bucket) {
                AppLocaleBucket.ZH -> "未知平台"
                AppLocaleBucket.RU -> "Неизвестная платформа"
                AppLocaleBucket.EN -> "Unknown platform"
            }
            platform.startsWith("android-") -> platform.removePrefix("android-").trim()
                .let { if (it.isEmpty()) prefix else "$prefix $it" }
            else -> platform
        }
    }
}
data class SyncDeviceState(val currentDeviceId: String, val account: String, val devices: List<SyncDevice>, val receiveFrom: Set<String>)
data class SyncCredentials(val server: String, val code: String = "", val username: String = "", val password: String = "")

internal fun <T> runSyncAttempt(
    recordError: (String?) -> Unit, clearErrorOnSuccess: Boolean = true, work: ((String) -> Unit) -> T,
): T {
    var messageError: String? = null
    val attemptResult = try {
        work { message ->
            messageError = message
            recordError(message)
        }
    } catch (error: Exception) {
        recordError(error.message ?: error.javaClass.simpleName)
        throw error
    }
    if (messageError != null || clearErrorOnSuccess) recordError(messageError)
    return attemptResult
}

/** The server no longer accepts this device's token (revoked, or the account was disabled). */
internal fun isRevokedToken(error: Throwable): Boolean {
    val cause = (error as? java.util.concurrent.ExecutionException)?.cause ?: error
    return cause is SyncApi.ApiException && (cause.status == 401 || cause.status == 403)
}

/** Local AndroidKeyStore or I/O trouble, as opposed to a bad envelope. */
internal fun isTransientDecryptFailure(error: Throwable): Boolean =
    error is java.security.KeyStoreException || error is java.security.UnrecoverableKeyException ||
        error is java.security.ProviderException || error is java.io.IOException

/** org.json error messages quote the input, which after decryption is SMS text. */
internal fun decryptFailureReason(
    error: Throwable,
    locale: Locale = Locale.ENGLISH,
): String = if (error is JSONException) {
    when (locale.appLocaleBucket()) {
        AppLocaleBucket.ZH -> "内容格式无效"
        AppLocaleBucket.RU -> "Неверный формат содержимого"
        AppLocaleBucket.EN -> "Invalid content format"
    }
} else {
    error.message ?: error.javaClass.simpleName
}

/** Reports a skipped message both to the current attempt and to the persistent skip record. */
internal fun skipReporter(recordSkipped: (String) -> Unit, reportMessageError: (String) -> Unit): (String) -> Unit =
    { message -> recordSkipped(message); reportMessageError(message) }

object SyncEngine {
    // UI, CLI and service pulls share one queue; the blocking long-poll has its own service thread.
    val executor = Executors.newSingleThreadExecutor()

    fun connect(context: Context, credentials: SyncCredentials): SyncDeviceState {
        val config = SyncConfig(context)
        val locale = context.activeLocale()
        val bucket = locale.appLocaleBucket()
        return runSyncAttempt(config::recordError) {
            check(!config.isConnected) {
                when (bucket) {
                    AppLocaleBucket.ZH -> "请先断开当前连接"
                    AppLocaleBucket.RU -> "Сначала отключите текущее соединение"
                    AppLocaleBucket.EN -> "Disconnect the active connection first"
                }
            }
            val server = SyncApi.normalizeServer(credentials.server, locale = locale)
            val body = JSONObject().put("deviceName", "FluidCapsule · ${Build.MODEL}")
                .put("platform", RECEIVE_ONLY_PLATFORM).put("publicKey", SyncCrypto.publicKeyBase64())
            if (credentials.code.isNotBlank()) {
                body.put("enrollmentCode", credentials.code.trim().uppercase(Locale.ROOT))
            } else {
                require(credentials.username.isNotBlank() && credentials.password.isNotEmpty()) {
                    when (bucket) {
                        AppLocaleBucket.ZH -> "请输入账号和密码"
                        AppLocaleBucket.RU -> "Введите логин и пароль"
                        AppLocaleBucket.EN -> "Enter username and password"
                    }
                }
                body.put("username", credentials.username.trim()).put("password", credentials.password)
            }
            val response = SyncApi.forConnect(context, server).post("/api/v1/connect", body)
            require(response.getString("deviceId").isNotBlank() && response.getString("deviceToken").isNotBlank()) {
                when (bucket) {
                    AppLocaleBucket.ZH -> "服务器返回的设备凭据为空"
                    AppLocaleBucket.RU -> "Сервер вернул пустые учётные данные устройства"
                    AppLocaleBucket.EN -> "Server returned empty device credentials"
                }
            }
            config.storeConnection(server, response)
            SyncRealtimeService.update(context)
            fetchDeviceState(config, connectedApi(context, config), locale)
        }
    }

    fun getDeviceState(context: Context): SyncDeviceState {
        val config = SyncConfig(context)
        val locale = context.activeLocale()
        return runSyncAttempt(config::recordError, clearErrorOnSuccess = false) {
            SyncRealtimeService.update(context)
            fetchDeviceState(config, connectedApi(context, config), locale)
        }
    }

    fun saveRoutes(context: Context, updateReceiveFrom: (SyncDeviceState) -> Set<String>): SyncDeviceState {
        val config = SyncConfig(context)
        val locale = context.activeLocale()
        return runSyncAttempt(config::recordError, clearErrorOnSuccess = false) {
            val api = connectedApi(context, config)
            val receiveFrom = updateReceiveFrom(fetchDeviceState(config, api, locale))
            val json = api.put("/api/v1/sync-routes", JSONObject()
                .put("pushTo", JSONArray()).put("receiveFrom", JSONArray(receiveFrom.toList())))
            cacheDeviceState(config, json, locale).also { SyncRealtimeService.update(context) }
        }
    }

    private fun fetchDeviceState(
        config: SyncConfig,
        api: SyncApi,
        locale: Locale = Locale.ENGLISH,
    ): SyncDeviceState = cacheDeviceState(config, api.get("/api/v1/devices"), locale)

    private fun cacheDeviceState(
        config: SyncConfig,
        json: JSONObject,
        locale: Locale = Locale.ENGLISH,
    ): SyncDeviceState {
        val state = parseState(json, locale)
        require(state.currentDeviceId == config.deviceId) {
            when (locale.appLocaleBucket()) {
                AppLocaleBucket.ZH -> "服务器返回的设备身份不一致"
                AppLocaleBucket.RU -> "Сервер вернул несовпадающий ID устройства"
                AppLocaleBucket.EN -> "Server returned mismatched device ID"
            }
        }
        config.storeState(json, state)
        return state
    }

    fun pull(context: Context): Int {
        val config = SyncConfig(context)
        val locale = context.activeLocale()
        return try {
            runSyncAttempt(config::recordError) { reportMessageError ->
                pullMessages(context, config, connectedApi(context, config), locale,
                    skipReporter({ config.recordSkipped(it) }, reportMessageError))
            }.also { Log.d(SYNC_LOG_TAG, "pull success published=$it") }
        } catch (error: Exception) {
            Log.w(SYNC_LOG_TAG, "pull failure type=${error.javaClass.simpleName}")
            SyncRealtimeService.onPullFailure()
            throw error
        }
    }

    private fun pullMessages(
        context: Context,
        config: SyncConfig,
        api: SyncApi,
        locale: Locale,
        reportMessageError: (String) -> Unit,
    ): Int {
        val bucket = locale.appLocaleBucket()
        val state = fetchDeviceState(config, api, locale)
        val messages = api.get("/api/v1/messages?after=0").optJSONArray("messages") ?: return 0
        val sources = state.devices.associateBy { it.id }
        val processed = config.processedIds()
        var published = 0
        for (index in 0 until messages.length()) {
            val message = messages.getJSONObject(index)
            val deliveryId = message.getLong("deliveryId")
            val eventId = message.getString("eventId")
            if (eventId !in processed) {
                val payload = decryptMessage(config, sources, message, locale, reportMessageError)
                if (payload != null) {
                    val source = sources.getValue(message.getString("sourceDeviceId"))
                    try {
                        if (SyncedSmsPublisher.publish(context, eventId, source.name, payload)) published++
                    } catch (error: JSONException) {
                        // org.json error messages quote the input, which is SMS text.
                        reportMessageError(
                            when (bucket) {
                                AppLocaleBucket.ZH -> "消息 $eventId 内容无效：格式错误"
                                AppLocaleBucket.RU -> "Сообщение $eventId повреждено: неверный формат"
                                AppLocaleBucket.EN -> "Message $eventId invalid: malformed JSON"
                            },
                        )
                    } catch (error: IllegalArgumentException) {
                        reportMessageError(
                            when (bucket) {
                                AppLocaleBucket.ZH -> "消息 $eventId 内容无效：${error.message}"
                                AppLocaleBucket.RU -> "Сообщение $eventId некорректно: ${error.message}"
                                AppLocaleBucket.EN -> "Message $eventId invalid: ${error.message}"
                            },
                        )
                    }
                }
                config.rememberProcessed(processed, eventId)
            }
            acknowledge(api, deliveryId)
        }
        return published
    }

    private fun decryptMessage(
        config: SyncConfig,
        sources: Map<String, SyncDevice>,
        message: JSONObject,
        locale: Locale,
        reportMessageError: (String) -> Unit,
    ): JSONObject? {
        val bucket = locale.appLocaleBucket()
        return try {
            val source = sources[message.getString("sourceDeviceId")]
            if (source == null || source.publicKey.isBlank()) {
                throw SecurityException(
                    when (bucket) {
                        AppLocaleBucket.ZH -> "找不到发送设备的公钥"
                        AppLocaleBucket.RU -> "Открытый ключ отправителя не найден"
                        AppLocaleBucket.EN -> "Sender device public key not found"
                    },
                )
            }
            SyncCrypto.decrypt(
                message.getString("eventId"),
                config.deviceId,
                source.publicKey,
                message.getJSONObject("envelope"),
                locale,
            )
        } catch (error: Exception) {
            // A local keystore hiccup is retried; it says nothing about the envelope.
            if (isTransientDecryptFailure(error)) throw error
            // A poisoned envelope must not block the queue. Keep its diagnostic after acknowledging it.
            val reason = decryptFailureReason(error, locale)
            val eventId = message.optString("eventId")
            reportMessageError(
                when (bucket) {
                    AppLocaleBucket.ZH -> "消息 $eventId 解密失败：$reason"
                    AppLocaleBucket.RU -> "Не удалось расшифровать $eventId: $reason"
                    AppLocaleBucket.EN -> "Failed to decrypt $eventId: $reason"
                },
            )
            null
        }
    }

    private fun acknowledge(api: SyncApi, deliveryId: Long) {
        try {
            api.post("/api/v1/messages/$deliveryId/ack", JSONObject())
        } catch (error: SyncApi.ApiException) {
            // The previous ack may have reached the server even if its response was lost.
            if (error.status != 404) throw error
        }
    }

    fun disconnect(context: Context) {
        val config = SyncConfig(context)
        runSyncAttempt(config::recordError) {
            config.clear()
            context.stopService(Intent(context, SyncRealtimeService::class.java))
        }
    }

    fun status(context: Context): JSONObject {
        val config = SyncConfig(context)
        val locale = context.activeLocale()
        val state = config.cachedState.takeIf { it.isNotBlank() }?.let { parseState(JSONObject(it), locale) }
        val receiveFrom = state?.receiveFrom ?: config.receiveFrom
        val names = receiveFrom.map { id -> state?.devices?.find { it.id == id }?.name ?: id }
        val connected = config.isConnected
        return JSONObject().put("connected", connected).put("account", config.account)
            .put("server", config.server).put("deviceId", config.deviceId)
            .put("receiveFrom", JSONArray(names)).put("receiveFromIds", JSONArray(receiveFrom.toList()))
            .put("realtimeConnected", connected && SyncRealtimeService.connected).put("lastError", config.lastError)
            .put("lastSkipped", config.lastSkipped).put("lastSkippedAt", config.lastSkippedAt)
    }

    fun parseState(json: JSONObject, locale: Locale = Locale.ENGLISH): SyncDeviceState {
        val unnamed = when (locale.appLocaleBucket()) {
            AppLocaleBucket.ZH -> "未命名设备"
            AppLocaleBucket.RU -> "Без названия"
            AppLocaleBucket.EN -> "Unnamed Device"
        }
        val devices = json.getJSONArray("devices")
        val receiveFrom = json.optJSONArray("receiveFrom") ?: JSONArray()
        return SyncDeviceState(json.getString("currentDeviceId"), json.optString("account"),
            (0 until devices.length()).map { index -> devices.getJSONObject(index).let {
                SyncDevice(it.getString("id"), it.optString("name", unnamed), it.optString("platform"),
                    it.optString("publicKey"), it.optLong("lastSeenAt"))
            } }, (0 until receiveFrom.length()).mapTo(linkedSetOf()) { receiveFrom.getString(it) })
    }

    private fun connectedApi(context: Context, config: SyncConfig): SyncApi {
        check(config.isConnected) {
            when (context.activeLocale().appLocaleBucket()) {
                AppLocaleBucket.ZH -> "尚未连接短信云同步"
                AppLocaleBucket.RU -> "Облачная синхронизация SMS не подключена"
                AppLocaleBucket.EN -> "Cloud SMS Sync is not connected"
            }
        }
        return SyncApi.forConfig(context, config)
    }
}
