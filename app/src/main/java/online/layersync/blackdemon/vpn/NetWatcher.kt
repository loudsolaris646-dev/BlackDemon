package online.layersync.blackdemon.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.telephony.TelephonyManager
import kotlinx.coroutines.flow.MutableStateFlow
import java.net.Inet4Address

/** Следит за сетью под туннелем. Само приложение исключено из VPN, поэтому видит настоящую сеть, а не себя. */
class NetWatcher(ctx: Context) {
    private val cm = ctx.getSystemService(ConnectivityManager::class.java)
    private val tm = ctx.getSystemService(TelephonyManager::class.java)
    private var caps: NetworkCapabilities? = null
    private var link: LinkProperties? = null
    val net = MutableStateFlow<Net?>(null)
    @Volatile var network: Network? = null
        private set

    private val cb = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(n: Network) { if (network != n) { caps = null; link = null }; network = n }
        override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) { network = n; caps = c; publish() }
        override fun onLinkPropertiesChanged(n: Network, l: LinkProperties) { network = n; link = l; publish() }
        override fun onLost(n: Network) { if (network == n) { network = null; caps = null; link = null; net.value = null } }
    }

    fun start() = cm.registerDefaultNetworkCallback(cb)
    fun stop() { runCatching { cm.unregisterNetworkCallback(cb) } }

    private fun publish() {
        val n = network ?: return; val c = caps ?: return; val l = link ?: return
        if (c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
        val cell = c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        // Временные IPv6-адреса меняются сами по себе, сервер доступен по IPv4. IPv6 смотрим, только если IPv4 нет.
        val v4 = l.linkAddresses.map { it.address }.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }.toSet()
        val addr = v4.ifEmpty { l.linkAddresses.mapNotNull { it.address.address?.take(8)?.joinToString(":") }.toSet() }
        net.value = Net(n.networkHandle, cell, if (cell) operator() else "", addr)
    }

    /** Код оператора (MCC+MNC) доступен без разрешений. Билайн: 250 99. */
    private fun operator(): String = runCatching {
        tm.networkOperator.orEmpty().ifBlank { tm.simOperator.orEmpty() }
    }.getOrDefault("").ifBlank { "unknown" }
}
