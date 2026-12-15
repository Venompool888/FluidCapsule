package io.github.venompool888.fluidcapsule.settings

import android.content.Context
import android.content.SharedPreferences

object UserSettings {
    internal const val PREFS = "settings"
    private const val KEY_SHOW_OTP_DIRECTLY = "show_otp_directly"
    private const val KEY_OTP_OVERLAY_ENABLED = "otp_overlay_enabled"
    private const val KEY_MASK_OTP_CLIPBOARD_PREVIEW = "mask_otp_clipboard_preview"
    private const val KEY_SHOW_WHITELIST_CONTENT = "show_whitelist_content"
    private const val KEY_KEEP_ALIVE_ENABLED = "keep_alive_enabled"
    private const val KEY_NOTIFICATION_HISTORY_ENABLED = "notification_history_enabled"
    private const val KEY_NOTIFICATION_HISTORY_SORT_MODE = "notification_history_sort_mode"
    private const val KEY_HISTORY_RECORD_NON_WHITELISTED = "history_record_non_whitelisted"
    private const val KEY_CAPSULE_DISPLAY_DURATION_MINUTES = "capsule_display_duration_minutes"
    private const val KEY_NOTIFICATION_HISTORY_RETENTION_DAYS = "notification_history_retention_days"
    private const val KEY_NOTIFICATION_HISTORY_RETENTION_VALUE = "notification_history_retention_value"
    private const val KEY_NOTIFICATION_HISTORY_RETENTION_UNIT = "notification_history_retention_unit"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_DYNAMIC_COLOR_ENABLED = "dynamic_color_enabled_v3"
    private const val KEY_CAPSULE_SKIN = "capsule_skin"
    private const val KEY_DOWNLOAD_CAPSULE_ENABLED = "download_capsule_enabled"
    private const val KEY_DOWNLOAD_RING_MODE = "download_ring_mode"

    internal const val DEFAULT_SHOW_OTP_DIRECTLY = true
    internal const val DEFAULT_OTP_OVERLAY_ENABLED = false
    internal const val DEFAULT_MASK_OTP_CLIPBOARD_PREVIEW = true
    internal const val DEFAULT_SHOW_WHITELIST_CONTENT = true
    internal const val DEFAULT_KEEP_ALIVE_ENABLED = false
    internal const val DEFAULT_NOTIFICATION_HISTORY_ENABLED = false
    internal const val DEFAULT_NOTIFICATION_HISTORY_SORT_MODE = "time"
    internal const val DEFAULT_HISTORY_RECORD_NON_WHITELISTED = false
    internal const val DEFAULT_DOWNLOAD_CAPSULE_ENABLED = true

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun capsuleSkin(context: Context): CapsuleSkin = capsuleSkin(prefs(context))

    internal fun capsuleSkin(preferences: SharedPreferences): CapsuleSkin = CapsuleSkin.fromStorageValue(
        preferences.getString(KEY_CAPSULE_SKIN, CapsuleSkin.AUTO.storageValue),
    )

    fun setCapsuleSkin(context: Context, skin: CapsuleSkin) {
        prefs(context)
            .edit()
            .putString(KEY_CAPSULE_SKIN, skin.storageValue)
            .apply()
    }

    fun resolvedCapsuleSkin(context: Context): ResolvedCapsuleSkin =
        capsuleSkin(context).resolveCurrent()

    fun dynamicColorEnabled(context: Context): Boolean {
        val preferences = prefs(context)
        if (preferences.contains(KEY_DYNAMIC_COLOR_ENABLED)) {
            return preferences.getBoolean(KEY_DYNAMIC_COLOR_ENABLED, false)
        }
        return resolvedCapsuleSkin(context).defaultDynamicColorEnabled
    }

    internal fun storedDynamicColorEnabled(preferences: SharedPreferences): Boolean? =
        if (preferences.contains(KEY_DYNAMIC_COLOR_ENABLED)) {
            preferences.getBoolean(KEY_DYNAMIC_COLOR_ENABLED, false)
        } else {
            null
        }

    fun setDynamicColorEnabled(context: Context, enabled: Boolean) {
        prefs(context)
            .edit()
            .putBoolean(KEY_DYNAMIC_COLOR_ENABLED, enabled)
            .apply()
    }

    fun themeMode(context: Context): ThemeMode = themeMode(prefs(context))

    internal fun themeMode(preferences: SharedPreferences): ThemeMode = ThemeMode.fromStorageValue(
        preferences.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.storageValue),
    )

    fun setThemeMode(context: Context, mode: ThemeMode) {
        prefs(context)
            .edit()
            .putString(KEY_THEME_MODE, mode.storageValue)
            .apply()
    }

    fun showOtpDirectly(context: Context): Boolean = showOtpDirectly(prefs(context))

    internal fun showOtpDirectly(preferences: SharedPreferences): Boolean =
        preferences.getBoolean(KEY_SHOW_OTP_DIRECTLY, DEFAULT_SHOW_OTP_DIRECTLY)

    fun setShowOtpDirectly(context: Context, enabled: Boolean) {
        prefs(context)
            .edit()
            .putBoolean(KEY_SHOW_OTP_DIRECTLY, enabled)
            .apply()
    }

    fun otpOverlayEnabled(context: Context): Boolean = otpOverlayEnabled(prefs(context))

    internal fun otpOverlayEnabled(preferences: SharedPreferences): Boolean =
        preferences.getBoolean(KEY_OTP_OVERLAY_ENABLED, DEFAULT_OTP_OVERLAY_ENABLED)

    fun setOtpOverlayEnabled(context: Context, enabled: Boolean) {
        prefs(context)
            .edit()
            .putBoolean(KEY_OTP_OVERLAY_ENABLED, enabled)
            .apply()
    }

    fun maskOtpClipboardPreview(context: Context): Boolean = maskOtpClipboardPreview(prefs(context))

    internal fun maskOtpClipboardPreview(preferences: SharedPreferences): Boolean =
        preferences.getBoolean(KEY_MASK_OTP_CLIPBOARD_PREVIEW, DEFAULT_MASK_OTP_CLIPBOARD_PREVIEW)

    fun setMaskOtpClipboardPreview(context: Context, enabled: Boolean) {
        setMaskOtpClipboardPreview(prefs(context), enabled)
    }

    internal fun setMaskOtpClipboardPreview(preferences: SharedPreferences, enabled: Boolean) {
        preferences
            .edit()
            .putBoolean(KEY_MASK_OTP_CLIPBOARD_PREVIEW, enabled)
            .apply()
    }

    fun showWhitelistContent(context: Context): Boolean = showWhitelistContent(prefs(context))

    internal fun showWhitelistContent(preferences: SharedPreferences): Boolean =
        preferences.getBoolean(KEY_SHOW_WHITELIST_CONTENT, DEFAULT_SHOW_WHITELIST_CONTENT)

    fun setShowWhitelistContent(context: Context, enabled: Boolean) {
        prefs(context)
            .edit()
            .putBoolean(KEY_SHOW_WHITELIST_CONTENT, enabled)
            .apply()
    }

    fun keepAliveEnabled(context: Context): Boolean = keepAliveEnabled(prefs(context))

    internal fun keepAliveEnabled(preferences: SharedPreferences): Boolean =
        preferences.getBoolean(KEY_KEEP_ALIVE_ENABLED, DEFAULT_KEEP_ALIVE_ENABLED)

    fun setKeepAliveEnabled(context: Context, enabled: Boolean) {
        prefs(context)
            .edit()
            .putBoolean(KEY_KEEP_ALIVE_ENABLED, enabled)
            .apply()
    }

    fun notificationHistoryEnabled(context: Context): Boolean = notificationHistoryEnabled(prefs(context))

    internal fun notificationHistoryEnabled(preferences: SharedPreferences): Boolean =
        preferences.getBoolean(KEY_NOTIFICATION_HISTORY_ENABLED, DEFAULT_NOTIFICATION_HISTORY_ENABLED)

    fun setNotificationHistoryEnabled(context: Context, enabled: Boolean) {
        prefs(context)
            .edit()
            .putBoolean(KEY_NOTIFICATION_HISTORY_ENABLED, enabled)
            .apply()
    }

    fun historyRecordNonWhitelisted(context: Context): Boolean = historyRecordNonWhitelisted(prefs(context))

    internal fun historyRecordNonWhitelisted(preferences: SharedPreferences): Boolean =
        preferences.getBoolean(KEY_HISTORY_RECORD_NON_WHITELISTED, DEFAULT_HISTORY_RECORD_NON_WHITELISTED)

    fun setHistoryRecordNonWhitelisted(context: Context, enabled: Boolean) {
        setHistoryRecordNonWhitelisted(prefs(context), enabled)
    }

    internal fun setHistoryRecordNonWhitelisted(preferences: SharedPreferences, enabled: Boolean) {
        preferences
            .edit()
            .putBoolean(KEY_HISTORY_RECORD_NON_WHITELISTED, enabled)
            .apply()
    }

    fun notificationHistorySortMode(context: Context): String = notificationHistorySortMode(prefs(context))

    internal fun notificationHistorySortMode(preferences: SharedPreferences): String =
        preferences.getString(KEY_NOTIFICATION_HISTORY_SORT_MODE, DEFAULT_NOTIFICATION_HISTORY_SORT_MODE)
            ?: DEFAULT_NOTIFICATION_HISTORY_SORT_MODE

    fun setNotificationHistorySortMode(context: Context, mode: String) {
        prefs(context)
            .edit()
            .putString(KEY_NOTIFICATION_HISTORY_SORT_MODE, mode)
            .apply()
    }

    fun capsuleDisplayDurationMinutes(context: Context): Int = capsuleDisplayDurationMinutes(prefs(context))

    internal fun capsuleDisplayDurationMinutes(preferences: SharedPreferences): Int =
        CapsuleDisplayDuration.normalizeMinutes(
            preferences.getInt(
                KEY_CAPSULE_DISPLAY_DURATION_MINUTES,
                CapsuleDisplayDuration.defaultMinutes,
            ),
        )

    fun capsuleDisplayDurationMillis(context: Context): Long =
        CapsuleDisplayDuration.toMillis(capsuleDisplayDurationMinutes(context))

    fun setCapsuleDisplayDurationMinutes(context: Context, minutes: Int) {
        prefs(context)
            .edit()
            .putInt(
                KEY_CAPSULE_DISPLAY_DURATION_MINUTES,
                CapsuleDisplayDuration.normalizeMinutes(minutes),
            )
            .apply()
    }

    fun notificationHistoryRetentionPolicy(context: Context): HistoryRetentionPolicy =
        notificationHistoryRetentionPolicy(prefs(context))

    internal fun notificationHistoryRetentionPolicy(preferences: SharedPreferences): HistoryRetentionPolicy =
        HistoryRetentionPolicy.fromStored(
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

    fun setNotificationHistoryRetentionPolicy(
        context: Context,
        policy: HistoryRetentionPolicy,
    ) {
        prefs(context)
            .edit()
            .putInt(KEY_NOTIFICATION_HISTORY_RETENTION_VALUE, policy.value)
            .putString(KEY_NOTIFICATION_HISTORY_RETENTION_UNIT, policy.unit.storageValue)
            .apply()
    }

    /** Called off the UI thread before committing an import-all batch. */
    fun persistNotificationHistoryRetentionPolicy(context: Context, policy: HistoryRetentionPolicy): Boolean =
        prefs(context).edit()
            .putInt(KEY_NOTIFICATION_HISTORY_RETENTION_VALUE, policy.value)
            .putString(KEY_NOTIFICATION_HISTORY_RETENTION_UNIT, policy.unit.storageValue)
            .commit()

    fun downloadCapsuleEnabled(context: Context): Boolean = downloadCapsuleEnabled(prefs(context))

    internal fun downloadCapsuleEnabled(preferences: SharedPreferences): Boolean =
        preferences.getBoolean(KEY_DOWNLOAD_CAPSULE_ENABLED, DEFAULT_DOWNLOAD_CAPSULE_ENABLED)

    fun setDownloadCapsuleEnabled(context: Context, enabled: Boolean) {
        prefs(context)
            .edit()
            .putBoolean(KEY_DOWNLOAD_CAPSULE_ENABLED, enabled)
            .apply()
    }

    fun downloadRingMode(context: Context): DownloadRingMode = downloadRingMode(prefs(context))

    internal fun downloadRingMode(preferences: SharedPreferences): DownloadRingMode = DownloadRingMode.fromStorageValue(
        preferences.getString(KEY_DOWNLOAD_RING_MODE, DownloadRingMode.PERCENT.storageValue),
    )

    fun setDownloadRingMode(context: Context, mode: DownloadRingMode) {
        prefs(context)
            .edit()
            .putString(KEY_DOWNLOAD_RING_MODE, mode.storageValue)
            .apply()
    }

    internal fun readBackupSnapshot(preferences: SharedPreferences): UserSettingsSnapshot {
        val retention = notificationHistoryRetentionPolicy(preferences)
        return UserSettingsSnapshot(
            capsuleSkin = capsuleSkin(preferences).storageValue,
            dynamicColorEnabled = storedDynamicColorEnabled(preferences),
            themeMode = themeMode(preferences).storageValue,
            showOtpDirectly = showOtpDirectly(preferences),
            otpOverlayEnabled = otpOverlayEnabled(preferences),
            maskOtpClipboardPreview = maskOtpClipboardPreview(preferences),
            showWhitelistContent = showWhitelistContent(preferences),
            keepAliveEnabled = keepAliveEnabled(preferences),
            notificationHistoryEnabled = notificationHistoryEnabled(preferences),
            notificationHistorySortMode = notificationHistorySortMode(preferences),
            historyRecordNonWhitelisted = historyRecordNonWhitelisted(preferences),
            capsuleDisplayDurationMinutes = capsuleDisplayDurationMinutes(preferences),
            notificationHistoryRetentionValue = retention.value,
            notificationHistoryRetentionUnit = retention.unit.storageValue,
            downloadCapsuleEnabled = downloadCapsuleEnabled(preferences),
            downloadRingMode = downloadRingMode(preferences).storageValue,
        )
    }

    internal fun writeBackupSnapshotCommit(
        preferences: SharedPreferences,
        snapshot: UserSettingsSnapshot,
    ): Boolean {
        val retention = snapshot.retentionPolicy()
        val editor = preferences.edit()
            .putString(KEY_CAPSULE_SKIN, CapsuleSkin.fromStorageValue(snapshot.capsuleSkin).storageValue)
            .putString(KEY_THEME_MODE, ThemeMode.fromStorageValue(snapshot.themeMode).storageValue)
            .putBoolean(KEY_SHOW_OTP_DIRECTLY, snapshot.showOtpDirectly)
            .putBoolean(KEY_OTP_OVERLAY_ENABLED, snapshot.otpOverlayEnabled)
            .putBoolean(KEY_MASK_OTP_CLIPBOARD_PREVIEW, snapshot.maskOtpClipboardPreview)
            .putBoolean(KEY_SHOW_WHITELIST_CONTENT, snapshot.showWhitelistContent)
            .putBoolean(KEY_KEEP_ALIVE_ENABLED, snapshot.keepAliveEnabled)
            .putBoolean(KEY_NOTIFICATION_HISTORY_ENABLED, snapshot.notificationHistoryEnabled)
            .putString(KEY_NOTIFICATION_HISTORY_SORT_MODE, snapshot.notificationHistorySortMode)
            .putBoolean(KEY_HISTORY_RECORD_NON_WHITELISTED, snapshot.historyRecordNonWhitelisted)
            .putInt(
                KEY_CAPSULE_DISPLAY_DURATION_MINUTES,
                CapsuleDisplayDuration.normalizeMinutes(snapshot.capsuleDisplayDurationMinutes),
            )
            .putInt(KEY_NOTIFICATION_HISTORY_RETENTION_VALUE, retention.value)
            .putString(KEY_NOTIFICATION_HISTORY_RETENTION_UNIT, retention.unit.storageValue)
            .putBoolean(KEY_DOWNLOAD_CAPSULE_ENABLED, snapshot.downloadCapsuleEnabled)
            .putString(KEY_DOWNLOAD_RING_MODE, DownloadRingMode.fromStorageValue(snapshot.downloadRingMode).storageValue)
        if (snapshot.dynamicColorEnabled == null) {
            editor.remove(KEY_DYNAMIC_COLOR_ENABLED)
        } else {
            editor.putBoolean(KEY_DYNAMIC_COLOR_ENABLED, snapshot.dynamicColorEnabled)
        }
        return editor.commit()
    }
}
