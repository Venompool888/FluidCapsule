package io.github.venompool888.fluidcapsule.keepalive

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import io.github.venompool888.fluidcapsule.diagnostics.DiagnosticsStore
import io.github.venompool888.fluidcapsule.overlay.DownloadCapsuleOverlayController
import io.github.venompool888.fluidcapsule.overlay.OtpCapsuleOverlayController
import java.lang.ref.WeakReference

class KeepAliveAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstanceRef = WeakReference(this)
        DiagnosticsStore.markAccessibilityConnected(this, true)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        OtpCapsuleOverlayController.dismiss(null)
        DownloadCapsuleOverlayController.dismiss(null)
        if (activeInstanceRef?.get() === this) {
            activeInstanceRef = null
        }
        DiagnosticsStore.markAccessibilityConnected(this, false)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        OtpCapsuleOverlayController.dismiss(null)
        DownloadCapsuleOverlayController.dismiss(null)
        if (activeInstanceRef?.get() === this) {
            activeInstanceRef = null
        }
        DiagnosticsStore.markAccessibilityConnected(this, false)
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    companion object {
        @Volatile
        private var activeInstanceRef: WeakReference<KeepAliveAccessibilityService>? = null

        fun activeInstance(): KeepAliveAccessibilityService? = activeInstanceRef?.get()
    }
}
