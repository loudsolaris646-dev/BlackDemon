package online.blackdemon.app.vpn

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.widget.RemoteViews
import online.blackdemon.app.R

/** Виджет рабочего стола: демон-кнопка — включить/выключить VPN без открытия приложения. */
class VpnWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = refresh(ctx)

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action != TOGGLE) return
        when (VpnStatusBus.status.value) {
            "connected", "connecting" -> XrayVpnService.stop(ctx)
            else -> if (VpnService.prepare(ctx) == null && XrayVpnService.configFile(ctx).exists()) {
                XrayVpnService.start(ctx, null)
            } else {
                // нет разрешения на VPN или ключа — открываем приложение
                ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.let {
                    ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
    }

    companion object {
        private const val TOGGLE = "online.blackdemon.app.WIDGET_TOGGLE"

        fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, VpnWidget::class.java))
            if (ids.isEmpty()) return
            val st = VpnStatusBus.status.value
            val v = RemoteViews(ctx.packageName, R.layout.widget_vpn)
            v.setTextViewText(R.id.w_status, when (st) { "connected" -> "Защищено"; "connecting" -> "Подключение…"; else -> "Отключено" })
            v.setTextColor(R.id.w_status, when (st) { "connected" -> 0xFF3DDC84.toInt(); "connecting" -> 0xFFFFC14D.toInt(); else -> 0xFFA9A4AA.toInt() })
            v.setInt(R.id.w_root, "setBackgroundResource", if (st == "connected") R.drawable.widget_bg_on else R.drawable.widget_bg)
            val toggle = PendingIntent.getBroadcast(ctx, 1, Intent(ctx, VpnWidget::class.java).setAction(TOGGLE),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            v.setOnClickPendingIntent(R.id.w_root, toggle)
            mgr.updateAppWidget(ids, v)
        }
    }
}
