package online.blackdemon.app.update

import android.content.Context
import android.net.ConnectivityManager
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import online.blackdemon.app.data.Updater
import java.util.concurrent.TimeUnit

/**
 * Фоновая проверка обновлений (GitHub Releases + зеркало app.blackdemon.online).
 * Wi-Fi: скачиваем и ставим сами. Мобильная сеть: только уведомление — по нажатию качаем.
 */
class UpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val force = inputData.getBoolean(KEY_FORCE, false)
        val u = Updater.check() ?: run { if (force) UpdateNotify.cancel(ctx); return Result.success() }

        if (!Updater.sameSigner(ctx, u)) { UpdateNotify.manual(ctx, u.versionName); return Result.success() }

        val metered = ctx.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
        if (metered && !force && !u.mandatory) {
            UpdateNotify.available(ctx, u.versionName, u.changelog)
            return Result.success()
        }

        var lastPct = -10
        val file = try {
            UpdateNotify.downloading(ctx, u.versionName, -1)
            Updater.download(ctx, u) { p ->
                val pct = (p * 100).toInt()
                if (pct - lastPct >= 5) { lastPct = pct; UpdateNotify.downloading(ctx, u.versionName, pct) }
            }
        } catch (e: Exception) {
            UpdateNotify.cancel(ctx)
            return if (runAttemptCount < 3) Result.retry() else { UpdateNotify.failed(ctx, e.message ?: "Ошибка загрузки"); Result.failure() }
        }
        val cert = Updater.apkCert(ctx, file)
        if (cert.isNotEmpty() && cert != Updater.installedCert(ctx)) {
            file.delete(); UpdateNotify.manual(ctx, u.versionName); return Result.success()
        }
        UpdateNotify.cancel(ctx)
        if (!ctx.packageManager.canRequestPackageInstalls()) { UpdateNotify.allowInstalls(ctx); return Result.success() }
        return runCatching { Updater.install(ctx, file, interactive = false); Result.success() }
            .getOrElse { UpdateNotify.failed(ctx, it.message ?: "Ошибка установки"); Result.failure() }
    }

    companion object {
        private const val KEY_FORCE = "force"
        private const val PERIODIC = "bd-update-periodic"
        private const val ONCE = "bd-update-once"

        private val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** В фоне каждые 15 минут (минимум Android для WorkManager) + проверка при запуске приложения. */
        fun schedule(ctx: Context) {
            val wm = WorkManager.getInstance(ctx)
            wm.enqueueUniquePeriodicWork(
                PERIODIC, ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<UpdateWorker>(15, TimeUnit.MINUTES).setConstraints(net).build(),
            )
            wm.enqueueUniqueWork(
                ONCE, ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<UpdateWorker>().setConstraints(net).setInitialDelay(20, TimeUnit.SECONDS).build(),
            )
        }

        /** Обновить сейчас. force — качать и на мобильной сети (нажатие на уведомление). */
        fun now(ctx: Context, force: Boolean = true) {
            WorkManager.getInstance(ctx).enqueueUniqueWork(
                ONCE, if (force) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<UpdateWorker>().setConstraints(net).setInputData(workDataOf(KEY_FORCE to force)).build(),
            )
        }
    }
}
