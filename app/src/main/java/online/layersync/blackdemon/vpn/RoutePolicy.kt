package online.layersync.blackdemon.vpn

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import online.layersync.blackdemon.data.Server
import online.layersync.blackdemon.data.placeOf

/** Текущая сеть телефона. Меняется любое поле — старые соединения ядра уже мертвы. */
data class Net(val handle: Long, val cellular: Boolean, val operator: String, val addresses: Set<String>) {
    /** Ключ памяти маршрутов: для каждого оператора свой удачный маршрут. */
    val key: String get() = if (cellular) "cell_$operator" else "wifi"
    val beeline: Boolean get() = cellular && operator in BEELINE
    companion object { val BEELINE = setOf("25099", "25028") }
}

/** Сервер и способ передачи. packetUp: XHTTP короткими запросами вместо одного долгого потока. */
data class Route(val server: Server, val packetUp: Boolean = false) {
    val id: String get() = "${server.host}:${server.port}:${server.network}${if (packetUp) ":p" else ""}"
}

object RoutePolicy {
    /**
     * Порядок попыток. В мобильной сети первым идёт XHTTP (так же сортирует панель), на Wi-Fi порядок панели не меняется
     * кроме того, что прямой TCP встаёт первым. Маршрут, который уже сработал у этого оператора, пробуется раньше остальных;
     * недавно отказавшие уходят в конец, но не исключаются.
     */
    fun order(servers: List<Server>, net: Net, place: String, remembered: String, failed: Set<String>): List<Route> {
        val routes = servers.flatMap { s ->
            if (s.network == "xhttp" && net.cellular) listOf(Route(s), Route(s, packetUp = true)) else listOf(Route(s))
        }
        return routes.withIndex().sortedWith(
            compareBy<IndexedValue<Route>>(
                { place.isNotBlank() && placeOf(it.value.server.name).title != place },
                { it.value.id in failed },
                { it.value.id != remembered },
                { rank(it.value, net) },
                { it.index },
            )
        ).map { it.value }
    }

    private fun rank(r: Route, net: Net): Int =
        if (net.cellular) when (r.server.network) { "xhttp" -> if (r.packetUp) 1 else 0; "grpc" -> 2; else -> 3 }
        else when (r.server.network) { "raw" -> 0; "xhttp" -> 1; else -> 2 }

    /** Паузы между попытками: 2, 4, 8, 15, 30 секунд. */
    fun backoff(attempt: Int): Long = longArrayOf(2_000, 4_000, 8_000, 15_000, 30_000)[attempt.coerceIn(0, 4)]

    /** Проверка туннеля: на мобильной сети чаще, при выключенном экране реже ради батареи. */
    fun probeEvery(net: Net, screenOn: Boolean): Long = when {
        !screenOn -> 120_000
        net.cellular -> 30_000
        else -> 60_000
    }

    /**
     * Запускает проверки со сдвигом и возвращает первый маршрут, через который реально прошёл запрос.
     * Мёртвый первый сервер стоит пользователю [stagger], а не полный таймаут.
     */
    suspend fun race(scope: CoroutineScope, routes: List<Route>, stagger: Long, timeout: Long, probe: suspend (Route) -> Long): Route? {
        if (routes.isEmpty()) return null
        val results = Channel<Pair<Route, Long>>(Channel.UNLIMITED)
        var started = 0; var finished = 0
        fun next() { val r = routes[started++]; scope.launch { results.trySend(r to runCatching { probe(r) }.getOrDefault(-1L)) } }
        next()
        return withTimeoutOrNull(timeout) {
            while (finished < routes.size) {
                val got = if (started < routes.size) withTimeoutOrNull(stagger) { results.receive() } else results.receive()
                if (got != null) { finished++; if (got.second >= 0) return@withTimeoutOrNull got.first }
                if (started < routes.size) next()
            }
            null
        }
    }
}
