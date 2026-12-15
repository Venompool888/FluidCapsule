package io.github.venompool888.fluidcapsule.settings

import android.content.Context

object UserSettings {
    private const val PREFS = "settings"
    private const val KEY_SHOW_OTP_DIRECTLY = "show_otp_directly"
    private const val KEY_OTP_OVERLAY_ENABLED = "otp_overlay_enabled"
    private const val KEY_MASK_OTP_CLIPBOARD_PREVIEW = "mask_otp_clipboard_preview"
    private const val KEY_SHOW_WHITELIST_CONTENT = "show_whitelist_content"
    private const val KEY_KEEP_ALIVE_ENABLED = "keep_alive_enabled"
    private const val KEY_NOTIFICATION_HISTORY_ENABLED = "notification_history_enabled"
    private const val KEY_NOTIFICATION_HISTORY_SORT_MODE = "notification_history_sort_mode"
    private const val KEY_CAPSULE_DISPLAY_DURATION_MINUTES = "capsule_display_duration_minutes"
    private const val KEY_NOTIFICATION_HISTORY_RETENTION_DAYS = "notification_history_retention_days"
    private const val KEY_NOTIFICATION_HISTORY_RETENTION_VALUE = "notification_history_retention_value"
    private const val KEY_NOTIFICATION_HISTORY_RETENTION_UNIT = "notification_history_retention_unit"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_DYNAMIC_COLOR_ENABLED = "dynamic_color_enabled_v3"
    private const val KEY_CAPSULE_SKIN = "capsule_skin"
    private const val KEY_DOWNLOAD_CAPSULE_ENABLED = "download_capsule_enabled"
    private const val KEY_DOWNLOAD_RING_MODE = "download_ring_mode"

    fun capsuleSkin(context: Context): CapsuleSkin = CapsuleSkin.fromStorageValue(
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_CAPSULE_SKIN, CapsuleSkin.AUTO.storageValue),
    )

    fun setCapsuleSkin(context: Context, skin: CapsuleSkin) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CAPSULE_SKIN, skin.storageValue)
            .apply()
    }

    fun resolvedCapsuleSkin(context: Context): ResolvedCapsuleSkin =
        capsuleSkin(context).resolveCurrent()

    fun dynamicColorEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.contains(KEY_DYNAMIC_COLOR_ENABLED)) {
            return prefs.getBoolean(KEY_DYNAMIC_COLOR_ENABLED, false)
        }
        return resolvedCapsuleSkin(context).defaultDynamicColorEnabled
    }

    fun setDynamicColorEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DYNAMIC_COLOR_ENABLED, enabled)
            .apply()
    }

    fun themeMode(context: Context): ThemeMode = ThemeMode.fromStorageValue(
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_THEME_MODE, ThemeMode.SYSTEM.storageValue),
    )

    fun setThemeMode(context: Context, mode: ThemeMode) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME_MODE, mode.storageValue)
            .apply()
    }

    fun showOtpDirectly(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_SHOW_OTP_DIRECTLY, true)

    fun setShowOtpDirectly(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SHOW_OTP_DIRECTLY, enabled)
            .apply()
    }

    fun otpOverlayEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_OTP_OVERLAY_ENABLED, false)

    fun setOtpOverlayEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_OTP_OVERLAY_ENABLED, enabled)
            .apply()
    }

    fun maskOtpClipboardPreview(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_MASK_OTP_CLIPBOARD_PREVIEW, false)

    fun setMaskOtpClipboardPreview(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_MASK_OTP_CLIPBOARD_PREVIEW, enabled)
            .apply()
    }

    fun showWhitelistContent(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_SHOW_WHITELIST_CONTENT, true)

    fun setShowWhitelistContent(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SHOW_WHITELIST_CONTENT, enabled)
            .apply()
    }

    fun keepAliveEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_KEEP_ALIVE_ENABLED, false)

    fun setKeepAliveEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_KEEP_ALIVE_ENABLED, enabled)
            .apply()
    }

    fun notificationHistoryEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_NOTIFICATION_HISTORY_ENABLED, false)

    fun setNotificationHistoryEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_NOTIFICATION_HISTORY_ENABLED, enabled)
            .apply()
    }

    fun notificationHistorySortMode(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_NOTIFICATION_HISTORY_SORT_MODE, "time")
            ?: "time"

    fun setNotificationHistorySortMode(context: Context, mode: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_NOTIFICATION_HISTORY_SORT_MODE, mode)
            .apply()
    }

    fun capsuleDisplayDurationMinutes(context: Context): Int =
        CapsuleDisplayDuration.normalizeMinutes(
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(
                    KEY_CAPSULE_DISPLAY_DURATION_MINUTES,
                    CapsuleDisplayDuration.defaultMinutes,
                ),
        )

    fun capsuleDisplayDurationMillis(context: Context): Long =
        CapsuleDisplayDuration.toMillis(capsuleDisplayDurationMinutes(context))

    fun setCapsuleDisplayDurationMinutes(context: Context, minutes: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(
                KEY_CAPSULE_DISPLAY_DURATION_MINUTES,
                CapsuleDisplayDuration.normalizeMinutes(minutes),
            )
            .apply()
    }

    fun notificationHistoryRetentionPolicy(context: Context): HistoryRetentionPolicy {
        val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return HistoryRetentionPolicy.fromStored(
            value = preferences.getInt(
                KEY_NOTIFICATION_HISTORY_RETENTION_VALUE,
                HistoryRetentionPolicy.DEFAULT.value,
            ),
            unitValue = preferences.getString(KEY_NOTIFICATION_HISTORY_RETENTION_UNIT, null),
            legacyDays = preferences.getInt(
                KEY_NOTIFICATION_HISTORY_RETENTION_DAYS,
                HistoryRetentionPolicy.DEFAULT.value,
            ),
        )
    }

    fun setNotificationHistoryRetentionPolicy(
        context: Context,
        policy: HistoryRetentionPolicy,
    ) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_NOTIFICATION_HISTORY_RETENTION_VALUE, policy.value)
            .putString(KEY_NOTIFICATION_HISTORY_RETENTION_UNIT, policy.unit.storageValue)
            .apply()
    }

    /** Called off the UI thread before committing an import-all batch. */
    fun persistNotificationHistoryRetentionPolicy(context: Context, policy: HistoryRetentionPolicy): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_NOTIFICATION_HISTORY_RETENTION_VALUE, policy.value)
            .putString(KEY_NOTIFICATION_HISTORY_RETENTION_UNIT, policy.unit.storageValue)
            .commit()

    fun downloadCapsuleEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_DOWNLOAD_CAPSULE_ENABLED, true)

    fun setDownloadCapsuleEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DOWNLOAD_CAPSULE_ENABLED, enabled)
            .apply()
    }

    fun downloadRingMode(context: Context): DownloadRingMode = DownloadRingMode.fromStorageValue(
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_DOWNLOAD_RING_MODE, DownloadRingMode.PERCENT.storageValue),
    )

    fun setDownloadRingMode(context: Context, mode: DownloadRingMode) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DOWNLOAD_RING_MODE, mode.storageValue)
            .apply()
    }
}
