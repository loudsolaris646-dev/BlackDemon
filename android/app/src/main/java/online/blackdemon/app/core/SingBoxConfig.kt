package online.blackdemon.app.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * Конфиг sing-box (формат 1.12) для той же страны и тех же серверов, что и у Xray.
 *
 *   TUN → hev-socks5-tunnel → mixed 127.0.0.1:10808 → sing-box → urltest «best» ─┬─ out-0
 *                                                                                 └─ …
 * Схема та же, что у Xray, — меняется только ядро. urltest сам держит самый быстрый живой сервер.
 * Серверы, которые sing-box не умеет (XHTTP), пропускаются; если не осталось ни одного — null,
 * и сервис запускает Xray.
 */
class SingBoxConfig(private val b: ConfigBuilder, ruleSetDir: String? = null) {

    /**
     * Российские списки sing-box (.srs из SagerNet, кладутся в APK при сборке).
     * Без них российские сайты узнаются только по домену из SNI: если SNI не прочитался
     * (QUIC, IP напрямую, разорванный ClientHello) — трафик уходил в VPN, а узлы режут РФ-адреса
     * → «Соединение сброшено». С geoip-ru такие соединения идут напрямую.
     */
    private val ruleSets: List<Pair<String, String>> = ruleSetDir?.let { dir ->
        RU_RULE_SETS.map { it to "$dir/$it.srs" }.filter { java.io.File(it.second).length() > 0 }
    }.orEmpty()
    private fun has(tag: String) = ruleSets.any { it.first == tag }

    companion object {
        val RU_RULE_SETS = listOf("geoip-ru", "geosite-category-ru", "geosite-category-gov-ru")
    }

    fun build(): String? {
        // варианты с дроблением ClientHello — только для Xray (у sing-box своего фрагментатора на выходе нет)
        val outs = b.members().filterNot(ConfigBuilder::isFrag).mapIndexedNotNull { i, n ->
            runCatching { outbound(b.tune(JSONObject(n.outbound.toString())), "out-$i") }.getOrNull()
        }
        if (outs.isEmpty()) return null
        val tags = outs.map { it.getString("tag") }
        val mode = b.routing.mode

        val outbounds = JSONArray()
        outs.forEach { outbounds.put(it) }
        outbounds.put(JSONObject().put("type", "urltest").put("tag", "best").put("outbounds", JSONArray(tags))
            .put("url", BD.URL_TEST).put("interval", b.net.probe)
            .put("tolerance", 50).put("idle_timeout", "30m").put("interrupt_exist_connections", false))
        outbounds.put(JSONObject().put("type", "direct").put("tag", "direct"))

        return JSONObject()
            .put("log", JSONObject().put("level", "warn").put("timestamp", false))
            .put("dns", dns(mode))
            .put("inbounds", JSONArray().put(JSONObject()
                .put("type", "mixed").put("tag", "socks-in")
                .put("listen", "127.0.0.1").put("listen_port", LocalProxy.port)
                .put("users", JSONArray().put(JSONObject().put("username", LocalProxy.user).put("password", LocalProxy.pass)))))
            .put("outbounds", outbounds)
            .put("route", JSONObject()
                .put("rules", rules(mode, b.net.quicOff))
                .apply {
                    if (ruleSets.isNotEmpty()) put("rule_set", JSONArray().apply {
                        ruleSets.forEach { (tag, path) ->
                            put(JSONObject().put("type", "local").put("tag", tag).put("format", "binary").put("path", path))
                        }
                    })
                }
                .put("final", if (mode == RouteMode.BLOCKED_ONLY) "direct" else "best")
                .put("default_domain_resolver", "local"))
            .toString()
    }

    private fun arr(items: Iterable<String>) = JSONArray().apply { items.forEach { put(it) } }

    private val ruSuffixes get() = ConfigBuilder.RU_ZONES + ConfigBuilder.RU_SERVICES

    private fun dns(mode: RouteMode): JSONObject {
        val servers = JSONArray()
            .put(JSONObject().put("type", "https").put("tag", "remote").put("server", "1.1.1.1").put("detour", "best"))
            .put(JSONObject().put("type", "udp").put("tag", "ru").put("server", ConfigBuilder.RU_DNS))
            .put(JSONObject().put("type", "local").put("tag", "local"))
        val rules = JSONArray()
        run {
            rules.put(JSONObject().put("domain_suffix", arr(ruSuffixes + b.routing.directDomains)).put("server", "ru"))
            val geo = listOf("geosite-category-ru", "geosite-category-gov-ru").filter(::has)
            if (geo.isNotEmpty()) rules.put(JSONObject().put("rule_set", arr(geo)).put("server", "ru"))
        }
        return JSONObject().put("servers", servers).put("rules", rules)
            .put("final", "remote").put("strategy", "ipv4_only")
    }

    private fun rules(mode: RouteMode, quicOff: Boolean) = JSONArray().apply {
        put(JSONObject().put("action", "sniff"))
        put(JSONObject().put("protocol", "dns").put("action", "hijack-dns"))
        put(JSONObject().put("port", 53).put("action", "hijack-dns"))
        put(JSONObject().put("ip_is_private", true).put("outbound", "direct"))
        put(JSONObject().put("ip_cidr", arr(listOf(ConfigBuilder.RU_DNS))).put("outbound", "direct"))
        // IPv6 напрямую в мобильной сети часто не работает — такие соединения через сервер
        put(JSONObject().put("ip_cidr", arr(listOf("::/0"))).put("outbound", "best"))
        put(JSONObject().put("ip_cidr", arr(listOf("1.1.1.1", "8.8.8.8"))).put("outbound", "best"))
        val r = b.routing
        if (r.proxyDomains.isNotEmpty()) put(JSONObject().put("domain_suffix", arr(r.proxyDomains)).put("outbound", "best"))
        if (r.directDomains.isNotEmpty()) put(JSONObject().put("domain_suffix", arr(r.directDomains)).put("outbound", "direct"))
        // Российское — всегда напрямую, в любом режиме: .ru/.рф, Яндекс, VK, банки + все российские IP
        put(JSONObject().put("domain_suffix", arr(ruSuffixes)).put("outbound", "direct"))
        RU_RULE_SETS.filter(::has).takeIf { it.isNotEmpty() }?.let {
            put(JSONObject().put("rule_set", arr(it)).put("outbound", "direct"))
        }
        if (mode == RouteMode.BLOCKED_ONLY)
            put(JSONObject().put("domain_suffix", arr(ConfigBuilder.BLOCKED_FALLBACK)).put("outbound", "best"))
        // Мобильная сеть: QUIC через туннель хуже TCP — отклоняем, приложения сразу переходят на TCP
        if (quicOff && mode != RouteMode.BLOCKED_ONLY)
            put(JSONObject().put("network", "udp").put("port", 443).put("action", "reject"))
    }

    /** outbound Xray (уже с IP вместо домена, если он был заранее найден) → outbound sing-box. */
    private fun outbound(ob: JSONObject, tag: String): JSONObject? {
        val proto = ob.optString("protocol")
        val settings = ob.optJSONObject("settings") ?: return null
        val srv = settings.optJSONArray("vnext")?.optJSONObject(0) ?: settings.optJSONArray("servers")?.optJSONObject(0) ?: return null
        val st = ob.optJSONObject("streamSettings") ?: JSONObject()
        val net = st.optString("network").ifEmpty { "raw" }.let { if (it == "tcp") "raw" else it }
        val sec = st.optString("security").ifEmpty { "none" }
        val user = srv.optJSONArray("users")?.optJSONObject(0)

        val o = JSONObject().put("tag", tag).put("server", srv.getString("address")).put("server_port", srv.getInt("port"))
        when (proto) {
            "vless" -> {
                val u = user ?: return null
                o.put("type", "vless").put("uuid", u.getString("id")).put("packet_encoding", "xudp")
                u.optString("flow").takeIf { it.isNotEmpty() }?.let { o.put("flow", it) }
            }
            "vmess" -> {
                val u = user ?: return null
                o.put("type", "vmess").put("uuid", u.getString("id"))
                    .put("security", u.optString("security").ifEmpty { "auto" }).put("alter_id", u.optInt("alterId", 0))
                    .put("packet_encoding", "xudp")
            }
            "trojan" -> o.put("type", "trojan").put("password", srv.optString("password").ifEmpty { return null })
            "shadowsocks" -> o.put("type", "shadowsocks").put("method", srv.optString("method").ifEmpty { return null })
                .put("password", srv.optString("password"))
            else -> return null
        }

        when (net) {
            "raw" -> if (st.optJSONObject("rawSettings")?.optJSONObject("header")?.optString("type") == "http") return null
            "ws" -> {
                val ws = st.optJSONObject("wsSettings") ?: JSONObject()
                var path = ws.optString("path").ifEmpty { "/" }
                val t = JSONObject().put("type", "ws")
                // ?ed=2048 в пути — ранние данные (0-RTT) через заголовок Sec-WebSocket-Protocol
                Regex("[?&]ed=(\\d+)").find(path)?.let { m ->
                    t.put("max_early_data", m.groupValues[1].toInt()).put("early_data_header_name", "Sec-WebSocket-Protocol")
                    path = path.replace(Regex("[?&]ed=\\d+"), "").ifEmpty { "/" }
                }
                t.put("path", path)
                ws.optString("host").takeIf { it.isNotEmpty() }?.let { t.put("headers", JSONObject().put("Host", it)) }
                o.put("transport", t)
            }
            "httpupgrade" -> {
                val hu = st.optJSONObject("httpupgradeSettings") ?: JSONObject()
                o.put("transport", JSONObject().put("type", "httpupgrade").put("path", hu.optString("path").ifEmpty { "/" })
                    .apply { hu.optString("host").takeIf { it.isNotEmpty() }?.let { put("host", it) } })
            }
            "grpc" -> o.put("transport", JSONObject().put("type", "grpc")
                .put("service_name", st.optJSONObject("grpcSettings")?.optString("serviceName").orEmpty()))
            else -> return null // xhttp/splithttp и прочее — только Xray
        }

        when (sec) {
            "tls" -> {
                val t = st.optJSONObject("tlsSettings") ?: JSONObject()
                o.put("tls", JSONObject().put("enabled", true)
                    .put("server_name", t.optString("serverName").ifEmpty { srv.getString("address") })
                    .put("insecure", t.optBoolean("allowInsecure"))
                    .apply { t.optJSONArray("alpn")?.takeIf { it.length() > 0 }?.let { put("alpn", it) } }
                    .put("utls", JSONObject().put("enabled", true).put("fingerprint", fp(t.optString("fingerprint")))))
            }
            "reality" -> {
                val r = st.optJSONObject("realitySettings") ?: return null
                o.put("tls", JSONObject().put("enabled", true)
                    .put("server_name", r.optString("serverName"))
                    .put("utls", JSONObject().put("enabled", true).put("fingerprint", fp(r.optString("fingerprint"))))
                    .put("reality", JSONObject().put("enabled", true)
                        .put("public_key", r.optString("publicKey").ifEmpty { return null })
                        .put("short_id", r.optString("shortId"))))
            }
        }
        return o
    }

    private fun fp(x: String) = when (x) {
        "chrome", "firefox", "edge", "safari", "360", "qq", "ios", "android", "random", "randomized" -> x
        else -> "chrome"
    }
}
