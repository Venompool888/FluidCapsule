package io.github.venompool888.fluidcapsule.diagnostics

import android.content.Context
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
        edit(context, "listener_connected", connected)
        edit(context, "listener_changed_at", System.currentTimeMillis())
    }

    fun markAccessibilityConnected(context: Context, connected: Boolean) {
        edit(context, "accessibility_connected", connected)
        edit(context, "accessibility_changed_at", System.currentTimeMillis())
    }

    fun markNotificationSeen(context: Context, packageName: String) {
        edit(context, "last_notification_package", packageName)
        edit(context, "last_notification_at", System.currentTimeMillis())
    }

    fun markParse(context: Context, outcome: String) {
        edit(context, "last_parse_outcome", outcome)
        edit(context, "last_parse_at", System.currentTimeMillis())
    }

    fun markPublish(context: Context, publisher: String, detail: String) {
        edit(context, "last_publisher", publisher)
        edit(context, "last_publish_detail", detail)
        edit(context, "last_publish_at", System.currentTimeMillis())
    }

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

    private fun edit(context: Context, key: String, value: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key, value).apply()
    }

    private fun edit(context: Context, key: String, value: Long) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(key, value).apply()
    }

    private fun edit(context: Context, key: String, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(key, value).apply()
    }
}
