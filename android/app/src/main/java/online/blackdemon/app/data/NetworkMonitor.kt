package online.blackdemon.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

enum class NetKind { WIFI, MOBILE, OTHER, NONE }

/**
 * Параметры соединения под конкретную сеть. Подбираются автоматически по типу сети,
 * оценке пропускной способности и уровню сигнала.
 */
data class NetTune(
    val probe: String,          // как часто ядро перепроверяет серверы
    val handshake: Int,         // время на рукопожатие, с
    val uplinkOnly: Int, val downlinkOnly: Int,
    val kaIdle: Int, val kaInterval: Int,   // TCP keepalive, с
    val mux: Int,               // 0 — без mux, иначе число потоков в одном соединении
    val quicOff: Boolean,       // QUIC (UDP 443) → TCP: на потерях TCP стабильнее
    val buf: Int,               // буфер туннеля, байт
    val connectTimeout: Int,    // таймаут соединения туннеля, мс
    val mobileLike: Boolean,    // сеть ведёт себя как мобильная (DPI оператора, потери)
)

enum class NetProfile(val label: String, val hint: String, val tune: NetTune) {
    WIFI("Wi-Fi", "максимальная скорость",
        NetTune("5m", 4, 1, 1, 30, 15, 0, false, 131072, 5000, false)),
    WIFI_WEAK("Wi-Fi · слабый", "стабильность при слабом сигнале",
        NetTune("3m", 6, 2, 3, 20, 10, 0, true, 65536, 8000, false)),
    HOTSPOT("Точка доступа", "экономия трафика, обход DPI",
        NetTune("5m", 8, 2, 5, 20, 10, 4, true, 65536, 10000, true)),
    NR5G("5G", "высокая скорость, обход DPI",
        NetTune("4m", 6, 2, 4, 25, 12, 8, true, 131072, 7000, true)),
    LTE("LTE", "баланс скорости и стабильности",
        NetTune("3m", 8, 2, 5, 20, 10, 4, true, 65536, 10000, true)),
    SLOW("3G", "медленная сеть — максимум устойчивости",
        NetTune("5m", 12, 3, 8, 15, 8, 2, true, 32768, 15000, true)),
    NONE("Нет сети", "", NetTune("3m", 4, 1, 1, 30, 15, 0, false, 131072, 5000, false));

    val isCellular get() = this == NR5G || this == LTE || this == SLOW
}

/** Тип сети + детектор «белых списков» на мобильном интернете. */
class NetworkMonitor(ctx: Context) {
    private val cm = ctx.getSystemService(ConnectivityManager::class.java)
    private val _kind = MutableStateFlow(current())
    val kind: StateFlow<NetKind> = _kind
    val isMobile get() = _kind.value == NetKind.MOBILE
    private val _profile = MutableStateFlow(currentProfile())
    /** Точный профиль сети (Wi-Fi / слабый Wi-Fi / точка доступа / 5G / LTE / 3G). */
    val profile: StateFlow<NetProfile> = _profile

    init {
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                _kind.value = map(caps); _profile.value = profileOf(caps)
            }
            override fun onLost(network: Network) { _kind.value = current(); _profile.value = currentProfile() }
        })
    }

    private fun currentProfile(): NetProfile =
        cm.getNetworkCapabilities(cm.activeNetwork)?.let { profileOf(it) } ?: NetProfile.NONE

    /**
     * Профиль по возможностям сети. Без доступа к телефонии: оценка пропускной способности
     * (Android знает её для 5G/LTE/3G), лимитированность Wi-Fi (раздача с телефона) и сила сигнала Wi-Fi.
     */
    private fun profileOf(c: NetworkCapabilities): NetProfile {
        val down = c.linkDownstreamBandwidthKbps
        return when {
            c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetProfile.WIFI
            c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> {
                val metered = !c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                val rssi = if (android.os.Build.VERSION.SDK_INT >= 29) c.signalStrength else Int.MIN_VALUE
                when {
                    metered -> NetProfile.HOTSPOT
                    rssi != Int.MIN_VALUE && rssi < -78 -> NetProfile.WIFI_WEAK
                    down in 1..3000 -> NetProfile.WIFI_WEAK
                    else -> NetProfile.WIFI
                }
            }
            c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> when {
                down >= 80_000 -> NetProfile.NR5G
                down in 1..7_999 -> NetProfile.SLOW
                else -> NetProfile.LTE
            }
            else -> NetProfile.WIFI
        }
    }

    private fun current(): NetKind = cm.getNetworkCapabilities(cm.activeNetwork)?.let { map(it) } ?: NetKind.NONE

    private fun map(c: NetworkCapabilities): NetKind {
        // VPN поверх сети — смотрим на нижележащий транспорт
        return when {
            c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetKind.WIFI
            c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetKind.MOBILE
            else -> NetKind.OTHER
        }
    }

    /** Белые списки: «разрешённый» сайт открывается, а зарубежные адреса — нет. Только при выключенном VPN. */
    /** Белые списки оператора: российский сайт доступен, а зарубежные — нет. Проверки параллельно (≤1,8 с). */
    suspend fun detectWhitelist(): Boolean = withContext(Dispatchers.IO) {
        if (!isMobile) return@withContext false
        kotlinx.coroutines.coroutineScope {
            val ru = async { reach("ya.ru", 443) }
            val g = async { reach("www.gstatic.com", 443) }
            val cf = async { reach("1.1.1.1", 443) }
            ru.await() && !g.await() && !cf.await()
        }
    }

    private fun reach(host: String, port: Int) =
        runCatching { Socket().use { it.connect(InetSocketAddress(host, port), 1800) }; true }.getOrDefault(false)
}
