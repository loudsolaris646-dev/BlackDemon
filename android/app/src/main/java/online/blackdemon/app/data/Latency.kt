package online.blackdemon.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import online.blackdemon.app.core.BD
import online.blackdemon.app.core.Node
import online.blackdemon.app.vpn.XrayVpnService
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Пинг стран в реальном времени.
 *  • Все страны — TCP-рукопожатие до серверов (приложение исключено из VPN, поэтому замер идёт напрямую).
 *  • Текущая страна при включённом VPN — настоящий URL-тест через ядро Xray (measureDelay).
 */
object Latency {

    /** группа ('c-DE', 'wl') → лучший пинг страны в мс; null — недоступна. */
    suspend fun tcpProbe(nodes: List<Node>): Map<String, Int?> = coroutineScope {
        val res = nodes.distinctBy { it.host to it.port }
            .map { n -> async(Dispatchers.IO) { n.group to tcp(n.host, n.port) } }.awaitAll()
        nodes.map { it.group }.distinct().associateWith { g -> res.filter { it.first == g }.mapNotNull { it.second }.minOrNull() }
    }

    private fun tcp(host: String, port: Int): Int? = runCatching {
        val t = System.nanoTime()
        Socket().use { it.connect(InetSocketAddress(host, port), 2500) }
        ((System.nanoTime() - t) / 1_000_000).toInt()
    }.getOrNull()

    /** Реальная задержка через туннель (мс) или null. */
    suspend fun realDelay(): Int? = withContext(Dispatchers.IO) { XrayVpnService.measureDelay(BD.URL_TEST) }
}
