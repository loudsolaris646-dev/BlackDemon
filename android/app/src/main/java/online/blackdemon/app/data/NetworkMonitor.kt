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

/** Тип сети + детектор «белых списков» на мобильном интернете. */
class NetworkMonitor(ctx: Context) {
    private val cm = ctx.getSystemService(ConnectivityManager::class.java)
    private val _kind = MutableStateFlow(current())
    val kind: StateFlow<NetKind> = _kind
    val isMobile get() = _kind.value == NetKind.MOBILE

    init {
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { _kind.value = map(caps) }
            override fun onLost(network: Network) { _kind.value = current() }
        })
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
