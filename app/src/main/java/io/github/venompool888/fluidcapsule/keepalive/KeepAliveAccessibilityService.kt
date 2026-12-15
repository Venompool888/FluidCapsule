package io.github.venompool888.fluidcapsule.keepalive

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import io.github.venompool888.fluidcapsule.diagnostics.DiagnosticsStore
import io.github.venompool888.fluidcapsule.overlay.CapsuleOverlayHost
import java.lang.ref.WeakReference

class KeepAliveAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstanceRef = WeakReference(this)
        DiagnosticsStore.markAccessibilityConnected(this, true)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        teardownAccessibilityOverlay()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardownAccessibilityOverlay()
        super.onDestroy()
    }

    private fun teardownAccessibilityOverlay() {
        if (activeInstanceRef?.get() === this) {
            activeInstanceRef = null
        }
        // Synchronously remove any attached overlay (including during OTP copy-confirmation morph)
        // and notify fallback callbacks so deferred system notifications are not lost.
        CapsuleOverlayHost.onAccessibilityOverlayLost()
        DiagnosticsStore.markAccessibilityConnected(this, false)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    companion object {
        @Volatile
        private var activeInstanceRef: WeakReference<KeepAliveAccessibilityService>? = null

        fun activeInstance(): KeepAliveAccessibilityService? = activeInstanceRef?.get()

        fun setOnAccessibilityOverlayLost(listener: ((String?) -> Unit)?) {
            CapsuleOverlayHost.setOnAccessibilityOverlayLost(listener)
        }
    }
}
