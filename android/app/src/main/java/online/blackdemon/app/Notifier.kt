package online.blackdemon.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import online.blackdemon.app.ui.MainActivity

/** Системные уведомления (новости, продление, переключение страны). */
object Notifier {
    private const val CHANNEL = "news_live"   // важность HIGH — всплывающие уведомления поверх экрана
    private const val STATUS = "status"
    private val lastAt = HashMap<String, Long>()

    fun init(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.deleteNotificationChannel("news")  // старый канал без всплывающих окон
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Уведомления BlackDemon", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Новости, обновления, подписка — всплывающим окном в режиме онлайн"
            enableVibration(true)
        })
        nm.createNotificationChannel(NotificationChannel(STATUS, "Состояние соединения", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Смена транспорта, доступность стран, сбои подключения"
        })
    }

    /**
     * Уведомление о состоянии соединения. Одинаковые события ([key]) — не чаще раза в [minGapMs],
     * у каждого ключа своё место в шторке (новое заменяет старое, а не копится).
     */
    fun status(ctx: Context, key: String, title: String, body: String, minGapMs: Long = 180_000) {
        if (!ctx.getSharedPreferences("bd", Context.MODE_PRIVATE).getBoolean("notify_status", true)) return
        val now = System.currentTimeMillis()
        synchronized(lastAt) {
            if (now - (lastAt[key] ?: 0) < minGapMs) return
            lastAt[key] = now
        }
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(ctx, 3, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, STATUS)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(2000 + (key.hashCode() and 0x3FF), n)
    }

    fun show(ctx: Context, title: String, body: String) {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(ctx, 2, Intent(ctx, MainActivity::class.java).putExtra("open", "notices"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), n)
    }
}
