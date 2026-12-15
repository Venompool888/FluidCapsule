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

    /** Short SHA-256 Safety Number derived from this device's E2EE identity public key. */
    val safetyNumber: String get() = SyncCrypto.safetyNumber(publicKey)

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
internal data class PullOutcome(val published: Int, val unacknowledged: Int)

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

internal sealed interface MessageDecryptOutcome {
    data class Decrypted(val source: SyncDevice, val payload: JSONObject) : MessageDecryptOutcome
    /** Message was malformed/corrupt from an authorized, TOFU-verified peer; safe to skip & ack. */
    data object PoisonedAck : MessageDecryptOutcome
    /** Missing source, unauthorized route, or TOFU key mismatch; must NOT be acked or marked processed. */
    data object HoldUnacked : MessageDecryptOutcome
}

object SyncEngine {
    private const val PAGE_SIZE = 100
    private const val MAX_PULL_PAGES = 50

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
            val latest = fetchDeviceState(config, api, locale)
            val receiveFrom = updateReceiveFrom(latest)
            val json = api.put(
                "/api/v1/sync-routes",
                JSONObject()
                    .put("pushTo", JSONArray())
                    .put("receiveFrom", JSONArray(receiveFrom.toList())),
            )
            val updated = cacheDeviceState(config, json, locale)
            // Pin TOFU keys on first explicit route enable without overwriting existing pins.
            val devicesById = updated.devices.associateBy { it.id }
            for (peerId in updated.receiveFrom) {
                val device = devicesById[peerId]
                if (device != null && device.canSend && device.publicKey.isNotBlank() && config.pinnedKey(peerId) == null) {
                    config.pinKey(peerId, device.publicKey)
                }
            }
            SyncRealtimeService.update(context)
            updated
        }
    }

    /**
     * Explicitly trusts a peer's new public key after the user verifies its Safety Number,
     * clearing any prior key-mismatch alert.
     */
    fun trustPeerKey(context: Context, deviceId: String, publicKey: String) {
        val config = SyncConfig(context)
        config.pinKey(deviceId, publicKey)
        config.clearLastError()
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

    fun pull(context: Context): Int = pullWithOutcome(context).published

    internal fun pullWithOutcome(context: Context): PullOutcome {
        val config = SyncConfig(context)
        val locale = context.activeLocale()
        return try {
            runSyncAttempt(config::recordError) { reportMessageError ->
                pullMessages(
                    context = context,
                    config = config,
                    api = connectedApi(context, config),
                    locale = locale,
                    reportMessageError = reportMessageError,
                    reportSkipped = skipReporter({ config.recordSkipped(it) }, reportMessageError),
                )
            }.also { outcome ->
                Log.d(SYNC_LOG_TAG, "pull success published=${outcome.published} unacked=${outcome.unacknowledged}")
            }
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
        reportSkipped: (String) -> Unit,
    ): PullOutcome {
        val state = fetchDeviceState(config, api, locale)
        val processed = config.processedIds()
        return SyncCrypto.openSession().use { session ->
            processPullPages(
                state = state,
                currentDeviceId = config.deviceId,
                pinStore = config,
                processed = processed,
                locale = locale,
                fetchPage = { after -> api.get("/api/v1/messages?after=$after") },
                decryptEnvelope = { eventId, deviceId, pinnedSourceKey, envelope ->
                    session.decrypt(EnvelopeContext(eventId, deviceId, pinnedSourceKey), envelope, locale)
                },
                publishPayload = { eventId, source, payload ->
                    SyncedSmsPublisher.publish(context, eventId, source.name, payload)
                },
                persistProcessedBatch = { ids, newlyProcessed ->
                    config.rememberProcessedBatch(ids, newlyProcessed)
                },
                acknowledgeBatch = { deliveryIds ->
                    api.acknowledgeDeliveries(deliveryIds)
                },
                reportMessageError = reportMessageError,
                reportSkipped = reportSkipped,
            )
        }
    }

    /**
     * Pure-JVM testable pull pagination, route authorization, TOFU verification, decryption,
     * deduplication, and batch acknowledgement pipeline.
     */
    internal fun processPullPages(
        state: SyncDeviceState,
        currentDeviceId: String,
        pinStore: PeerKeyPinStore,
        processed: LinkedHashSet<String>,
        locale: Locale,
        fetchPage: (after: Long) -> JSONObject,
        decryptEnvelope: (eventId: String, deviceId: String, pinnedSourceKey: String, envelope: JSONObject) -> JSONObject,
        publishPayload: (eventId: String, source: SyncDevice, payload: JSONObject) -> Boolean,
        persistProcessedBatch: (LinkedHashSet<String>, List<String>) -> Unit,
        acknowledgeBatch: (List<Long>) -> Unit,
        reportMessageError: (String) -> Unit,
        reportSkipped: (String) -> Unit,
    ): PullOutcome {
        val bucket = locale.appLocaleBucket()
        val sources = state.devices.associateBy { it.id }
        var published = 0
        var unacknowledged = 0
        var after = 0L

        for (pageIndex in 0 until MAX_PULL_PAGES) {
            val page = fetchPage(after)
            val messages = page.optJSONArray("messages") ?: break
            if (messages.length() == 0) break

            var maxDeliveryIdInPage = after
            val newlyProcessed = mutableListOf<String>()
            val toAck = mutableListOf<Long>()

            for (index in 0 until messages.length()) {
                val message = messages.getJSONObject(index)
                val deliveryId = message.getLong("deliveryId")
                if (deliveryId > maxDeliveryIdInPage) maxDeliveryIdInPage = deliveryId
                val eventId = message.getString("eventId")

                if (eventId in processed) {
                    toAck.add(deliveryId)
                    continue
                }

                when (val outcome = authorizeAndDecryptMessage(
                    state = state,
                    sources = sources,
                    currentDeviceId = currentDeviceId,
                    pinStore = pinStore,
                    message = message,
                    locale = locale,
                    decryptEnvelope = decryptEnvelope,
                    reportMessageError = reportMessageError,
                    reportSkipped = reportSkipped,
                )) {
                    is MessageDecryptOutcome.Decrypted -> {
                        try {
                            if (publishPayload(eventId, outcome.source, outcome.payload)) published++
                        } catch (error: JSONException) {
                            // org.json error messages quote the input, which is SMS text.
                            reportSkipped(
                                when (bucket) {
                                    AppLocaleBucket.ZH -> "消息 $eventId 内容无效：格式错误"
                                    AppLocaleBucket.RU -> "Сообщение $eventId повреждено: неверный формат"
                                    AppLocaleBucket.EN -> "Message $eventId invalid: malformed JSON"
                                },
                            )
                        } catch (error: IllegalArgumentException) {
                            reportSkipped(
                                when (bucket) {
                                    AppLocaleBucket.ZH -> "消息 $eventId 内容无效：${error.message}"
                                    AppLocaleBucket.RU -> "Сообщение $eventId некорректно: ${error.message}"
                                    AppLocaleBucket.EN -> "Message $eventId invalid: ${error.message}"
                                },
                            )
                        }
                        newlyProcessed.add(eventId)
                        toAck.add(deliveryId)
                    }
                    MessageDecryptOutcome.PoisonedAck -> {
                        newlyProcessed.add(eventId)
                        toAck.add(deliveryId)
                    }
                    MessageDecryptOutcome.HoldUnacked -> {
                        // Do NOT mark processed and do NOT auto-ack missing-source, unauthorized,
                        // or TOFU key-mismatch messages.
                        unacknowledged++
                    }
                }
            }

            if (newlyProcessed.isNotEmpty()) {
                persistProcessedBatch(processed, newlyProcessed)
            }
            if (toAck.isNotEmpty()) {
                acknowledgeBatch(toAck)
            }

            val nextCursor = page.optLong("nextCursor", maxDeliveryIdInPage).coerceAtLeast(maxDeliveryIdInPage)
            if (nextCursor <= after || messages.length() < PAGE_SIZE) break
            after = nextCursor
        }
        return PullOutcome(published = published, unacknowledged = unacknowledged)
    }

    private fun authorizeAndDecryptMessage(
        state: SyncDeviceState,
        sources: Map<String, SyncDevice>,
        currentDeviceId: String,
        pinStore: PeerKeyPinStore,
        message: JSONObject,
        locale: Locale,
        decryptEnvelope: (eventId: String, deviceId: String, pinnedSourceKey: String, envelope: JSONObject) -> JSONObject,
        reportMessageError: (String) -> Unit,
        reportSkipped: (String) -> Unit,
    ): MessageDecryptOutcome {
        val bucket = locale.appLocaleBucket()
        val eventId = message.optString("eventId")
        val sourceDeviceId = message.optString("sourceDeviceId")
        val source = sources[sourceDeviceId]

        if (source == null || source.publicKey.isBlank()) {
            reportMessageError(
                when (bucket) {
                    AppLocaleBucket.ZH -> "消息 $eventId 暂未解密：找不到发送设备的公钥"
                    AppLocaleBucket.RU -> "Сообщение $eventId не расшифровано: открытый ключ отправителя не найден"
                    AppLocaleBucket.EN -> "Held $eventId: sender device public key not found"
                },
            )
            return MessageDecryptOutcome.HoldUnacked
        }

        if (sourceDeviceId !in state.receiveFrom || !source.canSend) {
            reportMessageError(
                when (bucket) {
                    AppLocaleBucket.ZH -> "已拒绝来自未授权设备「${source.name}」的消息 $eventId"
                    AppLocaleBucket.RU -> "Отклонено сообщение $eventId от неавторизованного устройства «${source.name}»"
                    AppLocaleBucket.EN -> "Rejected message $eventId from unauthorized device ${source.name}"
                },
            )
            return MessageDecryptOutcome.HoldUnacked
        }

        val pinnedKey = try {
            PeerKeyTofu.verifyOrPin(
                store = pinStore,
                deviceId = source.id,
                deviceName = source.name,
                currentPublicKey = source.publicKey,
                locale = locale,
            )
        } catch (error: PeerKeyMismatchException) {
            reportMessageError(error.message ?: error.javaClass.simpleName)
            return MessageDecryptOutcome.HoldUnacked
        } catch (error: SecurityException) {
            reportMessageError(error.message ?: error.javaClass.simpleName)
            return MessageDecryptOutcome.HoldUnacked
        }

        return try {
            val payload = decryptEnvelope(
                eventId,
                currentDeviceId,
                pinnedKey,
                message.getJSONObject("envelope"),
            )
            MessageDecryptOutcome.Decrypted(source, payload)
        } catch (error: Exception) {
            // A local keystore hiccup is retried; it says nothing about the envelope.
            if (isTransientDecryptFailure(error)) throw error
            // A sender-key mismatch between envelope header and pinned key must NOT be auto-acked.
            if (error is SecurityException) {
                reportMessageError(
                    when (bucket) {
                        AppLocaleBucket.ZH -> "安全警告：消息 $eventId 的发送方公钥校验失败（${decryptFailureReason(error, locale)}）"
                        AppLocaleBucket.RU -> "Предупреждение безопасности: проверка ключа отправителя для $eventId не пройдена (${decryptFailureReason(error, locale)})"
                        AppLocaleBucket.EN -> "Security alert: sender key verification failed for $eventId (${decryptFailureReason(error, locale)})"
                    },
                )
                return MessageDecryptOutcome.HoldUnacked
            }
            // A poisoned envelope from a verified sender must not block the queue.
            val reason = decryptFailureReason(error, locale)
            reportSkipped(
                when (bucket) {
                    AppLocaleBucket.ZH -> "消息 $eventId 解密失败：$reason"
                    AppLocaleBucket.RU -> "Не удалось расшифровать $eventId: $reason"
                    AppLocaleBucket.EN -> "Failed to decrypt $eventId: $reason"
                },
            )
            MessageDecryptOutcome.PoisonedAck
        }
    }

    fun disconnect(context: Context) {
        val config = SyncConfig(context)
        runSyncAttempt(config::recordError) {
            if (config.hasStoredConnection) {
                runCatching {
                    val api = SyncApi.forConfig(context, config)
                    api.post("/api/v1/devices/self/revoke", JSONObject())
                }.onFailure { error ->
                    Log.w(SYNC_LOG_TAG, "best-effort self revoke failed type=${error.javaClass.simpleName}")
                }
            }
            config.clear()
            SyncCrypto.deleteKeyPair()
            context.stopService(Intent(context, SyncRealtimeService::class.java))
        }
    }

    fun status(context: Context): JSONObject {
        val config = SyncConfig(context)
        val locale = context.activeLocale()
        val state = config.cachedState.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { parseState(JSONObject(raw), locale) }.getOrNull()
        }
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
        return SyncDeviceState(
            json.getString("currentDeviceId"),
            json.optString("account"),
            (0 until devices.length()).map { index ->
                devices.getJSONObject(index).let {
                    SyncDevice(
                        it.getString("id"),
                        it.optString("name", unnamed),
                        it.optString("platform"),
                        it.optString("publicKey"),
                        it.optLong("lastSeenAt"),
                    )
                }
            },
            (0 until receiveFrom.length()).mapTo(linkedSetOf()) { receiveFrom.getString(it) },
        )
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
