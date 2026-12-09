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
        // один замер на адрес, но результат — всем странам с этим адресом
        // (раньше вторая страна на том же адресе:порту оставалась без пинга и считалась недоступной)
        val ms = nodes.map { it.host to it.port }.distinct()
            .map { hp -> async(Dispatchers.IO) { hp to tcp(hp.first, hp.second) } }.awaitAll().toMap()
        nodes.groupBy { it.group }.mapValues { (_, ns) -> ns.mapNotNull { ms[it.host to it.port] }.minOrNull() }
    }

    private fun tcp(host: String, port: Int): Int? = runCatching {
        val t = System.nanoTime()
        Socket().use { it.connect(InetSocketAddress(host, port), 2500) }
        ((System.nanoTime() - t) / 1_000_000).toInt()
    }.getOrNull()

    /** Реальная задержка через туннель (мс) или null. */
    suspend fun realDelay(): Int? = withContext(Dispatchers.IO) { XrayVpnService.measureDelay(BD.URL_TEST) }
}
