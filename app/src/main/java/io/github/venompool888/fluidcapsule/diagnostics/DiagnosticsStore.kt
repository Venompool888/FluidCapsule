package io.github.venompool888.fluidcapsule.diagnostics

import android.content.Context
import android.content.SharedPreferences
import io.github.venompool888.fluidcapsule.R

data class DiagnosticsSnapshot(
    val listenerConnected: Boolean,
    val listenerChangedAt: Long,
    val lastNotificationPackage: String?,
    val lastNotificationAt: Long,
    val lastParseOutcome: String?,
    val lastParseAt: Long,
    val lastPublisher: String?,
    val lastPublishDetail: String?,
    val lastPublishAt: Long,
    val accessibilityConnected: Boolean,
    val accessibilityChangedAt: Long,
)

object DiagnosticsStore {
    private const val PREFS = "diagnostics"

    fun markListenerConnected(context: Context, connected: Boolean) {
        writeListenerConnected(prefs(context), connected, System.currentTimeMillis())
    }

    fun markAccessibilityConnected(context: Context, connected: Boolean) {
        writeAccessibilityConnected(prefs(context), connected, System.currentTimeMillis())
    }

    fun markNotificationSeen(context: Context, packageName: String) {
        writeNotificationSeen(prefs(context), packageName, System.currentTimeMillis())
    }

    fun markParse(context: Context, outcome: String) {
        writeParse(prefs(context), outcome, System.currentTimeMillis())
    }

    fun markNotificationAndParse(context: Context, packageName: String, outcome: String) {
        writeNotificationAndParse(prefs(context), packageName, outcome, System.currentTimeMillis())
    }

    fun markPublish(context: Context, publisher: String, detail: String) {
        writePublish(prefs(context), publisher, detail, System.currentTimeMillis())
    }

    internal fun writeListenerConnected(prefs: SharedPreferences, connected: Boolean, now: Long) {
        prefs.edit()
            .putBoolean("listener_connected", connected)
            .putLong("listener_changed_at", now)
            .apply()
    }

    internal fun writeAccessibilityConnected(prefs: SharedPreferences, connected: Boolean, now: Long) {
        prefs.edit()
            .putBoolean("accessibility_connected", connected)
            .putLong("accessibility_changed_at", now)
            .apply()
    }

    internal fun writeNotificationSeen(prefs: SharedPreferences, packageName: String, now: Long) {
        prefs.edit()
            .putString("last_notification_package", packageName)
            .putLong("last_notification_at", now)
            .apply()
    }

    internal fun writeParse(prefs: SharedPreferences, outcome: String, now: Long) {
        prefs.edit()
            .putString("last_parse_outcome", outcome)
            .putLong("last_parse_at", now)
            .apply()
    }

    internal fun writeNotificationAndParse(
        prefs: SharedPreferences,
        packageName: String,
        outcome: String,
        now: Long,
    ) {
        prefs.edit()
            .putString("last_notification_package", packageName)
            .putLong("last_notification_at", now)
            .putString("last_parse_outcome", outcome)
            .putLong("last_parse_at", now)
            .apply()
    }

    internal fun writePublish(prefs: SharedPreferences, publisher: String, detail: String, now: Long) {
        prefs.edit()
            .putString("last_publisher", publisher)
            .putString("last_publish_detail", detail)
            .putLong("last_publish_at", now)
            .apply()
    }

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun readSnapshot(context: Context): DiagnosticsSnapshot {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return DiagnosticsSnapshot(
            listenerConnected = prefs.getBoolean("listener_connected", false),
            listenerChangedAt = prefs.getLong("listener_changed_at", 0L),
            lastNotificationPackage = prefs.getString("last_notification_package", null),
            lastNotificationAt = prefs.getLong("last_notification_at", 0L),
            lastParseOutcome = prefs.getString("last_parse_outcome", null),
            lastParseAt = prefs.getLong("last_parse_at", 0L),
            lastPublisher = prefs.getString("last_publisher", null),
            lastPublishDetail = prefs.getString("last_publish_detail", null),
            lastPublishAt = prefs.getLong("last_publish_at", 0L),
            accessibilityConnected = prefs.getBoolean("accessibility_connected", false),
            accessibilityChangedAt = prefs.getLong("accessibility_changed_at", 0L),
        )
    }

    fun snapshot(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val none = context.getString(R.string.common_none)
        return buildString {
            appendLine(context.getString(R.string.diag_listener_fmt, prefs.getBoolean("listener_connected", false).toString()))
            appendLine(context.getString(R.string.diag_last_pkg_fmt, prefs.getString("last_notification_package", none) ?: none))
            appendLine(context.getString(R.string.diag_last_parse_fmt, prefs.getString("last_parse_outcome", none) ?: none))
            appendLine(context.getString(R.string.diag_last_pub_fmt, prefs.getString("last_publisher", none) ?: none))
            append(context.getString(R.string.diag_pub_detail_fmt, prefs.getString("last_publish_detail", none) ?: none))
        }
    }
}
