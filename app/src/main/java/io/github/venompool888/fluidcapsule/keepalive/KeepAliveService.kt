package io.github.venompool888.fluidcapsule.keepalive

import android.app.Notification
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.publisher.NotificationFactory

internal object KeepAliveForegroundGuard {
    const val FOREGROUND_SERVICE_TYPE: Int = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE

    /**
     * Executes [startAction] and converts background-start / permission refusals
     * ([IllegalStateException], [SecurityException]) into a graceful `false` result
     * instead of crashing the process.
     */
    fun runStartSafely(
        startAction: () -> Unit,
        onRefused: (RuntimeException) -> Unit = {},
    ): Boolean {
        return try {
            startAction()
            true
        } catch (error: IllegalStateException) {
            onRefused(error)
            false
        } catch (error: SecurityException) {
            onRefused(error)
            false
        }
    }
}

class KeepAliveService : Service() {
    private var startRefused = false

    override fun onCreate() {
        super.onCreate()
        NotificationFactory.ensureChannels(this)
        val notification = NotificationFactory.applyServiceBranding(
            Notification.Builder(this, NotificationFactory.KEEP_ALIVE_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_capsule)
                .setContentTitle(getString(R.string.keepalive_notif_title))
                .setContentText(getString(R.string.keepalive_notif_text))
                .setCategory(Notification.CATEGORY_SERVICE)
                .setOngoing(true)
                .setOnlyAlertOnce(true),
        ).build()
        val started = KeepAliveForegroundGuard.runStartSafely(
            startAction = {
                startForeground(
                    NotificationFactory.KEEP_ALIVE_NOTIFICATION_ID,
                    notification,
                    KeepAliveForegroundGuard.FOREGROUND_SERVICE_TYPE,
                )
            },
            onRefused = { error ->
                // Android 12+/14+ can refuse foreground starts via IllegalStateException or SecurityException.
                // Stop gracefully instead of crashing the process.
                Log.w(TAG, "foreground start refused type=${error.javaClass.simpleName}")
            },
        )
        if (!started) {
            startRefused = true
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (startRefused) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "FluidCapsuleKeepAlive"
    }
}
