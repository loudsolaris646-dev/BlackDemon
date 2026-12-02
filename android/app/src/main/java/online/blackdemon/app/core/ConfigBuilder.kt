package online.blackdemon.app.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * Конфиг Xray-core для выбранной страны.
 *
 *   TUN (Android) → hev-socks5-tunnel → socks 127.0.0.1:10808 → Xray → балансировщик ─┬─ out-0 (TCP Reality)
 *                                                                                      ├─ out-1 (gRPC / XHTTP …)
 *                                                                                      └─ …
 * Внутри страны Xray сам выбирает самый быстрый живой сервер и транспорт
 * (observatory пингует все серверы, балансировщик leastPing). Страну выбирает приложение.
 */
class ConfigBuilder(
    private val nodes: List<Node>,
    private val selected: String,
    private val mobile: Boolean,
) {
    companion object {
        const val SOCKS_PORT = 10808
        private val PRIVATE = listOf(
            "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "127.0.0.0/8",
            "169.254.0.0/16", "100.64.0.0/10", "fc00::/7", "fe80::/10", "::1/128",
        )
    }

    /** Страны из подписки + мост. */
    fun groupTags(): List<String> {
        val countries = nodes.filter { !it.isWl }.map { it.country }.toSortedSet()
        return countries.map { "c-$it" } + if (nodes.any { it.isWl }) listOf("wl") else emptyList()
    }

    fun build(): String {
        val tags = groupTags()
        val group = if (selected in tags) selected else tags.first()
        // На мобильной сети первым ставим TCP (Reality/Vision): быстрее всего поднимается
        val members = nodes.filter { it.group == group }.sortedBy { if (mobile && !it.transport.endsWith("tcp")) 1 else 0 }

        val outbounds = JSONArray()
        members.forEachIndexed { i, n ->
            outbounds.put(tune(JSONObject(n.outbound.toString())).put("tag", "out-$i"))
        }
        outbounds.put(JSONObject().put("tag", "direct").put("protocol", "freedom")
            .put("settings", JSONObject().put("domainStrategy", "UseIPv4")))
        outbounds.put(JSONObject().put("tag", "block").put("protocol", "blackhole"))
        outbounds.put(JSONObject().put("tag", "dns-out").put("protocol", "dns"))

        val config = JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("dns", JSONObject()
                .put("servers", JSONArray().put("https://1.1.1.1/dns-query").put("https://8.8.8.8/dns-query"))
                .put("queryStrategy", "UseIPv4"))
            .put("inbounds", JSONArray().put(JSONObject()
                .put("tag", "socks-in").put("listen", "127.0.0.1").put("port", SOCKS_PORT).put("protocol", "socks")
                .put("settings", JSONObject().put("auth", "noauth").put("udp", true))
                .put("sniffing", JSONObject().put("enabled", true).put("routeOnly", true)
                    .put("destOverride", JSONArray().put("http").put("tls").put("quic")))))
            .put("outbounds", outbounds)
            .put("observatory", JSONObject()
                .put("subjectSelector", JSONArray().put("out-"))
                .put("probeUrl", BD.URL_TEST)
                .put("probeInterval", if (mobile) "30s" else "1m")
                .put("enableConcurrency", true))
            .put("routing", JSONObject()
                .put("domainStrategy", "AsIs")
                .put("balancers", JSONArray().put(JSONObject()
                    .put("tag", "best").put("selector", JSONArray().put("out-"))
                    .put("strategy", JSONObject().put("type", "leastPing"))
                    .put("fallbackTag", "out-0")))
                .put("rules", JSONArray().apply {
                    // DNS-запросы из туннеля → встроенный DNS Xray (через прокси, DoH с переиспользованием соединения)
                    put(JSONObject().put("type", "field").put("inboundTag", JSONArray().put("socks-in"))
                        .put("port", "53").put("network", "udp").put("outboundTag", "dns-out"))
                    put(JSONObject().put("type", "field").put("ip", JSONArray(PRIVATE)).put("outboundTag", "direct"))
                    // Мобильная сеть: QUIC (UDP 443) поверх туннеля на потерях работает хуже TCP —
                    // блокируем, браузеры и YouTube мгновенно переходят на TCP/TLS.
                    if (mobile) put(JSONObject().put("type", "field").put("network", "udp").put("port", "443")
                        .put("outboundTag", "block"))
                    put(JSONObject().put("type", "field").put("network", "tcp,udp").put("balancerTag", "best"))
                }))
            .put("policy", JSONObject()
                .put("levels", JSONObject().put("0", JSONObject()
                    // слабый сигнал: даём рукопожатию больше времени; простой держим 10 мин (пуш-уведомления)
                    .put("handshake", if (mobile) 8 else 4).put("connIdle", 600)
                    .put("uplinkOnly", if (mobile) 2 else 1).put("downlinkOnly", if (mobile) 5 else 1)))
                .put("system", JSONObject().put("statsOutboundUplink", false).put("statsOutboundDownlink", false)))
        return config.toString()
    }

    /**
     * Настройки сокетов и мультиплекса для каждого сервера.
     *  - keepalive чаще на мобильной сети: операторский NAT рвёт «тихие» соединения через 30–60 с;
     *  - адрес сервера резолвим только в IPv4: у мобильных операторов IPv6 часто сломан — без задержек на нём;
     *  - mux на мобильной сети для ws/httpupgrade/tcp без Vision: новые вкладки и запросы открываются
     *    без нового TCP+TLS рукопожатия (минус 1–2 RTT, на 4G это 100–300 мс на каждое соединение).
     *    Vision (Reality) и XHTTP/gRPC мультиплексируют сами — им mux не нужен.
     */
    private fun tune(ob: JSONObject): JSONObject {
        val st = ob.optJSONObject("streamSettings") ?: JSONObject().also { ob.put("streamSettings", it) }
        val so = st.optJSONObject("sockopt") ?: JSONObject()
        so.put("tcpKeepAliveIdle", if (mobile) 20 else 30)
            .put("tcpKeepAliveInterval", if (mobile) 10 else 15)
            .put("domainStrategy", "UseIPv4")
        st.put("sockopt", so)

        val proto = ob.optString("protocol")
        val net = st.optString("network").ifEmpty { "raw" }
        val users = ob.optJSONObject("settings")?.optJSONArray("vnext")?.optJSONObject(0)?.optJSONArray("users")
        val hasFlow = users?.optJSONObject(0)?.optString("flow").orEmpty().isNotEmpty()
        val muxOk = mobile && proto in setOf("vless", "vmess", "trojan") && !hasFlow &&
            net in setOf("raw", "tcp", "ws", "httpupgrade")
        ob.remove("mux")
        if (muxOk) ob.put("mux", JSONObject().put("enabled", true).put("concurrency", 4)
            .put("xudpConcurrency", 8).put("xudpProxyUDP443", "reject"))
        return ob
    }

    /**
     * Конфиг hev-socks5-tunnel 2.9.x: TUN → локальный SOCKS Xray.
     * Большой MTU внутри туннеля (пакеты не уходят в сеть как есть — их несёт TCP-соединение Xray):
     * меньше пакетов → меньше нагрузка на процессор и батарею, выше скорость.
     */
    fun tunnelYaml(mtu: Int): String = """
        tunnel:
          mtu: $mtu
          ipv4: 10.10.14.1
          ipv6: 'fd66:6c65:7663::1'
        socks5:
          port: $SOCKS_PORT
          address: 127.0.0.1
          udp: 'udp'
        misc:
          task-stack-size: 86016
          tcp-buffer-size: ${if (mobile) 65536 else 131072}
          connect-timeout: ${if (mobile) 10000 else 5000}
          read-write-timeout: 600000
          log-level: warn
    """.trimIndent()
}
