package online.blackdemon.app.core

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.util.Base64

/** Сервер из подписки. Адреса и ключи никогда не показываются в UI. */
data class Node(
    val country: String,   // ISO-код ('DE') или 'XX'
    val transport: String, // reality-tcp, tls-xhttp, grpc …
    val isWl: Boolean,     // WhiteList-мост
    val host: String,
    val port: Int,
    val outbound: JSONObject, // outbound Xray без tag
) {
    val group: String get() = if (isWl) "wl" else "c-$country"

    fun toJson(): JSONObject = JSONObject()
        .put("country", country).put("transport", transport).put("isWl", isWl)
        .put("host", host).put("port", port).put("outbound", outbound)

    companion object {
        fun fromJson(j: JSONObject) = Node(
            j.getString("country"), j.getString("transport"), j.getBoolean("isWl"),
            j.getString("host"), j.getInt("port"), j.getJSONObject("outbound"),
        )

        fun listToJson(nodes: List<Node>): String = JSONArray(nodes.map { it.toJson() }).toString()
        fun listFromJson(s: String): List<Node> {
            val a = JSONArray(s)
            return (0 until a.length()).map { fromJson(a.getJSONObject(it)) }
        }
    }
}

/**
 * Разбор подписки Remnawave (формат XRAY_BASE64: base64 со ссылками) в outbounds Xray-core.
 * Поддержка: VLESS, VMess, Trojan, Shadowsocks; транспорты raw/tcp, ws, grpc, xhttp, httpupgrade;
 * безопасность reality / tls / none.
 */
object NodeParser {

    /**
     * Любой ответ Remnawave:
     *  • XRAY_BASE64 / plain — ссылки vless:// vmess:// trojan:// ss://
     *  • XRAY_JSON — массив полных конфигов Xray (по одному на хост) или один конфиг
     */
    fun parseBody(body: String): List<Node> {
        var text = body.trim().removePrefix("\uFEFF")
        if (text.startsWith("[") || text.startsWith("{")) return parseXrayJson(text)
        if (!text.contains("://")) {
            text = decodeB64(text.replace(Regex("\\s"), "")) ?: return emptyList()
            if (text.trimStart().startsWith("[") || text.trimStart().startsWith("{")) return parseXrayJson(text.trim())
        }
        return text.lines().mapNotNull { parseLink(it.trim()) }
    }

    /** Ответ похож на HTML-страницу (панель отдала страницу подписки вместо конфигов). */
    fun isHtml(body: String): Boolean = body.trimStart().let { it.startsWith("<") || it.contains("<html", ignoreCase = true) }

    private val PROXY_PROTOCOLS = setOf("vless", "vmess", "trojan", "shadowsocks")

    /** XRAY_JSON Remnawave: [{ "remarks": "🇩🇪 Германия", "outbounds": [{ "tag": "proxy", "protocol": "vless", … }] }, …] */
    fun parseXrayJson(text: String): List<Node> = runCatching {
        val configs: List<JSONObject> = if (text.startsWith("[")) {
            val a = JSONArray(text); (0 until a.length()).mapNotNull { a.optJSONObject(it) }
        } else listOf(JSONObject(text))
        configs.flatMap { cfg ->
            val remark = cfg.optString("remarks").ifEmpty { cfg.optString("remark") }
            val outs = cfg.optJSONArray("outbounds") ?: return@flatMap emptyList<Node>()
            val proxies = (0 until outs.length()).mapNotNull { outs.optJSONObject(it) }
                .filter { it.optString("protocol") in PROXY_PROTOCOLS }
            // в конфиге хоста обычно один outbound "proxy"; если их несколько — берём все
            proxies.mapNotNull { ob -> runCatching { fromXrayOutbound(ob, remark) }.getOrNull() }
        }
    }.getOrDefault(emptyList())

    private fun fromXrayOutbound(src: JSONObject, remark: String): Node? {
        val ob = JSONObject(src.toString())
        ob.remove("tag"); ob.remove("mux")
        val settings = ob.optJSONObject("settings") ?: return null
        val server = settings.optJSONArray("vnext")?.optJSONObject(0)
            ?: settings.optJSONArray("servers")?.optJSONObject(0) ?: return null
        val host = server.optString("address").ifEmpty { return null }
        val port = server.optInt("port")
        if (port <= 0) return null
        val st = ob.optJSONObject("streamSettings")
        val net = st?.optString("network").orEmpty().ifEmpty { "tcp" }.let { if (it == "raw") "tcp" else it }
        val sec = st?.optString("security").orEmpty().ifEmpty { "none" }
        if (net !in setOf("tcp", "ws", "grpc", "xhttp", "splithttp", "httpupgrade")) return null
        val kind = "${if (sec == "none") "plain" else sec}-${if (net == "splithttp") "xhttp" else net}"
        val r = remark.ifEmpty { host }
        return Node(countryOf(r), kind, isWl(r, host), host, port, ob)
    }

    fun parseLink(link: String): Node? = runCatching {
        when {
            link.startsWith("vless://") -> vless(link)
            link.startsWith("vmess://") -> vmess(link)
            link.startsWith("trojan://") -> trojan(link)
            link.startsWith("ss://") -> ss(link)
            else -> null // hysteria2 и др. — не поддерживаются ядром Xray на клиенте
        }
    }.getOrNull()

    // ── метаданные из названия хоста: "🇩🇪 Германия", WL: "🇷🇺 WL" или адрес bs.blackdemon.online ──
    fun countryOf(remark: String): String {
        val cps = remark.codePoints().toArray()
        for (i in 0 until cps.size - 1) {
            val a = cps[i]; val b = cps[i + 1]
            if (a in 0x1F1E6..0x1F1FF && b in 0x1F1E6..0x1F1FF) {
                return "${'A' + (a - 0x1F1E6)}${'A' + (b - 0x1F1E6)}"
            }
        }
        return Regex("\\b([A-Z]{2})\\b").find(remark)?.groupValues?.get(1) ?: "XX"
    }

    /** Белые списки — только сервер bs.blackdemon.online (и его поддомены), по названию хоста не определяем. */
    private fun isWl(@Suppress("UNUSED_PARAMETER") remark: String, host: String) =
        host.equals(BD.WL_HOST, ignoreCase = true) || host.endsWith("." + BD.WL_HOST, ignoreCase = true)

    private fun decodeB64(s: String): String? {
        val clean = s.trim().replace('-', '+').replace('_', '/')
        val padded = clean + "=".repeat((4 - clean.length % 4) % 4)
        return runCatching { String(Base64.getDecoder().decode(padded)) }.getOrNull()
    }

    private fun query(u: URI): Map<String, String> =
        (u.rawQuery ?: "").split('&').filter { it.contains('=') }.associate {
            val (k, v) = it.split('=', limit = 2)
            URLDecoder.decode(k, "UTF-8") to URLDecoder.decode(v, "UTF-8")
        }

    private fun remark(u: URI) = u.fragment ?: ""
    private fun host(u: URI) = (u.host ?: "").removePrefix("[").removeSuffix("]")
    private fun userInfo(u: URI) = URLDecoder.decode(u.rawUserInfo ?: "", "UTF-8")

    /**
     * streamSettings Xray из параметров ссылки.
     * type: tcp|raw|ws|grpc|xhttp|splithttp|httpupgrade; security: none|tls|reality.
     */
    fun stream(q: Map<String, String>, host: String): JSONObject {
        val net = when (val t = q["type"] ?: "tcp") { "tcp" -> "raw"; "splithttp" -> "xhttp"; else -> t }
        require(net in setOf("raw", "ws", "grpc", "xhttp", "httpupgrade")) { "transport $net" }
        val s = JSONObject().put("network", net)
        val path = q["path"] ?: "/"
        val h = q["host"].orEmpty()
        when (net) {
            "ws" -> s.put("wsSettings", JSONObject().put("path", path).apply { if (h.isNotEmpty()) put("host", h) })
            "httpupgrade" -> s.put("httpupgradeSettings", JSONObject().put("path", path).apply { if (h.isNotEmpty()) put("host", h) })
            "grpc" -> s.put("grpcSettings", JSONObject().put("serviceName", q["serviceName"].orEmpty())
                .put("multiMode", q["mode"] == "multi"))
            "xhttp" -> s.put("xhttpSettings", JSONObject().put("path", path).put("mode", q["mode"] ?: "auto").apply {
                if (h.isNotEmpty()) put("host", h)
                q["extra"]?.takeIf { it.isNotEmpty() }?.let { runCatching { put("extra", JSONObject(it)) } }
            })
            "raw" -> if (q["headerType"] == "http") s.put("rawSettings", JSONObject().put("header", JSONObject().put("type", "http")))
        }
        val sni = q["sni"] ?: h.ifEmpty { host }
        val fp = q["fp"] ?: "chrome"
        when (q["security"] ?: "none") {
            "reality" -> s.put("security", "reality").put("realitySettings", JSONObject()
                .put("serverName", sni).put("fingerprint", fp)
                .put("publicKey", q["pbk"].orEmpty()).put("shortId", q["sid"].orEmpty())
                .put("spiderX", q["spx"].orEmpty()))
            "tls" -> s.put("security", "tls").put("tlsSettings", JSONObject()
                .put("serverName", sni).put("fingerprint", fp)
                .put("allowInsecure", q["allowInsecure"] == "1" || q["insecure"] == "1")
                .apply { q["alpn"]?.takeIf { it.isNotEmpty() }?.let { put("alpn", JSONArray(it.split(','))) } })
            else -> s.put("security", "none")
        }
        // мобильные сети: держим соединение живым, быстрее замечаем обрыв
        s.put("sockopt", JSONObject().put("tcpKeepAliveIdle", 30).put("tcpKeepAliveInterval", 15))
        return s
    }

    private fun kind(q: Map<String, String>): String {
        val sec = q["security"] ?: "none"
        val net = when (val t = q["type"] ?: "tcp") { "tcp", "raw" -> "tcp"; "splithttp" -> "xhttp"; else -> t }
        return "${if (sec == "none") "plain" else sec}-$net"
    }

    private fun vless(link: String): Node {
        val u = URI(link); val q = query(u); val h = host(u)
        val user = JSONObject().put("id", userInfo(u)).put("encryption", q["encryption"] ?: "none")
        val flow = q["flow"].orEmpty()
        if (flow.isNotEmpty() && (q["type"] ?: "tcp") in setOf("tcp", "raw")) user.put("flow", flow)
        val ob = JSONObject().put("protocol", "vless")
            .put("settings", JSONObject().put("vnext", JSONArray().put(
                JSONObject().put("address", h).put("port", u.port).put("users", JSONArray().put(user)))))
            .put("streamSettings", stream(q, h))
        val r = remark(u)
        return Node(countryOf(r), kind(q), isWl(r, h), h, u.port, ob)
    }

    /** vmess://base64(JSON) — формат v2rayN. */
    private fun vmess(link: String): Node {
        val j = JSONObject(decodeB64(link.removePrefix("vmess://"))!!)
        val h = j.getString("add")
        val port = j.optString("port").toInt()
        val q = mutableMapOf(
            "type" to (j.optString("net").ifEmpty { "tcp" }),
            "security" to (if (j.optString("tls") == "tls") "tls" else "none"),
            "path" to j.optString("path").ifEmpty { "/" },
            "host" to j.optString("host"),
            "sni" to j.optString("sni").ifEmpty { j.optString("host").ifEmpty { h } },
            "fp" to j.optString("fp").ifEmpty { "chrome" },
            "alpn" to j.optString("alpn"),
            "serviceName" to j.optString("path"),
            "headerType" to j.optString("type"),
        )
        val ob = JSONObject().put("protocol", "vmess")
            .put("settings", JSONObject().put("vnext", JSONArray().put(
                JSONObject().put("address", h).put("port", port).put("users", JSONArray().put(
                    JSONObject().put("id", j.getString("id")).put("alterId", j.optInt("aid", 0))
                        .put("security", j.optString("scy").ifEmpty { "auto" }))))))
            .put("streamSettings", stream(q, h))
        val r = j.optString("ps")
        return Node(countryOf(r), "vmess-" + kind(q), isWl(r, h), h, port, ob)
    }

    private fun trojan(link: String): Node {
        val u = URI(link); val q = query(u).toMutableMap(); val h = host(u)
        q.putIfAbsent("security", "tls")
        val ob = JSONObject().put("protocol", "trojan")
            .put("settings", JSONObject().put("servers", JSONArray().put(
                JSONObject().put("address", h).put("port", u.port).put("password", userInfo(u)))))
            .put("streamSettings", stream(q, h))
        val r = remark(u)
        return Node(countryOf(r), "trojan-" + kind(q), isWl(r, h), h, u.port, ob)
    }

    private fun ss(link: String): Node {
        var body = link.removePrefix("ss://")
        val hashIdx = body.indexOf('#')
        val r = if (hashIdx >= 0) URLDecoder.decode(body.substring(hashIdx + 1), "UTF-8") else ""
        if (hashIdx >= 0) body = body.substring(0, hashIdx)
        body = body.substringBefore('?')
        val userInfo: String; val hostPort: String
        if (body.contains('@')) {
            val at = body.lastIndexOf('@')
            val ui = body.substring(0, at)
            userInfo = if (ui.contains(':')) URLDecoder.decode(ui, "UTF-8") else decodeB64(ui)!!
            hostPort = body.substring(at + 1)
        } else {
            val dec = decodeB64(body)!!
            val at = dec.lastIndexOf('@')
            userInfo = dec.substring(0, at); hostPort = dec.substring(at + 1)
        }
        val hp = hostPort.lastIndexOf(':')
        val h = hostPort.substring(0, hp).removePrefix("[").removeSuffix("]")
        val port = hostPort.substring(hp + 1).toInt()
        val ob = JSONObject().put("protocol", "shadowsocks")
            .put("settings", JSONObject().put("servers", JSONArray().put(
                JSONObject().put("address", h).put("port", port)
                    .put("method", userInfo.substringBefore(':')).put("password", userInfo.substringAfter(':')))))
        return Node(countryOf(r), "ss", isWl(r, h), h, port, ob)
    }
}

val COUNTRY_NAMES = mapOf(
    "DE" to "Германия", "NL" to "Нидерланды", "FI" to "Финляндия", "SE" to "Швеция", "FR" to "Франция",
    "GB" to "Великобритания", "US" to "США", "PL" to "Польша", "LV" to "Латвия", "LT" to "Литва",
    "EE" to "Эстония", "TR" to "Турция", "KZ" to "Казахстан", "AE" to "ОАЭ", "JP" to "Япония",
    "SG" to "Сингапур", "CH" to "Швейцария", "AT" to "Австрия", "CZ" to "Чехия", "RU" to "Россия",
    "AM" to "Армения", "GE" to "Грузия", "IT" to "Италия", "ES" to "Испания", "CA" to "Канада", "XX" to "Другое",
)

fun flagOf(code: String): String {
    if (code.length != 2 || code == "XX") return "🌐"
    val sb = StringBuilder()
    code.uppercase().forEach { sb.appendCodePoint(0x1F1E6 + (it - 'A')) }
    return sb.toString()
}

fun groupTitle(g: String): String = when {
    g == "wl" -> "Белые списки (моб. сеть)"
    g.length < 3 -> g
    else -> COUNTRY_NAMES[g.substring(2)] ?: g.substring(2)
}

fun groupFlag(g: String): String = when {
    g == "wl" -> "🛡️"
    g.length < 3 -> "🌐"
    else -> flagOf(g.substring(2))
}
