package online.blackdemon.app.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import online.blackdemon.app.R
import online.blackdemon.app.ui.MainActivity
import java.io.File

/**
 * VPN на ядре Xray-core (AndroidLibXrayLite, libv2ray.aar) + hev-socks5-tunnel.
 *
 * Схема: приложения → TUN → hev-socks5-tunnel → SOCKS 127.0.0.1:10808 → Xray → сервер.
 * Само приложение исключено из VPN (addDisallowedApplication) — поэтому соединения
 * Xray к серверам и замеры пинга идут напрямую, без петли через туннель.
 */
class XrayVpnService : VpnService() {

    companion object {
        const val ACTION_START = "online.blackdemon.app.START"
        const val ACTION_STOP = "online.blackdemon.app.STOP"
        const val EXTRA_CONFIG = "config"
        const val EXTRA_TUNNEL = "tunnel"
        const val EXTRA_MTU = "mtu"
        private const val CHANNEL = "vpn"
        private const val NOTIF_ID = 1

        fun configFile(ctx: Context) = File(ctx.filesDir, "xray.json")
        private fun tunnelFile(ctx: Context) = File(ctx.filesDir, "tunnel.yaml")

        /**
         * geoip.dat / geosite.dat (российские списки) из APK → папка ядра Xray.
         * Копируем один раз на каждую версию приложения. true — файлы на месте.
         */
        @Synchronized
        fun ensureGeo(ctx: Context): Boolean = runCatching {
            val p = ctx.getSharedPreferences("vpn", Context.MODE_PRIVATE)
            val names = listOf("geoip.dat", "geosite.dat")
            val fresh = p.getInt("geo_ver", 0) == online.blackdemon.app.BuildConfig.VERSION_CODE &&
                names.all { File(ctx.filesDir, it).length() > 0 }
            if (!fresh) {
                val inApk = ctx.assets.list("geo")?.toSet().orEmpty()
                if (!inApk.containsAll(names)) return@runCatching false
                names.forEach { n ->
                    val tmp = File(ctx.filesDir, "$n.tmp")
                    ctx.assets.open("geo/$n").use { i -> tmp.outputStream().use { i.copyTo(it) } }
                    tmp.renameTo(File(ctx.filesDir, n))
                }
                // остатки прошлых версий (списки sing-box) — больше не нужны
                ctx.filesDir.listFiles { f -> f.name.endsWith(".srs") || f.name.startsWith("singbox") }?.forEach { it.delete() }
                p.edit().putInt("geo_ver", online.blackdemon.app.BuildConfig.VERSION_CODE).apply()
            }
            true
        }.getOrDefault(false)

        /** Приложения в обход VPN (применяются при следующем запуске туннеля). */
        fun setBypassApps(ctx: Context, apps: Set<String>) =
            ctx.getSharedPreferences("vpn", Context.MODE_PRIVATE).edit().putStringSet("bypass", apps).apply()

        fun start(ctx: Context, config: String?, tunnel: String? = null, mtu: Int = 1500) {
            val i = Intent(ctx, XrayVpnService::class.java).setAction(ACTION_START)
            if (config != null) i.putExtra(EXTRA_CONFIG, config).putExtra(EXTRA_TUNNEL, tunnel).putExtra(EXTRA_MTU, mtu)
            ctx.startForegroundService(i)
        }

        /** Был включён до перезапуска процесса (например, после самообновления) — включаем снова. */
        fun resumeIfWasOn(ctx: Context) {
            if (ctx.getSharedPreferences("vpn", Context.MODE_PRIVATE).getBoolean("on", false) &&
                VpnService.prepare(ctx) == null && configFile(ctx).exists()
            ) runCatching { start(ctx, null) }
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, XrayVpnService::class.java).setAction(ACTION_STOP))
        }

        /** Реальная задержка через запущенное ядро (мс) или null. */
        fun measureDelay(url: String): Int? = runCatching {
            core?.takeIf { it.isRunning }?.measureDelay(url)?.toInt()?.takeIf { it > 0 }
        }.getOrNull()

        @Volatile private var core: CoreController? = null

        /** Номер запуска: каждый новый старт увеличивает его, остановка гасит ядро только своего запуска. */
        @Volatile private var gen = 0L

        /** Туннель реально поднят: TUN создан и ядро работает. Источник правды для экрана. */
        @Volatile var up = false
            private set

        /** Фактическое состояние VPN (а не последнее событие на шине). */
        fun realStatus(): String = when {
            up && core?.isRunning == true -> "connected"
            VpnStatusBus.status.value == "connecting" -> "connecting"
            else -> "stopped"
        }
        @Volatile private var envReady = false
    }

    private var tun: ParcelFileDescriptor? = null
    private var netCallback: ConnectivityManager.NetworkCallback? = null
    private val cm by lazy { getSystemService(ConnectivityManager::class.java) }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = getSharedPreferences("vpn", MODE_PRIVATE)
        if (intent?.action == ACTION_STOP) {
            prefs.edit().putBoolean("on", false).apply()
            VpnStatusBus.post("stopped") // интерфейс реагирует сразу, остановка ядра — в фоне
            stopAll()
            return START_NOT_STICKY
        }
        val config = intent?.getStringExtra(EXTRA_CONFIG)?.also { configFile(this).writeText(it) }
            ?: configFile(this).takeIf { it.exists() }?.readText()
        intent?.getStringExtra(EXTRA_TUNNEL)?.let { tunnelFile(this).writeText(it) }
        val mtu = intent?.getIntExtra(EXTRA_MTU, 0)?.takeIf { it > 0 }?.also { prefs.edit().putInt("mtu", it).apply() }
            ?: prefs.getInt("mtu", 1500)
        online.blackdemon.app.core.LocalProxy.init(this)
        if (config == null || !tunnelFile(this).exists()) { stopSelf(); return START_NOT_STICKY }
        // Сохранённый конфиг от прошлой версии (другие порт/пароль локального прокси) не запускаем:
        // ядро и туннель не договорятся, VPN зависнет. Приложение соберёт свежий при подключении.
        if (intent?.getStringExtra(EXTRA_CONFIG) == null && !online.blackdemon.app.core.LocalProxy.matches(config)) {
            prefs.edit().putBoolean("on", false).apply()
            VpnStatusBus.post("stopped"); stopSelf(); return START_NOT_STICKY
        }
        startForegroundCompat()
        prefs.edit().putBoolean("on", true).apply() // после обновления приложения VPN включится снова
        gen++ // новый запуск: запоздавшая остановка прошлого уже ничего не погасит
        Thread { startCore(config, mtu) }.start()
        return START_STICKY
    }

    @Synchronized
    private fun startCore(config: String, mtu: Int) {
        VpnStatusBus.post("connecting")
        try {
            stopCore()
            if (!envReady && !online.blackdemon.app.data.Optimizer.envReady) {
                Libv2ray.initCoreEnv(filesDir.absolutePath, "")
                envReady = true; online.blackdemon.app.data.Optimizer.envReady = true
            }
            ensureGeo(this)
            // 1. Ядро Xray (слушает локальный SOCKS с паролем, см. LocalProxy)
            val used = startEngine(config)
            VpnStatusBus.engine.value = used
            // 2. TUN-интерфейс
            val b = Builder()
                .setSession("BlackDemon")
                .setMtu(mtu)
                .addAddress("10.10.14.1", 30)
                .addAddress("fd66:6c65:7663::1", 126)
                .addRoute("0.0.0.0", 0)
                .addRoute("::", 0)            // IPv6 тоже в туннель — без утечек
                // DNS — внутренний адрес туннеля: запросы перехватывает ядро и отвечает только IPv4.
                // С 1.1.1.1 Chrome сам включал свой DoH, получал IPv6 и ломал прямые российские сайты.
                .addDnsServer("10.10.14.2")
                .addDisallowedApplication(packageName)
            getSharedPreferences("vpn", MODE_PRIVATE).getStringSet("bypass", emptySet()).orEmpty()
                .filter { it != packageName }
                .forEach { runCatching { b.addDisallowedApplication(it) } } // удалённые приложения пропускаем
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) b.setMetered(false)
            val pfd = b.establish() ?: error("не удалось создать туннель")
            tun = pfd
            // 3. tun2socks
            TProxy.TProxyStartService(tunnelFile(this).absolutePath, pfd.fd)
            tproxyOn = true
            watchNetwork()
            up = true
            VpnStatusBus.post("connected")
        } catch (e: Throwable) {
            stopCore()
            android.util.Log.e("BlackDemon", "VPN start failed", e)
            VpnStatusBus.post("error:" + humanError(e))
            stopForegroundCompat()
            stopSelf()
        }
    }

    /** Смена Wi-Fi ↔ мобильная: сообщаем системе нижележащую сеть (корректный значок и метрика). */
    private fun watchNetwork() {
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { setUnderlyingNetworks(arrayOf(network)) }
            override fun onLost(network: Network) { setUnderlyingNetworks(null) }
        }
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        runCatching { cm.requestNetwork(req, cb); netCallback = cb }
    }

    private var tproxyOn = false

    /** Пользователю — понятный текст, технические детали — только в логе. */
    private fun humanError(e: Throwable): String = when (e) {
        is UnsatisfiedLinkError, is NoClassDefFoundError, is ExceptionInInitializerError ->
            "Не удалось запустить VPN на этом устройстве. Обновите приложение."
        is SecurityException -> "Разрешите создание VPN-подключения"
        else -> if (e.message.orEmpty().contains("config", ignoreCase = true))
            "Настройки серверов не подошли. Обновите подписку в профиле и подключитесь снова." else "Не удалось подключиться" + (e.message?.lineSequence()?.firstOrNull()?.trim()?.take(140)
            ?.takeIf { it.isNotEmpty() }?.let { ": $it" } ?: ". Попробуйте ещё раз.")
    }

    /** Запускает ядро Xray (при отказе конфига — лечит его и пробует снова) и возвращает имя ядра. */
    private fun startEngine(config: String): String {
        val c = Libv2ray.newCoreController(object : CoreCallbackHandler {
            override fun startup(): Long = 0
            override fun shutdown(): Long = 0
            override fun onEmitStatus(code: Long, msg: String?): Long = 0
        })
        // 0 — TUN обслуживает hev-socks5-tunnel, а не встроенный tun Xray.
        // Ядро не приняло конфиг → лечим (убираем сервер/поле, которое мешает) и пробуем снова.
        var cfg = config
        var step = 0
        var tries = 0
        while (true) {
            try {
                c.startLoop(cfg, 0); break
            } catch (e: Exception) {
                val msg = e.message.orEmpty()
                android.util.Log.w("BlackDemon", "Xray отклонил конфиг (шаг $step): $msg")
                runCatching { c.stopLoop() }
                val healed = (if (tries++ < 10) online.blackdemon.app.core.ConfigHealer.heal(cfg, msg, step) else null)
                    ?: throw e
                cfg = healed.first; step = healed.second
            }
        }
        core = c
        return "Xray"
    }

    @Synchronized
    private fun stopCore() {
        up = false
        if (tproxyOn) { runCatching { TProxy.TProxyStopService() }; tproxyOn = false }
        runCatching { core?.stopLoop() }
        core = null
        VpnStatusBus.engine.value = null
        runCatching { tun?.close() }
        tun = null
        netCallback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        netCallback = null
    }

    private fun stopAll() {
        // Остановка идёт в фоне. Если пользователь успел нажать «Подключить» раньше, чем она дошла до ядра,
        // запоздавшая остановка НЕ должна гасить новое подключение — сверяем «поколение» запуска.
        val myGen = gen
        Thread {
            synchronized(this) { if (gen == myGen) stopCore() }
            if (!up && gen == myGen) VpnStatusBus.post("stopped")
        }.start()
        stopForegroundCompat()
        stopSelf()
    }

    // VPN отключили в настройках или запустили другой VPN
    override fun onRevoke() {
        getSharedPreferences("vpn", MODE_PRIVATE).edit().putBoolean("on", false).apply()
        stopAll()
    }

    override fun onDestroy() {
        stopCore()
        VpnStatusBus.post("stopped")
        super.onDestroy()
    }

    private fun startForegroundCompat() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "VPN", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, XrayVpnService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle("BlackDemon")
            .setContentText("Защищённое соединение активно")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Отключить", stop).build())
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NOTIF_ID, n)
    }

    private fun stopForegroundCompat() = stopForeground(STOP_FOREGROUND_REMOVE)
}

/** Проверка ядра: версия Xray (для экрана «О приложении»). */
fun xrayVersion(): String = runCatching { Libv2ray.checkVersionX() }.getOrDefault("—")
