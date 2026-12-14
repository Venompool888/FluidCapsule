package io.github.venompool888.fluidcapsule.action

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.publisher.CapsuleCoordinator

class CopyOtpReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_COPY_OTP) return
        val otp = intent.getStringExtra(EXTRA_OTP)?.takeIf(OtpClipboardHelper::isValidOtp) ?: return
        if (!OtpClipboardHelper.copyOtp(context, otp)) return

        CapsuleCoordinator.consume(context, intent.getStringExtra(EXTRA_EVENT_ID))
        Toast.makeText(context, context.getString(R.string.notif_toast_otp_copied), Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val ACTION_COPY_OTP = "io.github.venompool888.fluidcapsule.action.COPY_OTP"
        const val EXTRA_OTP = "otp"
        const val EXTRA_EVENT_ID = "event_id"
    }
}
