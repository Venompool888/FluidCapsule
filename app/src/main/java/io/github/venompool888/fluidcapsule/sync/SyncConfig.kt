package io.github.venompool888.fluidcapsule.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import io.github.venompool888.fluidcapsule.settings.AppLocaleBucket
import io.github.venompool888.fluidcapsule.settings.activeLocale
import io.github.venompool888.fluidcapsule.settings.appLocaleBucket
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Raised when a previously trusted peer's E2EE public key changes unexpectedly.
 * Decryption must fail closed and the message must not be acknowledged until verified.
 */
class PeerKeyMismatchException(
    val deviceId: String,
    val deviceName: String,
    val expectedFingerprint: String,
    val actualFingerprint: String,
    message: String,
) : SecurityException(message)

/** Pure storage seam for TOFU peer public-key pinning so policy logic is JVM-testable. */
interface PeerKeyPinStore {
    fun pinnedKey(deviceId: String): String?
    fun pinKey(deviceId: String, publicKey: String)
    fun clearPinnedKey(deviceId: String)
}

object PeerKeyTofu {
    /**
     * Verifies [currentPublicKey] against the stored pin for [deviceId].
     * On first trust (no existing pin), pins [currentPublicKey] atomically.
     * On mismatch, throws [PeerKeyMismatchException] without altering the existing pin.
     */
    fun verifyOrPin(
        store: PeerKeyPinStore,
        deviceId: String,
        deviceName: String,
        currentPublicKey: String,
        locale: Locale = Locale.ENGLISH,
    ): String {
        val bucket = locale.appLocaleBucket()
        val normalized = currentPublicKey.trim()
        if (normalized.isEmpty()) {
            throw SecurityException(
                when (bucket) {
                    AppLocaleBucket.ZH -> "找不到发送设备的公钥"
                    AppLocaleBucket.RU -> "Открытый ключ отправителя не найден"
                    AppLocaleBucket.EN -> "Sender device public key not found"
                },
            )
        }
        val pinned = store.pinnedKey(deviceId)?.trim()?.takeIf { it.isNotEmpty() }
        if (pinned == null) {
            store.pinKey(deviceId, normalized)
            return normalized
        }
        if (!MessageDigest.isEqual(pinned.toByteArray(Charsets.UTF_8), normalized.toByteArray(Charsets.UTF_8))) {
            val expectedFp = SyncCrypto.safetyNumber(pinned)
            val actualFp = SyncCrypto.safetyNumber(normalized)
            val label = deviceName.ifBlank { deviceId }
            val message = when (bucket) {
                AppLocaleBucket.ZH ->
                    "安全警告：设备「$label」的加密公钥已变更（原指纹 $expectedFp，当前 $actualFp），已拒绝解密。请核对安全码后再手动重新信任。"
                AppLocaleBucket.RU ->
                    "Предупреждение безопасности: ключ устройства «$label» изменился (ожидался $expectedFp, получен $actualFp). Расшифровка заблокирована до проверки."
                AppLocaleBucket.EN ->
                    "Security alert: $label's encryption key changed (expected $expectedFp, received $actualFp). Decryption blocked until you verify and trust the new key."
            }
            throw PeerKeyMismatchException(deviceId, label, expectedFp, actualFp, message)
        }
        return pinned
    }
}

class SyncConfig(context: Context) : PeerKeyPinStore {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val server: String get() = prefs.getString("server", "").orEmpty()
    val deviceId: String get() = prefs.getString("device_id", "").orEmpty()
    val account: String get() = prefs.getString("account", "").orEmpty()
    val lastError: String get() = prefs.getString("last_error", "").orEmpty()
    // Skipped messages are acknowledged and gone from the server, so keep the latest diagnostic
    // until disconnect instead of letting the next clean pull erase it like lastError.
    val lastSkipped: String get() = prefs.getString("last_skipped", "").orEmpty()
    val lastSkippedAt: Long get() = prefs.getLong("last_skipped_at", 0L)
    val receiveFrom: Set<String> get() = prefs.getStringSet("receive_from", emptySet()).orEmpty().toSet()
    val cachedState: String get() = prefs.getString("state", "").orEmpty()

    /**
     * Non-cryptographic connection check safe for UI/main-thread reads without invoking
     * hardware AndroidKeyStore decryption.
     */
    val hasStoredConnection: Boolean
        get() = server.isNotBlank() &&
            deviceId.isNotBlank() &&
            prefs.getString("token_ciphertext", "").orEmpty().isNotBlank() &&
            prefs.getString("token_iv", "").orEmpty().isNotBlank() &&
            !prefs.getBoolean("token_unreadable", false)

    val isConnected: Boolean get() = hasStoredConnection

    // An unreadable token means disconnected; expose the key/storage failure in sync-status.
    fun token(): String {
        val currentServer = server
        val currentDeviceId = deviceId
        val ciphertext = prefs.getString("token_ciphertext", "").orEmpty()
        val ivEncoded = prefs.getString("token_iv", "").orEmpty()
        if (currentServer.isBlank() || currentDeviceId.isBlank() || ciphertext.isBlank() || ivEncoded.isBlank()) {
            return ""
        }
        if (prefs.getBoolean("token_unreadable", false)) return ""

        synchronized(tokenLock) {
            val cached = cachedToken
            if (cached != null &&
                cached.server == currentServer &&
                cached.deviceId == currentDeviceId &&
                cached.ciphertext == ciphertext
            ) {
                return cached.plaintext
            }
            val aadVersion = prefs.getInt("token_aad_version", 0)
            return try {
                val plaintext = Cipher.getInstance("AES/GCM/NoPadding").run {
                    init(
                        Cipher.DECRYPT_MODE,
                        tokenKey(),
                        GCMParameterSpec(128, Base64.getDecoder().decode(ivEncoded)),
                    )
                    if (aadVersion >= TOKEN_AAD_VERSION) {
                        updateAAD(tokenAad(currentServer, currentDeviceId))
                    }
                    String(doFinal(Base64.getDecoder().decode(ciphertext)), Charsets.UTF_8)
                }
                if (aadVersion < TOKEN_AAD_VERSION) {
                    // Transparently upgrade legacy tokens to bind server + deviceId as AAD.
                    runCatching { upgradeTokenWithAad(currentServer, currentDeviceId, plaintext) }
                } else {
                    cachedToken = CachedToken(currentServer, currentDeviceId, ciphertext, plaintext)
                }
                plaintext
            } catch (error: Exception) {
                cachedToken = null
                val message = when (appContext.activeLocale().appLocaleBucket()) {
                    AppLocaleBucket.ZH -> "无法读取设备令牌：${error.javaClass.simpleName}，请重新连接"
                    AppLocaleBucket.RU -> "Не удалось прочитать токен устройства (${error.javaClass.simpleName}); переподключитесь"
                    AppLocaleBucket.EN -> "Unable to read device token (${error.javaClass.simpleName}); please reconnect"
                }
                prefs.edit().putBoolean("token_unreadable", true).putString("last_error", message).apply()
                notifyChanged()
                ""
            }
        }
    }

    fun storeConnection(server: String, response: JSONObject) {
        val newDeviceId = response.getString("deviceId")
        val rawToken = response.getString("deviceToken")
        val (ivEncoded, ciphertextEncoded) = encryptToken(server, newDeviceId, rawToken)
        synchronized(connectionLock) {
            synchronized(tokenLock) {
                check(
                    prefs.edit().clear()
                        .putString("server", server)
                        .putString("device_id", newDeviceId)
                        .putString("account", response.optString("account"))
                        .putString("token_iv", ivEncoded)
                        .putString("token_ciphertext", ciphertextEncoded)
                        .putInt("token_aad_version", TOKEN_AAD_VERSION)
                        .putBoolean("has_stored_connection", true)
                        .putBoolean("token_unreadable", false)
                        .commit(),
                ) {
                    when (appContext.activeLocale().appLocaleBucket()) {
                        AppLocaleBucket.ZH -> "无法安全保存设备令牌"
                        AppLocaleBucket.RU -> "Не удалось безопасно сохранить токен устройства"
                        AppLocaleBucket.EN -> "Unable to securely save device token"
                    }
                }
                cachedToken = CachedToken(server, newDeviceId, ciphertextEncoded, rawToken)
            }
        }
        notifyChanged()
    }

    fun storeState(json: JSONObject, state: SyncDeviceState) {
        prefs.edit().putString("state", json.toString()).putStringSet("receive_from", state.receiveFrom).apply()
        notifyChanged()
    }

    fun recordError(message: String?) {
        prefs.edit().putString("last_error", message).apply()
        notifyChanged()
    }

    fun clearLastError() {
        prefs.edit().remove("last_error").apply()
        notifyChanged()
    }

    fun recordSkipped(message: String, at: Long = System.currentTimeMillis()) {
        prefs.edit().putString("last_skipped", message).putLong("last_skipped_at", at).apply()
        notifyChanged()
    }

    fun clearLastSkipped() {
        prefs.edit().remove("last_skipped").remove("last_skipped_at").apply()
        notifyChanged()
    }

    fun recordRealtimeError(deviceId: String, message: String) {
        synchronized(connectionLock) {
            if (this.deviceId == deviceId) recordError(message)
        }
    }

    override fun pinnedKey(deviceId: String): String? = synchronized(connectionLock) {
        loadPinnedKeys().optString(deviceId, "").takeIf { it.isNotBlank() }
    }

    fun allPinnedPeerKeys(): Map<String, String> = synchronized(connectionLock) {
        val json = loadPinnedKeys()
        buildMap {
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = json.optString(key, "")
                if (value.isNotBlank()) put(key, value)
            }
        }
    }

    override fun pinKey(deviceId: String, publicKey: String) {
        require(deviceId.isNotBlank() && publicKey.isNotBlank())
        synchronized(connectionLock) {
            val json = loadPinnedKeys()
            json.put(deviceId, publicKey.trim())
            check(prefs.edit().putString(KEY_PINNED_PEER_KEYS, json.toString()).commit()) {
                when (appContext.activeLocale().appLocaleBucket()) {
                    AppLocaleBucket.ZH -> "无法保存对端公钥指纹"
                    AppLocaleBucket.RU -> "Не удалось сохранить отпечаток ключа устройства"
                    AppLocaleBucket.EN -> "Unable to persist peer public key pin"
                }
            }
        }
        notifyChanged()
    }

    override fun clearPinnedKey(deviceId: String) {
        synchronized(connectionLock) {
            val json = loadPinnedKeys()
            if (json.remove(deviceId) != null) {
                prefs.edit().putString(KEY_PINNED_PEER_KEYS, json.toString()).apply()
            }
        }
        notifyChanged()
    }

    fun clear() {
        synchronized(connectionLock) {
            synchronized(tokenLock) {
                cachedToken = null
                check(prefs.edit().clear().commit()) {
                    when (appContext.activeLocale().appLocaleBucket()) {
                        AppLocaleBucket.ZH -> "无法清除同步设置"
                        AppLocaleBucket.RU -> "Не удалось очистить настройки синхронизации"
                        AppLocaleBucket.EN -> "Unable to clear sync settings"
                    }
                }
            }
            deleteTokenKey()
        }
        notifyChanged()
    }

    fun processedIds(): LinkedHashSet<String> = runCatching {
        val ids = JSONArray(prefs.getString("processed", "[]"))
        (0 until ids.length()).mapTo(linkedSetOf()) { ids.getString(it) }
    }.getOrElse { linkedSetOf() }

    fun rememberProcessed(ids: LinkedHashSet<String>, eventId: String) {
        rememberProcessedBatch(ids, listOf(eventId))
    }

    fun rememberProcessedBatch(ids: LinkedHashSet<String>, eventIds: Collection<String>) {
        if (eventIds.isEmpty()) return
        for (eventId in eventIds) {
            ids.add(eventId)
        }
        while (ids.size > MAX_PROCESSED_IDS) ids.remove(ids.first())
        // Persist before acknowledging so a lost HTTP response does not duplicate a capsule.
        check(prefs.edit().putString("processed", JSONArray(ids.toList()).toString()).commit()) {
            when (appContext.activeLocale().appLocaleBucket()) {
                AppLocaleBucket.ZH -> "无法保存同步去重记录"
                AppLocaleBucket.RU -> "Не удалось сохранить журнал дедупликации"
                AppLocaleBucket.EN -> "Unable to save deduplication state"
            }
        }
    }

    private fun loadPinnedKeys(): JSONObject = runCatching {
        val raw = prefs.getString(KEY_PINNED_PEER_KEYS, "").orEmpty()
        if (raw.isBlank()) JSONObject() else JSONObject(raw)
    }.getOrElse { JSONObject() }

    private fun encryptToken(server: String, deviceId: String, plaintext: String): Pair<String, String> {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, tokenKey())
            updateAAD(tokenAad(server, deviceId))
        }
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(cipher.iv) to
            Base64.getEncoder().encodeToString(encrypted)
    }

    private fun upgradeTokenWithAad(server: String, deviceId: String, plaintext: String) {
        val (ivEncoded, ciphertextEncoded) = encryptToken(server, deviceId, plaintext)
        synchronized(connectionLock) {
            if (this.server == server && this.deviceId == deviceId) {
                if (prefs.edit()
                        .putString("token_iv", ivEncoded)
                        .putString("token_ciphertext", ciphertextEncoded)
                        .putInt("token_aad_version", TOKEN_AAD_VERSION)
                        .putBoolean("has_stored_connection", true)
                        .putBoolean("token_unreadable", false)
                        .commit()
                ) {
                    cachedToken = CachedToken(server, deviceId, ciphertextEncoded, plaintext)
                }
            }
        }
    }

    private fun tokenKey(): SecretKey = synchronized(keyStoreLock) {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (store.containsAlias(TOKEN_ALIAS)) return@synchronized store.getKey(TOKEN_ALIAS, null) as SecretKey
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(
                    TOKEN_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
        }.generateKey()
    }

    private fun deleteTokenKey() {
        synchronized(keyStoreLock) {
            runCatching {
                val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                if (store.containsAlias(TOKEN_ALIAS)) {
                    store.deleteEntry(TOKEN_ALIAS)
                }
            }
        }
    }

    private data class CachedToken(
        val server: String,
        val deviceId: String,
        val ciphertext: String,
        val plaintext: String,
    )

    companion object {
        const val PREFS_NAME = "sms_sync"
        private const val TOKEN_ALIAS = "fluidcapsule_sync_token_v1"
        private const val TOKEN_AAD_VERSION = 1
        private const val KEY_PINNED_PEER_KEYS = "pinned_peer_keys"
        private const val MAX_PROCESSED_IDS = 500
        private val connectionLock = Any()
        private val tokenLock = Any()
        private val keyStoreLock = Any()
        @Volatile private var cachedToken: CachedToken? = null

        private val _changes = MutableStateFlow(0L)
        val changes: StateFlow<Long> = _changes.asStateFlow()

        internal fun tokenAad(server: String, deviceId: String): ByteArray =
            "$server\n$deviceId".toByteArray(Charsets.UTF_8)

        private fun notifyChanged() {
            _changes.value = _changes.value + 1L
        }
    }
}
