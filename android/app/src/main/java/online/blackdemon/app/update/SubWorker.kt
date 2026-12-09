package online.blackdemon.app.update

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import online.blackdemon.app.data.Prefs
import online.blackdemon.app.data.Subscription
import java.util.concurrent.TimeUnit

/**
 * Подписка обновляется в фоне раз в час: новые серверы, срок и трафик уже на месте,
 * когда пользователь открывает приложение. Пользователь ничего не видит — ошибки молча пропускаются.
 */
class SubWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val sub = Subscription(applicationContext, Prefs(applicationContext))
        val link = sub.link ?: return Result.success()
        // уведомления (бот /notice) — и при закрытом приложении
        runCatching {
            online.blackdemon.app.data.Notices(Prefs(applicationContext)).fetch(link.shortId)
                .take(3).forEach { online.blackdemon.app.Notifier.show(applicationContext, it.title, it.body) }
        }
        return runCatching { sub.refresh() }.fold({ Result.success() }, { Result.retry() })
    }

    companion object {
        private const val NAME = "bd-sub-periodic"

        fun schedule(ctx: Context) {
            val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                NAME, ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<SubWorker>(15, TimeUnit.MINUTES).setConstraints(net).build(),
            )
        }
    }
}
