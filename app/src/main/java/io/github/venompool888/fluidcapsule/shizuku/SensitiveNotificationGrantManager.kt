package io.github.venompool888.fluidcapsule.shizuku

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import io.github.venompool888.fluidcapsule.BuildConfig
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.settings.AppLocaleBucket
import io.github.venompool888.fluidcapsule.settings.activeLocale
import io.github.venompool888.fluidcapsule.settings.appLocaleBucket
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.util.Locale

enum class ShizukuAvailability {
    NOT_INSTALLED,
    NOT_RUNNING,
    UNSUPPORTED_VERSION,
    PERMISSION_REQUIRED,
    READY,
}

sealed interface SensitiveGrantOutcome {
    data class Granted(val listenerRebound: Boolean) : SensitiveGrantOutcome
    data class Failed(val message: String) : SensitiveGrantOutcome
}

object SensitiveNotificationGrantManager {
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    const val SHIZUKU_WEBSITE_URL = "https://shizuku.rikka.app/"
    const val REQUEST_CODE_SHIZUKU_PERMISSION = 1048
    private const val SERVICE_TIMEOUT_MS = 10_000L

    fun resolveShizukuAvailability(
        installed: Boolean,
        binderAlive: Boolean,
        preV11: Boolean,
        permissionGranted: Boolean,
    ): ShizukuAvailability = when {
        !installed -> ShizukuAvailability.NOT_INSTALLED
        !binderAlive -> ShizukuAvailability.NOT_RUNNING
        preV11 -> ShizukuAvailability.UNSUPPORTED_VERSION
        !permissionGranted -> ShizukuAvailability.PERMISSION_REQUIRED
        else -> ShizukuAvailability.READY
    }

    fun buildAdbGrantCommand(
        packageName: String = SensitiveNotificationGrantUserService.APP_PACKAGE,
        listenerComponent: String = SensitiveNotificationGrantUserService.LISTENER_COMPONENT,
    ): String = buildString {
        append("adb shell cmd appops set ")
        append(packageName)
        append(" RECEIVE_SENSITIVE_NOTIFICATIONS allow\n")
        append("adb shell cmd notification disallow_listener ")
        append(listenerComponent)
        append('\n')
        append("adb shell cmd notification allow_listener ")
        append(listenerComponent)
    }

    fun parseGrantServiceResult(
        raw: String?,
        locale: Locale = Locale.ENGLISH,
    ): SensitiveGrantOutcome {
        val bucket = locale.appLocaleBucket()
        val value = raw?.trim().orEmpty()
        return when {
            value == SensitiveNotificationGrantUserService.RESULT_OK_REBOUND ->
                SensitiveGrantOutcome.Granted(listenerRebound = true)
            value == SensitiveNotificationGrantUserService.RESULT_OK_APPOPS_ONLY ->
                SensitiveGrantOutcome.Granted(listenerRebound = false)
            value.startsWith("ERROR:") -> {
                val detail = value.removePrefix("ERROR:").ifBlank {
                    when (bucket) {
                        AppLocaleBucket.ZH -> "执行命令失败"
                        AppLocaleBucket.RU -> "Ошибка выполнения команды"
                        AppLocaleBucket.EN -> "Command failed"
                    }
                }
                SensitiveGrantOutcome.Failed(detail)
            }
            else -> SensitiveGrantOutcome.Failed(
                when (bucket) {
                    AppLocaleBucket.ZH -> "Shizuku 服务返回了异常结果"
                    AppLocaleBucket.RU -> "Неожиданный ответ службы Shizuku"
                    AppLocaleBucket.EN -> "Unexpected response from Shizuku service"
                },
            )
        }
    }

    fun checkAvailability(context: Context): ShizukuAvailability {
        val installed = isPackageInstalled(context, SHIZUKU_PACKAGE)
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            return resolveShizukuAvailability(
                installed = installed,
                binderAlive = false,
                preV11 = false,
                permissionGranted = false,
            )
        }
        val preV11 = runCatching { Shizuku.isPreV11() }.getOrDefault(false)
        val permissionGranted = if (!preV11) {
            runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }
                .getOrDefault(false)
        } else {
            false
        }
        return resolveShizukuAvailability(
            installed = installed || binderAlive,
            binderAlive = true,
            preV11 = preV11,
            permissionGranted = permissionGranted,
        )
    }

    fun requestShizukuPermission(): Boolean =
        runCatching {
            if (!Shizuku.pingBinder() || Shizuku.isPreV11()) return false
            Shizuku.requestPermission(REQUEST_CODE_SHIZUKU_PERMISSION)
            true
        }.getOrDefault(false)

    suspend fun grantViaShizuku(context: Context): SensitiveGrantOutcome {
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            return SensitiveGrantOutcome.Failed(context.getString(R.string.shizuku_err_not_running))
        }
        val preV11 = runCatching { Shizuku.isPreV11() }.getOrDefault(false)
        if (preV11) {
            return SensitiveGrantOutcome.Failed(context.getString(R.string.shizuku_err_unsupported))
        }
        val granted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (!granted) {
            return SensitiveGrantOutcome.Failed(context.getString(R.string.shizuku_err_no_permission))
        }

        val args = Shizuku.UserServiceArgs(
            ComponentName(
                context.packageName,
                SensitiveNotificationGrantUserService::class.java.name,
            ),
        )
            .daemon(false)
            .processNameSuffix("shizuku_grant")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)

        val serviceDeferred = CompletableDeferred<ISensitiveNotificationGrantService>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                val proxy = ISensitiveNotificationGrantService.Stub.asInterface(service)
                if (proxy != null) {
                    serviceDeferred.complete(proxy)
                } else {
                    serviceDeferred.completeExceptionally(
                        IllegalStateException(context.getString(R.string.shizuku_err_connect)),
                    )
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                if (!serviceDeferred.isCompleted) {
                    serviceDeferred.completeExceptionally(
                        IllegalStateException(context.getString(R.string.shizuku_err_disconnected)),
                    )
                }
            }
        }

        return withTimeoutOrNull(SERVICE_TIMEOUT_MS) {
            try {
                withContext(Dispatchers.IO) {
                    Shizuku.bindUserService(args, connection)
                    val service = serviceDeferred.await()
                    parseGrantServiceResult(
                        service.grantSensitiveNotifications(),
                        locale = context.activeLocale(),
                    )
                }
            } catch (t: Throwable) {
                SensitiveGrantOutcome.Failed(t.message.orEmpty().ifBlank { t.javaClass.simpleName })
            } finally {
                withContext(NonCancellable) {
                    runCatching { Shizuku.unbindUserService(args, connection, true) }
                }
            }
        } ?: SensitiveGrantOutcome.Failed(context.getString(R.string.shizuku_err_timeout))
    }

    fun openShizukuApp(context: Context): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
            ?: return false
        return startActivitySafely(context, launchIntent)
    }

    fun openShizukuWebsite(context: Context): Boolean =
        startActivitySafely(context, Intent(Intent.ACTION_VIEW, Uri.parse(SHIZUKU_WEBSITE_URL)))

    private fun isPackageInstalled(context: Context, packageName: String): Boolean =
        runCatching {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= 33) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)

    private fun startActivitySafely(context: Context, intent: Intent): Boolean {
        val launchIntent = if (context is Activity) {
            intent
        } else {
            Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(launchIntent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
