package online.blackdemon.app.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import online.blackdemon.app.BuildConfig

/** Результат установки обновления и запуск обновления по нажатию на уведомление. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            ACTION_UPDATE_NOW -> UpdateWorker.now(ctx)
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                // VPN после обновления сам не включаем — пользователь подключается сам
                ctx.getSharedPreferences("vpn", Context.MODE_PRIVATE).edit().putBoolean("on", false).apply()
                UpdateNotify.updated(ctx, BuildConfig.VERSION_NAME)
                UpdateWorker.schedule(ctx)
            }
            ACTION -> onStatus(ctx, intent)
        }
    }

    private fun onStatus(ctx: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm: Intent = (if (Build.VERSION.SDK_INT >= 33)
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val foreground = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                if (foreground || intent.getBooleanExtra(EXTRA_INTERACTIVE, false)) {
                    runCatching { ctx.startActivity(confirm) }.onFailure { UpdateNotify.confirm(ctx, confirm) }
                } else {
                    UpdateNotify.confirm(ctx, confirm)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit // процесс перезапустится, «обновлено» покажет MY_PACKAGE_REPLACED
            PackageInstaller.STATUS_FAILURE_ABORTED -> Unit // пользователь отменил
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                UpdateNotify.failed(ctx, "Установите новую версию с сайта app.blackdemon.online")
            else -> {
                Log.w("BlackDemon", "update install: $status ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                UpdateNotify.failed(ctx, "Попробуем ещё раз позже")
            }
        }
    }

    companion object {
        const val ACTION = "online.blackdemon.app.INSTALL_STATUS"
        const val ACTION_UPDATE_NOW = "online.blackdemon.app.UPDATE_NOW"
        const val EXTRA_INTERACTIVE = "interactive"
    }
}
