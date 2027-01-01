package online.layersync.blackdemon

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import online.layersync.blackdemon.data.Api
import online.layersync.blackdemon.data.Parse
import online.layersync.blackdemon.data.Store
import java.util.concurrent.TimeUnit

/** Раз в час проверяет новости, уведомления кабинета и новую версию, когда приложение закрыто. */
class NewsWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val store = Store(applicationContext)
        val api = Api({ store.token }, store.deviceId)
        runCatching {
            val body = api.get("/api/v1/news"); val news = Parse.news(body)
            val seen = maxOf(store.long("news_pushed"), store.long("news_seen"))
            if (seen > 0) news.filter { it.id > seen }.take(3).forEach { push(1000 + it.id.toInt(), it.title.ifBlank { "Новости BlackDemon" }, it.text, "news") }
            store.cache("news", body)
            news.maxOfOrNull { it.id }?.let { store.long("news_pushed", maxOf(seen, it)) }
        }
        if (store.token.isNotBlank()) runCatching {
            val after = maxOf(store.long("notice_pushed"), store.long("notice_seen"))
            val fresh = Parse.notices(api.get("/api/v1/notices?after=$after"))
            if (after > 0) fresh.takeLast(3).forEach { push(100_000 + it.id.toInt(), it.title, it.body, "notices") }
            fresh.maxOfOrNull { it.id }?.let { store.long("notice_pushed", it) }
        }
        runCatching {
            val body = api.manifest(); val r = Parse.release(body)
            store.cache("release", body)
            if (r != null && r.code > BuildConfig.VERSION_CODE && store.long("release_pushed") < r.code) {
                push(5, "Доступна версия ${r.name}", r.notes.ifBlank { "Откройте приложение, чтобы обновить" }, "updates")
                store.long("release_pushed", r.code.toLong())
            }
        }
        return Result.success()
    }

    private fun push(id: Int, title: String, text: String, tab: String) {
        val c = applicationContext
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = c.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("news", "Новости и обновления", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(c, id, Intent(c, MainActivity::class.java).putExtra("tab", tab), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(id, NotificationCompat.Builder(c, "news").setSmallIcon(R.drawable.ic_demon).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).build())
    }

    companion object {
        fun schedule(ctx: Context) {
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("news", ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<NewsWorker>(1, TimeUnit.HOURS)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
        }
    }
}
