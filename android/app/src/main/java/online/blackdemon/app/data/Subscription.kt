package online.blackdemon.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.Request
import online.blackdemon.app.core.BD
import online.blackdemon.app.core.Node
import online.blackdemon.app.core.NodeParser
import online.blackdemon.app.core.SubLink
import org.json.JSONObject
import java.io.IOException

data class SubInfo(
    val upload: Long = 0, val download: Long = 0, val total: Long = 0,
    val expireMs: Long? = null, val refreshMin: Int = 60,
) {
    val used get() = upload + download
    val expired get() = expireMs != null && expireMs < System.currentTimeMillis()
    fun toJson(): String = JSONObject().put("u", upload).put("d", download).put("t", total)
        .put("e", expireMs ?: 0).put("r", refreshMin).toString()

    companion object {
        fun fromJson(s: String) = JSONObject(s).let {
            SubInfo(it.optLong("u"), it.optLong("d"), it.optLong("t"), it.optLong("e").takeIf { e -> e > 0 }, it.optInt("r", 60))
        }
    }
}

class SubscriptionException(message: String) : Exception(message)

/** Подписка: ключ, загрузка, кэш, интервал автообновления. */
class Subscription(private val ctx: Context, private val prefs: Prefs) {
    var link: SubLink? = SubLink.parse(prefs.subId)
        private set
    var nodes: List<Node> = prefs.str("sub_nodes")?.let { runCatching { Node.listFromJson(it) }.getOrNull() } ?: emptyList()
        private set
    var info: SubInfo = prefs.str("sub_info")?.let { runCatching { SubInfo.fromJson(it) }.getOrNull() } ?: SubInfo()
        private set
    var updatedAt: Long = prefs.long("sub_updated")
        private set

    val needsRefresh: Boolean
        get() = updatedAt == 0L || System.currentTimeMillis() - updatedAt > info.refreshMin * 60_000L

    /** Сохраняет новый ключ (только sub.layersync.online) после успешной загрузки. */
    suspend fun setLink(l: SubLink) {
        val prev = link
        link = l
        try {
            refresh()
            prefs.subId = l.path
        } catch (e: Exception) {
            link = prev
            throw e
        }
    }

    fun clear() {
        prefs.subId = null
        prefs.remove("sub_nodes", "sub_info", "sub_updated")
        link = null; nodes = emptyList(); info = SubInfo(); updatedAt = 0
    }

    /** Объявление панели (заголовок announce в Remnawave) из последнего обновления; null — нет. */
    var announce: String? = null
        private set

    private fun parseAnnounce(h: Headers): String? {
        val raw = h["announce"]?.trim().orEmpty().ifEmpty { return null }
        val txt = if (raw.startsWith("base64:")) runCatching {
            String(android.util.Base64.decode(raw.removePrefix("base64:"), android.util.Base64.DEFAULT), Charsets.UTF_8)
        }.getOrDefault("") else raw
        return txt.trim().ifEmpty { null }
    }

    // ── White list: свой мост по ссылке
    val wlLink: String get() = prefs.str("wl_link").orEmpty()
    private val wlNodes: List<Node>
        get() = prefs.str("wl_nodes")?.let { runCatching { Node.listFromJson(it) }.getOrNull() }.orEmpty()

    /**
     * Мост белых списков на BD.WL_HOST (скрыт от пользователя): те же серверы подписки (ключи, SNI, порты),
     * но вход через российский мост, который пересылает соединение на зарубежный узел.
     * Если мост не отвечает — страна «Белые списки» просто недоступна и не выбирается.
     */
    private fun bridgeNodes(src: List<Node>): List<Node> = src
        .filter { !it.isWl && (it.transport.contains("reality") || it.transport.contains("tcp") || it.transport.contains("raw")) }
        .distinctBy { it.port to it.transport }
        .take(4)
        .mapNotNull { n ->
            runCatching {
                val ob = JSONObject(n.outbound.toString())
                val st = ob.getJSONObject("settings")
                val srv = st.optJSONArray("vnext")?.optJSONObject(0) ?: st.optJSONArray("servers")?.optJSONObject(0) ?: return@mapNotNull null
                srv.put("address", BD.WL_HOST)
                n.copy(isWl = true, host = BD.WL_HOST, outbound = ob)
            }.getOrNull()
        }

    private fun fragNodes(src: List<Node>): List<Node> = src.filter { n ->
        val st = n.outbound.optJSONObject("streamSettings") ?: return@filter false
        val sec = st.optString("security")
        val net = st.optString("network").ifEmpty { "raw" }
        sec in setOf("tls", "reality") && net in setOf("raw", "tcp", "xhttp", "splithttp", "grpc") &&
            !n.transport.endsWith(online.blackdemon.app.core.ConfigBuilder.FRAG)
    }.map { it.copy(transport = it.transport + online.blackdemon.app.core.ConfigBuilder.FRAG) }

    private fun key(n: Node) = "${n.host}:${n.port}:${n.transport}"

    /**
     * Сохранить ссылку моста White list: vless://, trojan://, ss://… (можно несколько строк) или https-подписка.
     * Пустая строка — удалить. Возвращает число найденных серверов.
     */
    suspend fun setWlLink(text: String): Int = withContext(Dispatchers.IO) {
        val t = text.trim()
        val body = if (t.startsWith("http://") || t.startsWith("https://")) {
            fetch(t, "v2rayNG/1.10.16")?.takeIf { it.first == 200 }?.second
                ?: throw SubscriptionException("Не удалось открыть ссылку моста")
        } else t
        val found = if (t.isEmpty()) emptyList() else NodeParser.parseBody(body).map { it.copy(isWl = true) }
        if (t.isNotEmpty() && found.isEmpty()) throw SubscriptionException("В ссылке не найдено серверов")
        val old = wlNodes.map(::key).toSet()
        nodes = nodes.filter { key(it) !in old } + found
        prefs.putStr("wl_link", t)
        prefs.putStr("wl_nodes", Node.listToJson(found))
        prefs.putStr("sub_nodes", Node.listToJson(nodes))
        found.size
    }

    /** true — список серверов изменился. */
    suspend fun refresh(): Boolean = withContext(Dispatchers.IO) {
        val l = link ?: throw SubscriptionException("Нет ключа")
        // 1) основной адрес с нашим User-Agent (правило панели ^BlackDemon → XRAY_BASE64);
        // 2) если панель отдала страницу/пусто — явный формат Xray JSON (Remnawave: /<id>/v2ray-json, /<id>/json);
        // 3) User-Agent клиента на Xray — панель отдаёт ему подписку по умолчанию.
        val attempts = listOf(
            l.url to BD.USER_AGENT,
            "${l.url}/v2ray-json" to BD.USER_AGENT,
            "${l.url}/json" to BD.USER_AGENT,
            l.url to "v2rayNG/1.10.16",
        )
        var firstCode = 0
        var sawHtml = false
        var parsed: List<Node> = emptyList()
        var headers: Headers? = null
        for ((url, ua) in attempts) {
            val res = fetch(url, ua) ?: continue
            if (firstCode == 0) firstCode = res.first
            if (res.first == 404 && url == l.url) throw SubscriptionException("Ключ не найден. Получите новый в боте.")
            if (res.first != 200) continue
            if (NodeParser.isHtml(res.second)) { sawHtml = true; continue }
            val nodes = NodeParser.parseBody(res.second)
            if (headers == null || nodes.isNotEmpty()) headers = res.third
            if (nodes.isNotEmpty()) { parsed = nodes; break }
        }
        if (parsed.isEmpty()) {
            throw SubscriptionException(when {
                firstCode == 0 -> "Нет соединения с сервером подписки"
                firstCode != 200 && firstCode != 404 -> "Сервер подписки недоступен ($firstCode)"
                sawHtml -> "Панель вернула страницу вместо подписки. Администратору: правило ^BlackDemon → XRAY_BASE64 в Response rules."
                else -> "В подписке нет доступных серверов: она неактивна, истекла или превышен лимит устройств. Проверьте в боте."
            })
        }
        // свой мост White list (ссылка из настроек главной) — добавляется к серверам подписки
        parsed = parsed + wlNodes
        // White list привязан к домену моста: если панель не прислала серверов моста — собираем их сами
        if (parsed.none { it.isWl }) parsed = parsed + bridgeNodes(parsed)
        // обход DPI: к TLS/Reality-серверам добавляем вариант с дроблением ClientHello — проверка выберет рабочий
        parsed = parsed + fragNodes(parsed)
        announce = headers?.let { parseAnnounce(it) }
        val newJson = Node.listToJson(parsed)
        val changed = newJson != Node.listToJson(nodes)
        nodes = parsed
        headers?.let { info = parseInfo(it) }
        updatedAt = System.currentTimeMillis()
        prefs.putStr("sub_nodes", newJson)
        prefs.putStr("sub_info", info.toJson())
        prefs.putLong("sub_updated", updatedAt)
        changed
    }

    /** (код, тело, заголовки) или null при сетевой ошибке. */
    private fun fetch(url: String, ua: String): Triple<Int, String, Headers>? {
        val req = Request.Builder().url(url)
            .header("User-Agent", ua)
            .header("x-hwid", DeviceInfo.hwid(ctx))
            .header("x-device-os", "Android")
            .header("x-ver-os", DeviceInfo.osVersion)
            .header("x-device-model", DeviceInfo.model)
            .header("accept", "*/*")
            .build()
        return try {
            Net.http.newCall(req).execute().use { Triple(it.code, it.body?.string().orEmpty(), it.headers) }
        } catch (e: IOException) {
            null
        }
    }

    private fun parseInfo(h: Headers): SubInfo {
        val m = mutableMapOf<String, Long>()
        h["subscription-userinfo"]?.split(';')?.forEach { part ->
            val kv = part.trim().split('=')
            if (kv.size == 2) m[kv[0].trim()] = kv[1].trim().toLongOrNull() ?: 0
        }
        val hours = h["profile-update-interval"]?.toIntOrNull()?.coerceIn(1, 24) ?: 1
        val exp = m["expire"] ?: 0
        return SubInfo(m["upload"] ?: 0, m["download"] ?: 0, m["total"] ?: 0, if (exp > 0) exp * 1000 else null, hours * 60)
    }
}
