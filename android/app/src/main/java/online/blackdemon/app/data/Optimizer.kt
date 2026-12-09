package online.blackdemon.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import libv2ray.Libv2ray
import online.blackdemon.app.core.BD
import online.blackdemon.app.core.ConfigBuilder
import online.blackdemon.app.core.Node
import org.json.JSONObject
import java.net.Inet4Address
import java.net.InetAddress

/**
 * Оптимизация соединения:
 *  • автовыбор транспорта — каждый сервер/транспорт (Reality, XHTTP, gRPC, WS…) проверяется настоящим
 *    HTTP-запросом через отдельный экземпляр Xray; самый быстрый рабочий ставится первым;
 *  • заранее найденные IP серверов — соединения не ждут DNS.
 * Результаты кэшируются отдельно для Wi-Fi и мобильной сети.
 */
class Optimizer(private val ctx: Context, private val prefs: Prefs) {

    @Volatile var rank: Map<String, Int?> = emptyMap(); private set
    @Volatile var resolved: Map<String, String> = emptyMap(); private set
    private var rankAt = 0L
    private var resolvedAt = 0L
    private var rankNet = ""

    init { load() }

    /** Проверка транспортов. Возвращает true, если порядок лучших изменился. */
    suspend fun probe(nodes: List<Node>, mobile: Boolean, netKey: String, force: Boolean = false,
                      tune: online.blackdemon.app.data.NetTune? = null): Boolean {
        if (nodes.isEmpty()) return false
        if (!force && netKey == rankNet && System.currentTimeMillis() - rankAt < 10 * 60_000 &&
            nodes.filterNot(ConfigBuilder::isFrag).all { rank.containsKey(ConfigBuilder.fp(it)) }
        ) return false
        ensureEnv()
        val res = resolve(nodes)
        // Бережно к IP нод: не больше 2 проверок одновременно, «дроблёные» варианты — только если обычный не прошёл.
        // Пачка неудачных рукопожатий с одного адреса — заметный для ТСПУ шаблон.
        val sem = Semaphore(2)
        suspend fun check(list: List<Node>) = coroutineScope {
            list.distinctBy { ConfigBuilder.fp(it) }.map { n ->
                async(Dispatchers.IO) {
                    sem.withPermit {
                        val ms = withTimeoutOrNull(9_000) {
                            runCatching { Libv2ray.measureOutboundDelay(ConfigBuilder.probeConfig(n, mobile, res, tune), BD.URL_TEST) }
                                .getOrDefault(-1L)
                        } ?: -1L
                        ConfigBuilder.fp(n) to ms.takeIf { it > 0 }?.toInt()
                    }
                }
            }.awaitAll().toMap()
        }
        val plain = check(nodes.filterNot(ConfigBuilder::isFrag))
        val needFrag = nodes.filter(ConfigBuilder::isFrag).filter { f ->
            nodes.any { !ConfigBuilder.isFrag(it) && it.host == f.host && it.port == f.port &&
                f.transport == it.transport + ConfigBuilder.FRAG && plain[ConfigBuilder.fp(it)] == null }
        }
        val result = plain + check(needFrag)
        val before = bestPerGroup(nodes, rank)
        rank = result; rankAt = System.currentTimeMillis(); rankNet = netKey
        save()
        return before != bestPerGroup(nodes, rank)
    }

    private fun bestPerGroup(nodes: List<Node>, r: Map<String, Int?>) = nodes.groupBy { it.group }
        .mapValues { (_, ns) -> ns.filter { r[ConfigBuilder.fp(it)] != null }.minByOrNull { r[ConfigBuilder.fp(it)]!! }?.let(ConfigBuilder::fp) }

    /** Домены серверов → IPv4 (системный DNS, параллельно, до 2,5 с). Кэш 10 мин. */
    suspend fun resolve(nodes: List<Node>): Map<String, String> {
        if (System.currentTimeMillis() - resolvedAt < 10 * 60_000 && nodes.all { isIp(it.host) || resolved.containsKey(it.host) }) return resolved
        val hosts = nodes.map { it.host }.filter { !isIp(it) }.distinct()
        val found = withTimeoutOrNull(2_500) {
            coroutineScope {
                hosts.map { h ->
                    async(Dispatchers.IO) {
                        h to runCatching { InetAddress.getAllByName(h).firstOrNull { it is Inet4Address }?.hostAddress }.getOrNull()
                    }
                }.awaitAll()
            }
        }.orEmpty().mapNotNull { (h, ip) -> ip?.let { h to it } }.toMap()
        if (found.isNotEmpty()) { resolved = resolved + found; resolvedAt = System.currentTimeMillis() }
        return resolved
    }

    /** Сменилась сеть — старые IP и замеры могут быть неактуальны. */
    /** Результаты диагностики → в общий рейтинг протоколов (чтобы автовыбор сразу обходил нерабочие). */
    /** Для какой сети (Wi-Fi/мобильная) сейчас рейтинг. */
    val rankNetwork: String get() = rankNet

    fun merge(results: Map<String, Int?>, netKey: String) {
        if (netKey != rankNet) { rank = emptyMap(); rankNet = netKey }
        rank = rank + results; rankAt = System.currentTimeMillis()
        save()
    }

    fun invalidate() { resolvedAt = 0; rankAt = 0 }

    private fun isIp(h: String) = h.matches(Regex("^[0-9.]+$")) || h.contains(':')

    private fun ensureEnv() {
        if (envReady) return
        runCatching { Libv2ray.initCoreEnv(ctx.filesDir.absolutePath, ""); envReady = true }
    }

    private fun save() = runCatching {
        val j = JSONObject().put("at", rankAt).put("net", rankNet)
        val r = JSONObject(); rank.forEach { (k, v) -> r.put(k, v ?: -1) }
        prefs.putStr("transport_rank", j.put("rank", r).toString())
    }

    private fun load() = runCatching {
        val j = JSONObject(prefs.str("transport_rank") ?: return@runCatching)
        rankAt = j.optLong("at"); rankNet = j.optString("net")
        val r = j.getJSONObject("rank")
        rank = r.keys().asSequence().associateWith { k -> r.optInt(k, -1).takeIf { it > 0 } }
    }

    companion object { @Volatile var envReady = false }
}
