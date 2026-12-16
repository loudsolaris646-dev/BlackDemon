package online.layersync.blackdemon.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat

class VpnNotificationHelper(private val context: Context) {

    fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Состояние VPN",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Постоянное уведомление о защищённом соединении"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun build(
        connected: Boolean,
        serverName: String,
        duration: String,
        openIntent: PendingIntent,
        disconnectIntent: PendingIntent
    ) = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_sys_vpn_pptp)
        .setContentTitle(if (connected) "BlackDemon защищает" else "VPN отключён")
        .setContentText(if (connected) "$serverName · $duration" else "Соединение не активно")
        .setContentIntent(openIntent)
        .setOngoing(connected)
        .setOnlyAlertOnce(true)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .apply {
            if (connected) {
                addAction(0, "Отключить", disconnectIntent)
            }
        }
        .build()

    fun show(notification: android.app.Notification) {
        context.getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, notification)
    }

    companion object {
        const val CHANNEL_ID = "vpn_status"
        const val NOTIFICATION_ID = 1001
    }
}
