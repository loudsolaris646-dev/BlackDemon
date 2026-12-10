package online.layersync.blackdemon.vpn

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.flow.MutableStateFlow
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import online.layersync.blackdemon.MainActivity
import online.layersync.blackdemon.R
import online.layersync.blackdemon.data.Store
import java.io.File
import java.net.InetAddress

enum class Status { OFF, CONNECTING, ON }

object VpnState {
    val status = MutableStateFlow(Status.OFF)
    val since = MutableStateFlow(0L)
    val error = MutableStateFlow("")
}

class BlackDemonVpnService : VpnService() {
    companion object {
        const val ACTION_STOP = "online.layersync.blackdemon.STOP"
        private const val CHANNEL = "vpn"
        private const val NOTE_ID = 7
    }

    private var iface: ParcelFileDescriptor? = null
    private var core: CoreController? = null
    private var stopping = false

    private val handler = object : CoreCallbackHandler {
        override fun startup(): Long = 0
        override fun shutdown(): Long = 0
        override fun onEmitStatus(l: Long, s: String?): Long = 0
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopVpn()
            return START_NOT_STICKY
        }
        val link = intent?.getStringExtra("link")
        if (link.isNullOrBlank()) {
            stopVpn()
            return START_NOT_STICKY
        }
        startForegroundNote()
        startVpn(link)
        return START_STICKY
    }

    private fun startForegroundNote() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "BlackDemon", NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val note = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_demon)
            .setContentTitle("BlackDemon")
            .setContentText("Xray подключён")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTE_ID, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTE_ID, note)
        }
    }

    private fun startVpn(link: String) {
        VpnState.error.value = ""
        val pinned = XrayConfig.pinServer(link)
        val store = Store(this)
        if (store.route == "whitelist" && store.whitelist.isEmpty()) {
            VpnState.status.value = Status.OFF
            VpnState.error.value = "WhiteList пуст. Отметь приложения под кнопкой — сеть не отключаю."
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        val cellular = store.net == "lte" || (store.net != "wifi" && onCellular())
        val mtu = if (cellular) 1280 else 1420
        val config = try {
            XrayConfig.build(pinned, mtu = mtu, blockQuic = cellular, ruDirect = store.route == "ru")
        } catch (e: Throwable) {
            // Конфиг битый — VPN не поднимаем, иначе на пару секунд пропадает мобильная сеть.
            VpnState.status.value = Status.OFF
            VpnState.error.value = e.message ?: "Не удалось собрать конфиг"
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        VpnState.status.value = Status.CONNECTING
        try {
            stopCore()
            try { iface?.close() } catch (_: Throwable) {}
            iface = null
            copyCoreAssets()
            val builder = Builder()
                .setSession("BlackDemon")
                .setMtu(mtu)
                .addAddress("10.7.0.1", 30)
                .addRoute("0.0.0.0", 0)
                .addDnsServer("1.1.1.1")
                .addDnsServer("8.8.8.8")
            if (Build.VERSION.SDK_INT >= 29) builder.setMetered(false)
            XrayConfig.serverIp(pinned)?.let { ip ->
                if (Build.VERSION.SDK_INT >= 33) excludeServer(builder, ip)
            }
            if (store.route == "whitelist") {
                store.whitelist.filter { it != packageName }.forEach { pkg ->
                    try {
                        builder.addAllowedApplication(pkg)
                    } catch (_: PackageManager.NameNotFoundException) {
                    }
                }
            } else {
                builder.addDisallowedApplication(packageName)
                store.bypass.forEach { pkg ->
                    try {
                        builder.addDisallowedApplication(pkg)
                    } catch (_: PackageManager.NameNotFoundException) {
                    }
                }
            }
            iface = builder.establish() ?: error("нет разрешения VPN")
            Libv2ray.initCoreEnv(filesDir.absolutePath, "")
            core = Libv2ray.newCoreController(handler)
            core!!.startLoop(config, iface!!.fd)
            VpnState.since.value = System.currentTimeMillis()
            VpnState.status.value = Status.ON
        } catch (e: Throwable) {
            Log.e("BlackDemon", "start failed", e)
            VpnState.error.value = e.message ?: "Xray не запустился"
            stopVpn()
        }
    }

    @RequiresApi(33)
    private fun excludeServer(builder: Builder, ip: String) {
        builder.excludeRoute(IpPrefix(InetAddress.getByName(ip), 32))
    }

    private fun onCellular(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return true
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
    }

    private fun copyCoreAssets() {
        for (name in listOf("geoip.dat", "geosite.dat")) {
            val out = File(filesDir, name)
            if (out.exists() && out.length() > 1000) continue
            assets.open(name).use { input -> out.outputStream().use { input.copyTo(it) } }
        }
    }

    private fun stopCore() {
        try {
            core?.stopLoop()
        } catch (_: Throwable) {
        }
        core = null
    }

    private fun stopVpn() {
        if (stopping) return
        stopping = true
        stopCore()
        try {
            iface?.close()
        } catch (_: Throwable) {
        }
        iface = null
        VpnState.since.value = 0L
        VpnState.status.value = Status.OFF
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        stopping = false
    }

    override fun onRevoke() {
        stopVpn()
    }

    override fun onDestroy() {
        if (VpnState.status.value != Status.OFF) stopVpn()
        super.onDestroy()
    }
}
