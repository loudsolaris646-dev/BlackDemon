package online.blackdemon.app.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import online.blackdemon.app.R
import online.blackdemon.app.core.BD
import online.blackdemon.app.ui.MainActivity

/** Уведомления об обновлении приложения. */
object UpdateNotify {
    private const val CHANNEL = "updates"
    const val ID = 7701

    fun init(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Обновления приложения", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun canPost(ctx: Context) = android.os.Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun post(ctx: Context, title: String, text: String, tap: PendingIntent?, progress: Int? = null, ongoing: Boolean = false) {
        if (!canPost(ctx)) return
        val b = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
        tap?.let { b.setContentIntent(it) }
        progress?.let { b.setProgress(100, it, it < 0) }
        ctx.getSystemService(NotificationManager::class.java).notify(ID, b.build())
    }

    fun cancel(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).cancel(ID)

    private fun openApp(ctx: Context) =
        PendingIntent.getActivity(ctx, 11, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    /** Нажатие запускает загрузку и установку прямо сейчас. */
    private fun updateNow(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 12, Intent(ctx, InstallReceiver::class.java).setAction(InstallReceiver.ACTION_UPDATE_NOW),
        PendingIntent.FLAG_IMMUTABLE,
    )

    fun available(ctx: Context, version: String, changelog: String) =
        post(ctx, "Доступна версия $version", changelog.ifBlank { "Нажмите, чтобы обновить BlackDemon" }, updateNow(ctx))

    fun downloading(ctx: Context, version: String, pct: Int) =
        post(ctx, "Загружаем обновление $version", if (pct >= 0) "$pct%" else "Подготовка…", null, pct, ongoing = true)

    fun confirm(ctx: Context, confirmIntent: Intent) = post(
        ctx, "Обновление готово", "Нажмите, чтобы установить новую версию BlackDemon",
        PendingIntent.getActivity(ctx, 13, confirmIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
    )

    fun allowInstalls(ctx: Context) = post(
        ctx, "Обновление готово", "Разрешите BlackDemon устанавливать обновления — нажмите здесь",
        PendingIntent.getActivity(
            ctx, 14,
            Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")),
            PendingIntent.FLAG_IMMUTABLE,
        ),
    )

    /** Ключ подписи новой сборки другой — поверх не встанет, нужна ручная переустановка с сайта. */
    fun manual(ctx: Context, version: String) = post(
        ctx, "Доступна версия $version", "Откройте сайт и установите новую версию вручную",
        PendingIntent.getActivity(ctx, 15, Intent(Intent.ACTION_VIEW, Uri.parse(BD.APP_SITE)), PendingIntent.FLAG_IMMUTABLE),
    )

    fun updated(ctx: Context, version: String) = post(ctx, "BlackDemon обновлён", "Установлена версия $version", openApp(ctx))

    fun failed(ctx: Context, msg: String) = post(ctx, "Не удалось обновить", msg, openApp(ctx))
}
