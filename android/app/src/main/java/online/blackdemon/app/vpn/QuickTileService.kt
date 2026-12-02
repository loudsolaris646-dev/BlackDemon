package online.blackdemon.app.vpn

import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Плитка в шторке: подключение в одно касание без открытия приложения. */
class QuickTileService : TileService() {
    private val main = Handler(Looper.getMainLooper())
    private val listener: (String) -> Unit = { main.post { refresh() } }

    override fun onStartListening() { VpnStatusBus.listen(listener); refresh() }
    override fun onStopListening() { VpnStatusBus.remove(listener) }

    override fun onClick() {
        when (VpnStatusBus.status.value) {
            "connected", "connecting" -> XrayVpnService.stop(this)
            else -> if (VpnService.prepare(this) == null && XrayVpnService.configFile(this).exists()) {
                XrayVpnService.start(this, null)
            } else {
                // нет разрешения или ключа — открываем приложение
                val i = packageManager.getLaunchIntentForPackage(packageName) ?: return
                if (Build.VERSION.SDK_INT >= 34) {
                    startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE))
                } else {
                    @Suppress("DEPRECATION")
                    startActivityAndCollapse(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
    }

    private fun refresh() {
        val t = qsTile ?: return
        t.state = if (VpnStatusBus.status.value == "connected") Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.label = "BlackDemon"
        t.updateTile()
    }
}
