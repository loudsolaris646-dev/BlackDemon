package online.layersync.blackdemon.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import online.layersync.blackdemon.MainActivity
import online.layersync.blackdemon.R
import online.layersync.blackdemon.data.Api
import online.layersync.blackdemon.data.ApiError
import online.layersync.blackdemon.data.Server
import online.layersync.blackdemon.data.Servers
import online.layersync.blackdemon.data.Store
import online.layersync.blackdemon.data.placeOf
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress

enum class Status { OFF, CONNECTING, ON, RECONNECTING, NO_NETWORK }

data class VpnInfo(val status: Status = Status.OFF, val since: Long = 0L, val place: String = "", val pingMs: Long = 0L)

object VpnState {
    val info = MutableStateFlow(VpnInfo())
    val error = MutableStateFlow("")
}

/**
 * Держит соединение, пока пользователь не выключит его сам.
 * Статус «подключено» ставится только после запроса, который прошёл через туннель.
 */
class BlackDemonVpnService : VpnService() {
    companion object {
        private const val ACTION_START = "blackdemon.START"
        private const val ACTION_STOP = "blackdemon.STOP"
        private const val CHANNEL = "vpn"
        private const val NOTE_ID = 7
        private const val TAG = "BlackDemon"
        private val PROBES = listOf("https://www.gstatic.com/generate_204", "https://cp.cloudflare.com/generate_204")

        fun start(ctx: Context) = ContextCompat.startForegroundService(ctx, Intent(ctx, BlackDemonVpnService::class.java).setAction(ACTION_START))
        fun stop(ctx: Context) {
            Store(ctx).wanted = false
            if (VpnState.info.value.status != Status.OFF) ctx.startService(Intent(ctx, BlackDemonVpnService::class.java).setAction(ACTION_STOP))
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var store: Store
    private lateinit var watcher: NetWatcher
    private var job: Job? = null
    private var iface: ParcelFileDescriptor? = null
    private var core: CoreController? = null
    private val wake = MutableStateFlow(0)
    private val failed = HashMap<String, Long>()
    private var pingMs = 0L

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) { wake.value++ }   // экран включили: сразу проверить туннель
    }
    private val handler = object : CoreCallbackHandler {
        override fun startup(): Long = 0
        override fun shutdown(): Long = 0
        override fun onEmitStatus(l: Long, s: String?): Long = 0
    }

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        watcher = NetWatcher(this).also { it.start() }
        ContextCompat.registerReceiver(this, screen, IntentFilter(Intent.ACTION_SCREEN_ON), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    /** intent == null: систему перезапустила службу. SERVICE_INTERFACE: включён «Постоянный VPN». */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { store.wanted = false; shutdown(); return START_NOT_STICKY }
        foreground()
        val restore = intent == null
        if (restore && !store.wanted) { shutdown(); return START_NOT_STICKY }
        store.wanted = true
        VpnState.error.value = ""
        val old = job
        job = scope.launch {
            old?.cancelAndJoin()
            try { session() } catch (e: CancellationException) { throw e } catch (e: Throwable) {
                Log.e(TAG, "session", e); fail(if (e is IllegalStateException) e.message ?: "" else "Не удалось запустить VPN. Попробуйте ещё раз")
            }
        }
        return START_STICKY
    }

    private suspend fun session() {
        if (store.appMode == "only" && store.only.none { installed(it) }) return fail("Выберите приложения, которые должны работать через VPN")
        publish(Status.CONNECTING)
        prepareCore()
        var servers = store.links.mapNotNull { Servers.one(it) }
        if (servers.isEmpty()) servers = refresh() ?: return fail(VpnState.error.value.ifBlank { "Сначала добавьте подписку" })
        var attempt = 0
        var everOn = false
        while (scope.isActive) {
            val net = watcher.net.value ?: withTimeoutOrNull(1_500) { watcher.net.filterNotNull().first() } ?: run {
                publish(Status.NO_NETWORK)
                watcher.net.filterNotNull().first()
            }
            delay(if (everOn) 700 else 0)          // при смене сети адреса приходят по частям
            if (watcher.net.value != net) continue
            publish(if (everOn) Status.RECONNECTING else Status.CONNECTING)
            setUnderlyingNetworks(watcher.network?.let { arrayOf(it) })

            val route = pick(servers, net)
            val ok = route != null && launchCore(route, net) && verify(net)
            if (ok) {
                attempt = 0; everOn = true
                store.rememberRoute(net.key, route!!.id)
                failed.remove(route.id)
                publish(Status.ON, placeOf(route.server.name).title)
                val why = watch(net)
                Log.i(TAG, "reconnect: $why")
                if (why == "dead") failed[route.id] = System.currentTimeMillis()
                continue
            }
            if (watcher.net.value != net) continue
            route?.let { failed[it.id] = System.currentTimeMillis() }
            publish(if (everOn) Status.RECONNECTING else Status.CONNECTING)
            // Ни один маршрут не отвечает: возможно, серверы поменялись. Подписку обновляем не чаще раза в две попытки.
            if (attempt % 2 == 0) {
                refresh()?.let { servers = it }
                if (!store.wanted) return fail(VpnState.error.value)
            }
            val seen = wake.value
            withTimeoutOrNull(RoutePolicy.backoff(attempt++)) {
                combine(watcher.net, wake) { n, w -> n != net || w != seen }.first { it }
            }
        }
    }

    /** Выбор маршрута настоящим запросом через сервер, а не пингом порта: порт может отвечать, а данные не идти. */
    private suspend fun pick(servers: List<Server>, net: Net): Route? {
        val now = System.currentTimeMillis()
        failed.entries.removeAll { now - it.value > 10 * 60_000 }
        val all = RoutePolicy.order(servers, net, store.place, store.goodRoute(net.key), failed.keys).take(8)
        return RoutePolicy.race(scope, all, stagger = 2_500, timeout = 25_000) { r ->
            Libv2ray.measureOutboundDelay(config(r, net), PROBES[0])
        }
    }

    private fun config(r: Route, net: Net): String =
        XrayConfig.build(r.server.link, resolve(r.server.host), net.cellular, store.ruDirect, r.packetUp)

    /** Последний известный адрес выручает, когда DNS оператора не отвечает. */
    private fun resolve(host: String): String? {
        if (host.split('.').let { p -> p.size == 4 && p.all { it.toIntOrNull() in 0..255 } }) return host
        val n = watcher.network
        val ip = runCatching {
            (n?.getAllByName(host) ?: InetAddress.getAllByName(host)).firstOrNull { it is Inet4Address }?.hostAddress
        }.getOrNull()
        if (ip != null) store.cacheIp(host, ip)
        return ip ?: store.cachedIp(host).ifBlank { null }
    }

    private fun launchCore(r: Route, net: Net): Boolean = try {
        val cfg = config(r, net)
        stopCore()
        // Новый интерфейс создаётся до закрытия старого: трафик не уходит мимо VPN во время переподключения
        val old = iface
        val fresh = tun(net).establish() ?: error("Нет разрешения на VPN. Включите его ещё раз")
        iface = fresh
        runCatching { old?.close() }
        core = Libv2ray.newCoreController(handler).also { it.startLoop(cfg, fresh.fd) }
        true
    } catch (e: IllegalStateException) { throw e } catch (e: Exception) { Log.e(TAG, "core", e); false }

    private fun tun(net: Net): Builder {
        val b = Builder().setSession("BlackDemon").setMtu(XrayConfig.mtu(net.cellular))
            .addAddress("10.7.0.1", 30).addRoute("0.0.0.0", 0).addDnsServer("1.1.1.1").addDnsServer("8.8.8.8")
            .setConfigureIntent(openApp())
        if (Build.VERSION.SDK_INT >= 29) b.setMetered(false)   // наследовать тарификацию настоящей сети
        watcher.network?.let { b.setUnderlyingNetworks(arrayOf(it)) }
        if (store.appMode == "only") store.only.filter { it != packageName }.forEach { runCatching { b.addAllowedApplication(it) } }
        else {
            b.addDisallowedApplication(packageName)
            if (store.appMode == "bypass") store.bypass.forEach { runCatching { b.addDisallowedApplication(it) } }
        }
        return b
    }

    private suspend fun verify(net: Net): Boolean {
        repeat(2) { i ->
            if (probe(PROBES[i])) return true
            if (watcher.net.value != net) return false
        }
        return false
    }

    /** Ждёт причину переподключения: «net» — сменилась сеть, «dead» — туннель не пропускает запросы, «core» — ядро остановилось. */
    private suspend fun watch(net: Net): String {
        while (true) {
            val seen = wake.value
            val on = getSystemService(PowerManager::class.java).isInteractive
            val changed = withTimeoutOrNull(RoutePolicy.probeEvery(net, on)) {
                combine(watcher.net, wake) { n, w -> if (n != net) 1 else if (w != seen) 2 else 0 }.first { it != 0 }
            }
            if (changed == 1) return "net"
            if (core?.isRunning != true) return "core"
            if (probe(PROBES[0])) { VpnState.info.value = VpnState.info.value.copy(pingMs = pingMs); continue }
            if (watcher.net.value != net) return "net"
            delay(1_500)
            if (!probe(PROBES[1])) return if (watcher.net.value != net) "net" else "dead"
        }
    }

    /** Вызов ядра нельзя прервать, поэтому ждём его отдельно и не дольше 8 секунд. */
    private suspend fun probe(url: String): Boolean {
        val c = core ?: return false
        val d = scope.async { runCatching { c.measureDelay(url) }.getOrDefault(-1L) }
        val ms = withTimeoutOrNull(8_000) { d.await() } ?: -1L
        if (ms >= 0) pingMs = ms
        return ms >= 0
    }

    private suspend fun refresh(): List<Server>? = try {
        val s = Api({ store.token }, store.deviceId).subscription(store.subUrl)
        store.links = s.servers.map { it.link }; store.userInfo = s.userInfo; store.linksAt = System.currentTimeMillis()
        s.servers
    } catch (e: CancellationException) { throw e } catch (e: ApiError) {
        if (e.code == 403 || e.code == 404) { VpnState.error.value = e.message ?: ""; store.wanted = false }
        null
    } catch (e: Exception) { null }

    private fun prepareCore() {
        for (name in listOf("geoip.dat", "geosite.dat")) {
            val out = File(filesDir, name)
            val mark = packageManager.getPackageInfo(packageName, 0).lastUpdateTime
            if (out.length() > 1000 && out.lastModified() >= mark) continue
            val tmp = File(filesDir, "$name.tmp")
            assets.open(name).use { i -> tmp.outputStream().use { i.copyTo(it) } }
            tmp.renameTo(out)
        }
        Libv2ray.initCoreEnv(filesDir.absolutePath, "")
    }

    private fun installed(pkg: String) = try { packageManager.getPackageInfo(pkg, 0); true } catch (_: PackageManager.NameNotFoundException) { false }

    private fun stopCore() { runCatching { core?.stopLoop() }; core = null }

    private fun fail(text: String) {
        store.wanted = false
        VpnState.error.value = text.ifBlank { "VPN остановлен" }
        scope.launch { shutdown() }
    }

    private fun shutdown() {
        val j = job; job = null
        VpnState.info.value = VpnInfo()
        scope.launch {
            j?.cancelAndJoin()
            if (job != null) return@launch           // уже включили снова
            stopCore()
            runCatching { iface?.close() }; iface = null
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun publish(s: Status, place: String = VpnState.info.value.place) {
        val old = VpnState.info.value
        VpnState.info.value = VpnInfo(s, if (s == Status.ON && old.since == 0L) System.currentTimeMillis() else old.since, place, if (s == Status.ON) pingMs else 0)
        getSystemService(NotificationManager::class.java).notify(NOTE_ID, note(s, place))
    }

    private fun openApp() = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    private fun note(s: Status, place: String): Notification {
        val stop = PendingIntent.getService(this, 1, Intent(this, BlackDemonVpnService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_demon).setContentTitle("BlackDemon")
            .setContentText(when (s) {
                Status.ON -> if (place.isBlank()) "Подключено" else "Подключено · $place"
                Status.NO_NETWORK -> "Ждём интернет, подключимся сами"
                Status.RECONNECTING -> "Восстанавливаем соединение"
                else -> "Подключаемся"
            })
            .setContentIntent(openApp()).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
            .addAction(0, "Отключить", stop).build()
    }

    private fun foreground() {
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Состояние VPN", NotificationManager.IMPORTANCE_LOW))
        val n = note(Status.CONNECTING, "")
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(NOTE_ID, n)
    }

    override fun onRevoke() { store.wanted = false; shutdown() }

    override fun onDestroy() {
        watcher.stop()
        runCatching { unregisterReceiver(screen) }
        scope.cancel()
        stopCore(); runCatching { iface?.close() }; iface = null
        VpnState.info.value = VpnInfo()
        super.onDestroy()
    }
}
