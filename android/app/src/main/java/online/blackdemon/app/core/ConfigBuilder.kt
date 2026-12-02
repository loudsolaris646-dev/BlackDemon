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
            outbounds.put(JSONObject(n.outbound.toString()).put("tag", "out-$i"))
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
                .put("rules", JSONArray()
                    // DNS-запросы из туннеля → встроенный DNS Xray (через прокси, DoH)
                    .put(JSONObject().put("type", "field").put("inboundTag", JSONArray().put("socks-in"))
                        .put("port", "53").put("network", "udp").put("outboundTag", "dns-out"))
                    .put(JSONObject().put("type", "field").put("ip", JSONArray(PRIVATE)).put("outboundTag", "direct"))
                    .put(JSONObject().put("type", "field").put("network", "tcp,udp").put("balancerTag", "best"))))
            .put("policy", JSONObject()
                .put("levels", JSONObject().put("0", JSONObject()
                    .put("handshake", 4).put("connIdle", 300).put("uplinkOnly", 1).put("downlinkOnly", 1)))
                .put("system", JSONObject().put("statsOutboundUplink", false).put("statsOutboundDownlink", false)))
        return config.toString()
    }

    /** Конфиг hev-socks5-tunnel: TUN → локальный SOCKS Xray. */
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
          task-stack-size: 81920
          tcp-read-write-timeout: 300000
          udp-read-write-timeout: 60000
          log-level: warn
    """.trimIndent()
}
