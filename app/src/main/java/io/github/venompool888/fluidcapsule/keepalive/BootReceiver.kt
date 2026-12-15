package io.github.venompool888.fluidcapsule.keepalive

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import io.github.venompool888.fluidcapsule.settings.UserSettings
import io.github.venompool888.fluidcapsule.sync.SyncRealtimeService

internal object BootReceiverPolicy {
    fun isHandledAction(action: String?): Boolean =
        action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED

    fun handleBootEvent(
        action: String?,
        keepAliveEnabled: () -> Boolean,
        updateSyncService: () -> Unit,
        startKeepAliveService: () -> Unit,
        onStartRefused: (RuntimeException) -> Unit = {},
    ): Boolean {
        if (!isHandledAction(action)) return false
        KeepAliveForegroundGuard.runStartSafely(
            startAction = updateSyncService,
            onRefused = onStartRefused,
        )
        if (!keepAliveEnabled()) return false
        return KeepAliveForegroundGuard.runStartSafely(
            startAction = startKeepAliveService,
            onRefused = onStartRefused,
        )
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        BootReceiverPolicy.handleBootEvent(
            action = intent.action,
            keepAliveEnabled = { UserSettings.keepAliveEnabled(context) },
            updateSyncService = { SyncRealtimeService.update(context) },
            startKeepAliveService = {
                context.startForegroundService(Intent(context, KeepAliveService::class.java))
            },
            onStartRefused = { error ->
                // Boot and package-replaced are exempt today, but a refusal or SecurityException must not crash.
                Log.w("FluidCapsuleKeepAlive", "keep-alive start refused type=${error.javaClass.simpleName}")
            },
        )
    }
}
