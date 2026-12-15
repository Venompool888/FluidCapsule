package io.github.venompool888.fluidcapsule.action

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.settings.UserSettings

internal object OtpClipboardHelper {
    private val OTP_PATTERN = Regex("(?:[0-9A-Za-z]{4,12}|[0-9A-Za-z]{3}-[0-9A-Za-z]{3})")

    fun isValidOtp(value: String?): Boolean = value != null && OTP_PATTERN.matches(value)

    fun copyOtp(context: Context, otp: String): Boolean {
        if (!isValidOtp(otp)) return false
        val clipboardManager = context.getSystemService(ClipboardManager::class.java) ?: return false
        val clip = ClipData.newPlainText(context.getString(R.string.clipboard_label_otp), otp)
        if (Build.VERSION.SDK_INT >= 33 && UserSettings.maskOtpClipboardPreview(context)) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        clipboardManager.setPrimaryClip(clip)
        return true
    }
}
