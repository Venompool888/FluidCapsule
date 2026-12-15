package io.github.venompool888.fluidcapsule.history

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.Reader
import java.io.StringReader
import java.io.Writer
import java.nio.charset.CodingErrorAction

data class NotificationHistoryBackupEntry(
    val eventIdentity: String,
    val fingerprint: String,
    val sourcePackage: String,
    val sourceLabel: String,
    val title: String,
    val primaryText: String,
    val combinedText: String,
    val postedAtMillis: Long,
    val capturedAtMillis: Long,
    val decision: String,
    val decisionDetail: String,
)

data class NotificationHistoryBackupMetadata(
    val appVersion: String,
    val exportedAtMillis: Long,
    val count: Long,
)

object NotificationHistoryBackupCodec {
    const val FORMAT = "fluidcapsule.notification-history"
    const val SCHEMA_VERSION = 1

    /** Reject timestamps further than 24 hours in the future to prevent retention-purge evasion. */
    const val MAX_FUTURE_TIMESTAMP_SKEW_MILLIS = 24L * 60L * 60L * 1000L

    /**
     * Conservative UTF-8 per-row budget so a single imported record can never overflow
     * Android's 2 MiB CursorWindow when queried back.
     */
    const val MAX_RECORD_UTF8_BYTES = 1_900_000

    private val HEX_64_REGEX = Regex("[a-f0-9]{64}")
    private val INT_REGEX = Regex("0|[1-9][0-9]*")

    private val textFields = setOf(
        "eventIdentity", "fingerprint", "sourcePackage", "sourceLabel", "title",
        "primaryText", "combinedText", "decision", "decisionDetail",
    )
    private val timeFields = setOf("postedAtMillis", "capturedAtMillis")
    private val requiredRootFields = setOf("format", "schemaVersion", "appVersion", "exportedAtMillis", "entries")
    private val requiredEntryFields = textFields + timeFields

    fun utf8Reader(input: InputStream): Reader = InputStreamReader(
        input,
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT),
    ).buffered()

    fun isEncrypted(file: File): Boolean = BackupEncryption.isEncryptedEnvelope(file)

    fun isEncrypted(content: String): Boolean = BackupEncryption.isEncryptedEnvelope(content)

    fun write(
        output: Writer,
        appVersion: String,
        exportedAtMillis: Long,
        entries: Sequence<NotificationHistoryBackupEntry>,
    ): Long {
        var count = 0L
        StrictJsonWriter(output).use { json ->
            json.beginObject()
            json.name("format").value(FORMAT)
            json.name("schemaVersion").value(SCHEMA_VERSION)
            json.name("appVersion").value(appVersion)
            json.name("exportedAtMillis").value(exportedAtMillis)
            json.name("entries").beginArray()
            entries.forEach { entry ->
                json.beginObject()
                json.name("eventIdentity").value(entry.eventIdentity)
                json.name("fingerprint").value(entry.fingerprint)
                json.name("sourcePackage").value(entry.sourcePackage)
                json.name("sourceLabel").value(entry.sourceLabel)
                json.name("title").value(entry.title)
                json.name("primaryText").value(entry.primaryText)
                json.name("combinedText").value(entry.combinedText)
                json.name("postedAtMillis").value(entry.postedAtMillis)
                json.name("capturedAtMillis").value(entry.capturedAtMillis)
                json.name("decision").value(entry.decision)
                json.name("decisionDetail").value(entry.decisionDetail)
                json.endObject()
                count++
            }
            json.endArray().endObject()
        }
        return count
    }

    /**
     * Encrypts a notification history backup into the versioned `"fluidcapsule.encrypted-backup.v1"`
     * AEAD envelope using PBKDF2-HMAC-SHA256 (>= 210,000 iterations) + AES-256-GCM.
     */
    fun writeEncrypted(
        output: Writer,
        appVersion: String,
        exportedAtMillis: Long,
        entries: Sequence<NotificationHistoryBackupEntry>,
        passphrase: CharArray,
    ): Long {
        require(passphrase.isNotEmpty()) { "Passphrase must not be empty" }
        val buffer = ByteArrayOutputStream()
        val count = OutputStreamWriter(buffer, Charsets.UTF_8).buffered().use { writer ->
            write(writer, appVersion, exportedAtMillis, entries)
        }
        val plaintext = buffer.toByteArray()
        try {
            BackupEncryption.encryptToWriter(
                plaintext = plaintext,
                payloadFormat = FORMAT,
                passphrase = passphrase,
                output = output,
            )
        } finally {
            plaintext.fill(0)
        }
        return count
    }

    fun read(
        input: Reader,
        onEntry: (NotificationHistoryBackupEntry) -> Unit = {},
    ): NotificationHistoryBackupMetadata = readValidated(
        input = input,
        nowMillis = System.currentTimeMillis(),
        onEntry = onEntry,
    )

    fun readValidated(
        input: Reader,
        nowMillis: Long,
        onEntry: (NotificationHistoryBackupEntry) -> Unit = {},
    ): NotificationHistoryBackupMetadata {
        val maxAllowedTimestamp = saturatingAdd(nowMillis, MAX_FUTURE_TIMESTAMP_SKEW_MILLIS)
        StrictJsonReader(
            input = input,
            maxStringLength = StrictJsonInput.DEFAULT_MAX_STRING_LENGTH,
            maxNestingDepth = StrictJsonInput.DEFAULT_MAX_NESTING_DEPTH,
        ).use { json ->
            require(json.peek() == StrictJsonToken.BEGIN_OBJECT) { "Backup root must be a JSON object" }
            val fields = mutableSetOf<String>()
            var appVersion: String? = null
            var exportedAt: Long? = null
            var count = 0L
            json.beginObject()
            while (json.hasNextObjectEntry()) {
                val name = json.nextName()
                require(fields.add(name)) { "Backup contains duplicate field" }
                when (name) {
                    "format" -> require(readText(json) == FORMAT) { "Not a notification history backup" }
                    "schemaVersion" -> require(readInteger(json) == SCHEMA_VERSION.toLong()) {
                        "Unsupported backup schema version"
                    }
                    "appVersion" -> appVersion = readText(json)
                    "exportedAtMillis" -> {
                        val value = readInteger(json)
                        require(value <= maxAllowedTimestamp) { "Backup exportedAtMillis is too far in the future" }
                        exportedAt = value
                    }
                    "entries" -> {
                        require(json.peek() == StrictJsonToken.BEGIN_ARRAY) { "Backup entries must be a JSON array" }
                        json.beginArray()
                        while (json.hasNextArrayElement()) {
                            onEntry(readEntry(json, maxAllowedTimestamp))
                            count++
                        }
                        json.endArray()
                    }
                    else -> json.skipValue()
                }
            }
            json.endObject()
            require(fields.containsAll(requiredRootFields)) { "Backup is missing required fields" }
            json.expectEndDocument()
            return NotificationHistoryBackupMetadata(appVersion!!, exportedAt!!, count)
        }
    }

    /**
     * Reads either a plaintext v1 history backup or an encrypted `"fluidcapsule.encrypted-backup.v1"`
     * history backup file. Fails closed with [BackupPassphraseRequiredException] if encrypted and no
     * passphrase was provided, or [BackupDecryptionException] on wrong passphrase / tampering.
     */
    fun readAuto(
        file: File,
        passphrase: CharArray? = null,
        nowMillis: Long = System.currentTimeMillis(),
        onEntry: (NotificationHistoryBackupEntry) -> Unit = {},
    ): NotificationHistoryBackupMetadata {
        if (file.length() > BackupEncryption.MAX_BACKUP_FILE_BYTES) {
            throw BackupSizeLimitExceededException()
        }
        return if (isEncrypted(file)) {
            val plaintext = BackupEncryption.decrypt(file, FORMAT, passphrase)
            try {
                utf8Reader(ByteArrayInputStream(plaintext)).use { reader ->
                    readValidated(reader, nowMillis, onEntry)
                }
            } finally {
                plaintext.fill(0)
            }
        } else {
            utf8Reader(file.inputStream()).use { reader ->
                readValidated(reader, nowMillis, onEntry)
            }
        }
    }

    fun readAuto(
        content: String,
        passphrase: CharArray? = null,
        nowMillis: Long = System.currentTimeMillis(),
        onEntry: (NotificationHistoryBackupEntry) -> Unit = {},
    ): NotificationHistoryBackupMetadata {
        if (content.length > BackupEncryption.MAX_BACKUP_FILE_BYTES) {
            throw BackupSizeLimitExceededException()
        }
        return if (isEncrypted(content)) {
            val plaintext = BackupEncryption.decrypt(content, FORMAT, passphrase)
            try {
                utf8Reader(ByteArrayInputStream(plaintext)).use { reader ->
                    readValidated(reader, nowMillis, onEntry)
                }
            } finally {
                plaintext.fill(0)
            }
        } else {
            StringReader(content).use { reader ->
                readValidated(reader, nowMillis, onEntry)
            }
        }
    }

    private fun readEntry(
        json: StrictJsonReader,
        maxAllowedTimestamp: Long,
    ): NotificationHistoryBackupEntry {
        require(json.peek() == StrictJsonToken.BEGIN_OBJECT) { "Notification record must be an object" }
        val seen = mutableSetOf<String>()
        val texts = mutableMapOf<String, String>()
        val times = mutableMapOf<String, Long>()
        var rowUtf8Bytes = 0
        json.beginObject()
        while (json.hasNextObjectEntry()) {
            val name = json.nextName()
            require(seen.add(name)) { "Notification record contains duplicate field" }
            when (name) {
                in textFields -> {
                    val value = readText(json)
                    rowUtf8Bytes += utf8ByteLength(value) + 1
                    require(rowUtf8Bytes <= MAX_RECORD_UTF8_BYTES) {
                        "Single notification record exceeds CursorWindow capacity"
                    }
                    texts[name] = value
                }
                in timeFields -> {
                    val value = readInteger(json)
                    require(value <= maxAllowedTimestamp) {
                        "Notification record timestamp '$name' is too far in the future"
                    }
                    rowUtf8Bytes += 8
                    require(rowUtf8Bytes <= MAX_RECORD_UTF8_BYTES) {
                        "Single notification record exceeds CursorWindow capacity"
                    }
                    times[name] = value
                }
                else -> json.skipValue()
            }
        }
        json.endObject()
        require(seen.containsAll(requiredEntryFields)) { "Notification record is missing required fields" }
        require(texts.getValue("eventIdentity").isNotBlank()) { "Notification record missing eventIdentity" }
        require(HEX_64_REGEX.matches(texts.getValue("fingerprint"))) {
            "Notification record has invalid fingerprint"
        }
        require(texts.getValue("sourcePackage").isNotBlank()) { "Notification record missing sourcePackage" }
        return NotificationHistoryBackupEntry(
            eventIdentity = texts.getValue("eventIdentity"),
            fingerprint = texts.getValue("fingerprint"),
            sourcePackage = texts.getValue("sourcePackage"),
            sourceLabel = texts.getValue("sourceLabel"),
            title = texts.getValue("title"),
            primaryText = texts.getValue("primaryText"),
            combinedText = texts.getValue("combinedText"),
            postedAtMillis = times.getValue("postedAtMillis"),
            capturedAtMillis = times.getValue("capturedAtMillis"),
            decision = texts.getValue("decision"),
            decisionDetail = texts.getValue("decisionDetail"),
        )
    }

    private fun readText(json: StrictJsonReader): String {
        require(json.peek() == StrictJsonToken.STRING) { "Expected string field in backup" }
        return json.nextString()
    }

    private fun readInteger(json: StrictJsonReader): Long {
        require(json.peek() == StrictJsonToken.NUMBER) { "Expected integer field in backup" }
        val value = json.nextNumberRaw()
        require(INT_REGEX.matches(value)) { "Backup integer must be non-negative" }
        return requireNotNull(value.toLongOrNull()) { "Backup integer out of range" }
    }

    private fun saturatingAdd(a: Long, b: Long): Long =
        if (b > 0 && a > Long.MAX_VALUE - b) Long.MAX_VALUE else a + b

    internal fun utf8ByteLength(value: String): Int {
        var bytes = 0
        var i = 0
        val len = value.length
        while (i < len) {
            val ch = value[i].code
            when {
                ch < 0x80 -> bytes += 1
                ch < 0x800 -> bytes += 2
                ch in 0xD800..0xDBFF && i + 1 < len && value[i + 1].code in 0xDC00..0xDFFF -> {
                    bytes += 4
                    i++
                }
                else -> bytes += 3
            }
            i++
        }
        return bytes
    }
}
