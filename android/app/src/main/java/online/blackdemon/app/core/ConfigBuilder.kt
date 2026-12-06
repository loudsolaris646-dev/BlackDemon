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
    internal val mobile: Boolean,
    internal val routing: Routing = Routing(mode = RouteMode.ALL),
    /** Файлы geoip.dat/geosite.dat на месте (иначе — только правила по доменным зонам). */
    private val geo: Boolean = false,
    /** Результаты проверки транспортов: отпечаток сервера → задержка (мс), null — не работает. */
    private val rank: Map<String, Int?> = emptyMap(),
    /** Заранее найденные IP серверов (домен → IPv4): без DNS-запроса на каждое соединение. */
    private val resolved: Map<String, String> = emptyMap(),
    /** Параметры под текущую сеть (Wi-Fi / 5G / LTE / 3G). По умолчанию — из флага mobile. */
    internal val net: online.blackdemon.app.data.NetTune =
        (if (mobile) online.blackdemon.app.data.NetProfile.LTE else online.blackdemon.app.data.NetProfile.WIFI).tune,
) {
    companion object {

        /**
         * Порядок транспортов до первых проверок (под профили нод BlackDemon):
         * Reality Vision → Reality XHTTP → XHTTP/TLS → gRPC → HTTPUpgrade (дальше решают реальные проверки).
         */
        /** Вариант сервера с дроблением TLS ClientHello (обход DPI). */
        const val FRAG = "+frag"
        fun isFrag(n: Node) = n.transport.endsWith(FRAG)

        /**
         * Фрагментатор для обхода DPI: первый TLS-пакет (ClientHello с SNI) режется на куски 100–200 байт
         * с паузой 10–20 мс — сигнатурный анализ ТСПУ не собирает SNI и не рвёт соединение.
         */
        fun fragOutbound(): JSONObject = JSONObject().put("tag", "frag").put("protocol", "freedom")
            .put("settings", JSONObject().put("domainStrategy", "AsIs")
                .put("fragment", JSONObject().put("packets", "tlshello").put("length", "100-200").put("interval", "10-20")))
            .put("streamSettings", JSONObject().put("sockopt", JSONObject().put("tcpNoDelay", true)))

        fun transportPriority(kind: String): Int {
            val k = kind.removeSuffix(FRAG).removePrefix("vless-").removePrefix("vmess-").removePrefix("trojan-")
            return when {
                k.startsWith("reality") && (k.endsWith("tcp") || k.endsWith("raw")) -> 0
                k.startsWith("reality") && k.endsWith("xhttp") -> 1
                k.endsWith("xhttp") -> 2
                k.endsWith("grpc") -> 3
                k.endsWith("httpupgrade") || k.endsWith("ws") -> 4
                else -> 5
            }
        }

        /** Отпечаток сервера+транспорта для кэша проверок. */
        fun fp(n: Node): String = "${n.host}:${n.port}:${n.transport}:${n.outbound.toString().hashCode()}"

        /** Конфиг для проверки одного транспорта (Libv2ray.measureOutboundDelay). */
        fun probeConfig(n: Node, mobile: Boolean, resolved: Map<String, String>,
                        net: online.blackdemon.app.data.NetTune? = null): String {
            val b = if (net != null) ConfigBuilder(listOf(n), n.group, mobile, resolved = resolved, net = net)
                    else ConfigBuilder(listOf(n), n.group, mobile, resolved = resolved)
            return JSONObject()
                .put("log", JSONObject().put("loglevel", "none"))
                .put("outbounds", JSONArray().put(b.tune(JSONObject(n.outbound.toString()), isFrag(n)).put("tag", "proxy"))
                    .apply { if (isFrag(n)) put(fragOutbound()) })
                .toString()
        }
        internal const val RU_DNS = "77.88.8.8" // Яндекс DNS
        /** Российские доменные зоны (кириллические — в punycode). */
        internal val RU_ZONES = listOf("ru", "su", "xn--p1ai", "xn--d1acj3b", "xn--80adxhks", "xn--80asehdb",
            "xn--c1avg", "moscow", "tatar", "yandex")
        /**
         * Российские сервисы вне зон .ru/.рф (Яндекс, VK, Mail.ru, банки, маркетплейсы и их CDN) —
         * всегда напрямую, без VPN, во всех режимах и даже без geo-файлов.
         */
        internal val RU_SERVICES = listOf(
            "yandex.com", "yandex.net", "yandex.cloud", "yandexcloud.net", "yastatic.net", "yandex.by", "yandex.kz",
            "yandex.uz", "yandex.com.tr", "ya.cc", "kinopoisk.dev", "yango.com", "yandexadexchange.net", "adfox.net",
            "vk.com", "vk.me", "vk.link", "vk.cc", "vkontakte.com", "userapi.com", "vkuser.net", "vkuseraudio.net",
            "vkuservideo.net", "vk-cdn.net", "vkcache.com", "vk-portal.net", "mycdn.me", "ok.me", "odnoklassniki.com",
            "mail.com.ru", "vkvideo.com", "max.com",
            "sberbank.com", "sber.com", "sbrf.com", "tinkoff.com", "tbank.com", "alfabank.com", "vtb.com",
            "ozon.com", "ozone.com", "wildberries.com", "wb.com", "avito.st", "2gis.com", "2gis.io", "hh.com",
            "kaspersky.com", "drweb.com", "1c.com", "rambler.com", "rutube.com", "kion.com", "okko.tv", "ivi.tv",
        )

        /** Без geosite: основные заблокированные сервисы. */
        internal val BLOCKED_FALLBACK = listOf(
            "youtube.com", "youtu.be", "googlevideo.com", "ytimg.com", "ggpht.com", "youtube-nocookie.com",
            "instagram.com", "cdninstagram.com", "facebook.com", "fbcdn.net", "fb.com", "messenger.com",
            "whatsapp.com", "whatsapp.net", "twitter.com", "x.com", "twimg.com", "t.co",
            "telegram.org", "t.me", "telegram.me", "telesco.pe", "tdesktop.com",
            "discord.com", "discord.gg", "discordapp.com", "discordapp.net", "discord.media",
            "openai.com", "chatgpt.com", "oaistatic.com", "oaiusercontent.com", "claude.ai", "anthropic.com",
            "linkedin.com", "licdn.com", "medium.com", "soundcloud.com", "spotify.com", "scdn.co",
            "netflix.com", "nflxvideo.net", "patreon.com", "torproject.org", "rutracker.org", "proton.me",
        )
        internal val PRIVATE = listOf(
            "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "127.0.0.0/8",
            "169.254.0.0/16", "100.64.0.0/10", "fc00::/7", "fe80::/10", "::1/128",
        )
    }

    /** Страны из подписки + мост. */
    fun groupTags(): List<String> {
        val countries = nodes.filter { !it.isWl }.map { it.country }.toSortedSet()
        return countries.map { "c-$it" } + if (nodes.any { it.isWl }) listOf("wl") else emptyList()
    }

    /** Серверы выбранной страны в порядке предпочтения (общий для Xray и sing-box). */
    fun members(): List<Node> {
        val tags = groupTags()
        val group = if (selected in tags) selected else tags.first()
        return nodes.filter { it.group == group }.sortedWith(
            compareBy<Node>(
                { val f = fp(it); when { !rank.containsKey(f) -> 1; rank[f] == null -> 2; else -> 0 } },
                { rank[fp(it)] ?: Int.MAX_VALUE },
                { transportPriority(it.transport) },
            )
        )
    }

    fun build(): String {
        val tags = groupTags()
        val group = if (selected in tags) selected else tags.first()
        // Автовыбор транспорта: первым — самый быстрый из реально проверенных (он же запасной для балансировщика,
        // поэтому соединение работает сразу, до первых замеров ядра); неработающие — в конец.
        // Без данных проверок на мобильной сети первым ставим TCP (Reality/Vision) — быстрее всего поднимается.
        val members = nodes.filter { it.group == group }.sortedWith(
            compareBy<Node>(
                { val f = fp(it); when { !rank.containsKey(f) -> 1; rank[f] == null -> 2; else -> 0 } },
                { rank[fp(it)] ?: Int.MAX_VALUE },
                { transportPriority(it.transport) },
            )
        )

        val outbounds = JSONArray()
        members.forEachIndexed { i, n ->
            outbounds.put(tune(JSONObject(n.outbound.toString()), isFrag(n)).put("tag", "out-$i"))
        }
        if (members.any(::isFrag)) outbounds.put(fragOutbound())
        outbounds.put(JSONObject().put("tag", "direct").put("protocol", "freedom")
            .put("settings", JSONObject().put("domainStrategy", "UseIPv4")))
        outbounds.put(JSONObject().put("tag", "block").put("protocol", "blackhole"))
        outbounds.put(JSONObject().put("tag", "dns-out").put("protocol", "dns"))

        val config = JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("dns", dns())
            .put("inbounds", JSONArray().put(JSONObject()
                .put("tag", "socks-in").put("listen", "127.0.0.1").put("port", LocalProxy.port).put("protocol", "socks")
                // вход по паролю: чужие приложения не могут пустить трафик через туннель и узнать сервер
                .put("settings", JSONObject().put("auth", "password").put("udp", true).put("ip", "127.0.0.1")
                    .put("accounts", JSONArray().put(JSONObject().put("user", LocalProxy.user).put("pass", LocalProxy.pass))))
                .put("sniffing", JSONObject().put("enabled", true).put("routeOnly", true)
                    .put("destOverride", JSONArray().put("http").put("tls").put("quic")))))
            .put("outbounds", outbounds)
            .put("observatory", JSONObject()
                .put("subjectSelector", JSONArray().put("out-"))
                .put("probeUrl", BD.URL_TEST)
                .put("probeInterval", net.probe) // реже — меньше пробуждений радио и расход батареи
                .put("enableConcurrency", true))
            .put("routing", JSONObject()
                // IPIfNonMatch: если домен не попал ни в одно правило — проверяем IP по geoip:ru
                .put("domainStrategy", "IPIfNonMatch")
                .put("balancers", JSONArray().put(JSONObject()
                    .put("tag", "best").put("selector", JSONArray().put("out-"))
                    .put("strategy", JSONObject().put("type", "leastPing"))
                    .put("fallbackTag", "out-0")))
                .put("rules", rules()))
            .put("policy", JSONObject()
                .put("levels", JSONObject().put("0", JSONObject()
                    // слабый сигнал: даём рукопожатию больше времени; простой держим 10 мин (пуш-уведомления)
                    .put("handshake", net.handshake).put("connIdle", 600)
                    .put("uplinkOnly", net.uplinkOnly).put("downlinkOnly", net.downlinkOnly)))
                .put("system", JSONObject().put("statsOutboundUplink", false).put("statsOutboundDownlink", false)))
        return config.toString()
    }

    private fun rule(vararg kv: Pair<String, Any>) = JSONObject().put("type", "field").apply { kv.forEach { (k, v) -> put(k, v) } }
    private fun arr(items: Iterable<String>) = JSONArray().apply { items.forEach { put(it) } }
    private fun arr(vararg items: String) = arr(items.asList())

    /** Российские домены: зоны .ru/.su/.рф и др. + списки сервисов из geosite. */
    private val ruDomains: List<String>
        get() = RU_ZONES.map { "regexp:\\.$it$" } + RU_SERVICES.map { "domain:$it" } + if (geo) listOf(
            "geosite:category-ru", "geosite:tld-ru", "geosite:category-gov-ru", "geosite:category-bank-ru",
            "geosite:yandex", "geosite:vk", "geosite:mailru", "geosite:tbank-ru", "geosite:mts-ru",
        ) else emptyList()

    /** Заблокированное и замедленное в РФ — всегда через VPN. */
    private val blockedDomains: List<String>
        get() = if (geo) listOf(
            "geosite:ru-blocked", "geosite:youtube", "geosite:telegram", "geosite:whatsapp", "geosite:meta",
            "geosite:instagram", "geosite:facebook", "geosite:twitter", "geosite:discord", "geosite:openai",
        ) else BLOCKED_FALLBACK.map { "domain:$it" }

    private fun dns(): JSONObject {
        val servers = JSONArray()
        // Российские сайты резолвим российским DNS напрямую — получаем ближайшие серверы CDN
        servers.put(JSONObject()
            .put("address", RU_DNS).put("port", 53)
            .put("domains", arr(ruDomains + routing.directDomains.map { "domain:$it" } +
                if (geo) listOf("geosite:ru-available-only-inside") else emptyList()))
            .put("skipFallback", true))
        servers.put("https://1.1.1.1/dns-query").put("https://8.8.8.8/dns-query")
        return JSONObject().put("servers", servers).put("queryStrategy", "UseIPv4")
    }

    private fun rules(): JSONArray = JSONArray().apply {
        // DNS-запросы из туннеля → встроенный DNS Xray
        // DNS на адрес туннеля (10.10.14.2) — и UDP, и TCP — отвечает ядро
        put(rule("inboundTag" to arr("socks-in"), "port" to "53", "network" to "tcp,udp", "outboundTag" to "dns-out"))
        put(rule("ip" to JSONArray(PRIVATE), "outboundTag" to "direct"))
        val mode = routing.mode
        put(rule("ip" to arr(RU_DNS), "outboundTag" to "direct"))
        // IPv6-адрес (браузер узнал его сам, через свой DNS) напрямую не отправляем: в мобильных сетях
        // IPv6 часто нет, и прямое соединение сразу сбрасывается (ERR_CONNECTION_RESET на российских сайтах).
        // Через сервер IPv6 работает.
        put(rule("ip" to arr("::/0"), "balancerTag" to "best"))
        // зарубежный DoH — только через VPN
        put(rule("ip" to arr("1.1.1.1", "8.8.8.8"), "balancerTag" to "best"))
        // свои правила пользователя — важнее всего остального
        if (routing.proxyDomains.isNotEmpty())
            put(rule("domain" to arr(routing.proxyDomains.map { "domain:$it" }), "balancerTag" to "best"))
        if (routing.directDomains.isNotEmpty())
            put(rule("domain" to arr(routing.directDomains.map { "domain:$it" }), "outboundTag" to "direct"))

        // Российское — всегда напрямую, в любом режиме: Госуслуги, банки, Яндекс, VK, .ru/.рф, российские IP.
        // Узлы VPN режут РФ-адреса, а российские сайты не любят зарубежные IP — через VPN им делать нечего.
        if (geo) put(rule("domain" to arr("geosite:ru-available-only-inside"), "outboundTag" to "direct"))
        put(rule("domain" to arr(ruDomains), "outboundTag" to "direct"))
        if (geo) put(rule("ip" to arr("geoip:ru"), "outboundTag" to "direct"))

        if (mode == RouteMode.BLOCKED_ONLY) {
            put(rule("domain" to arr(blockedDomains), "balancerTag" to "best"))
            if (geo) put(rule("ip" to arr("geoip:ru-blocked", "geoip:telegram", "geoip:facebook", "geoip:twitter"),
                "balancerTag" to "best"))
        }
        // Мобильная сеть: QUIC (UDP 443) через туннель на потерях работает хуже TCP —
        // блокируем, браузеры и YouTube мгновенно переходят на TCP/TLS. Прямой трафик не трогаем.
        if (net.quicOff && mode != RouteMode.BLOCKED_ONLY)
            put(rule("network" to "udp", "port" to "443", "outboundTag" to "block"))
        // всё остальное
        if (mode == RouteMode.BLOCKED_ONLY) put(rule("network" to "tcp,udp", "outboundTag" to "direct"))
        else put(rule("network" to "tcp,udp", "balancerTag" to "best"))
    }

    /**
     * Настройки сокетов и мультиплекса для каждого сервера.
     *  - keepalive чаще на мобильной сети: операторский NAT рвёт «тихие» соединения через 30–60 с;
     *  - mux на мобильной сети для ws/httpupgrade/tcp без Vision: новые вкладки и запросы открываются
     *    без нового TCP+TLS рукопожатия (минус 1–2 RTT, на 4G это 100–300 мс на каждое соединение).
     *    Vision (Reality) и XHTTP/gRPC мультиплексируют сами — им mux не нужен.
     */
    internal fun tune(ob: JSONObject, frag: Boolean = false): JSONObject {
        val st = ob.optJSONObject("streamSettings") ?: JSONObject().also { ob.put("streamSettings", it) }
        preResolve(ob, st)
        // Маскировка под браузер: TLS-отпечаток Chrome, если сервер не задал свой (голый Go-TLS легко узнать DPI)
        when (st.optString("security")) {
            "tls" -> st.optJSONObject("tlsSettings")?.let { if (it.optString("fingerprint").isEmpty()) it.put("fingerprint", "chrome") }
            "reality" -> st.optJSONObject("realitySettings")?.let { if (it.optString("fingerprint").isEmpty()) it.put("fingerprint", "chrome") }
        }
        val so = st.optJSONObject("sockopt") ?: JSONObject()
        so.put("tcpKeepAliveIdle", net.kaIdle)
            .put("tcpKeepAliveInterval", net.kaInterval)
        // ВАЖНО: без sockopt.domainStrategy — иначе адрес сервера резолвится встроенным DNS Xray,
        // а тот ходит через этот же сервер → замкнутый круг, соединение не поднимается.
        so.remove("domainStrategy")
        so.put("tcpNoDelay", true)
        if (frag) so.put("dialerProxy", "frag") else so.remove("dialerProxy")
        st.put("sockopt", so)

        val proto = ob.optString("protocol")
        val netw = st.optString("network").ifEmpty { "raw" }
        val users = ob.optJSONObject("settings")?.optJSONArray("vnext")?.optJSONObject(0)?.optJSONArray("users")
        val hasFlow = users?.optJSONObject(0)?.optString("flow").orEmpty().isNotEmpty()
        val muxOk = net.mux > 0 && proto in setOf("vless", "vmess", "trojan") && !hasFlow &&
            netw in setOf("raw", "tcp", "ws", "httpupgrade")
        ob.remove("mux")
        if (muxOk) ob.put("mux", JSONObject().put("enabled", true).put("concurrency", net.mux)
            .put("xudpConcurrency", 8).put("xudpProxyUDP443", "reject"))
        return ob
    }

    /**
     * Домен сервера → IP, если это безопасно: имя для TLS/Reality (serverName) и Host для HTTP-транспортов
     * заданы явно, поэтому замена адреса на IP ничего не ломает, а каждое новое соединение не ждёт DNS.
     */
    private fun preResolve(ob: JSONObject, st: JSONObject) {
        val settings = ob.optJSONObject("settings") ?: return
        val srv = settings.optJSONArray("vnext")?.optJSONObject(0) ?: settings.optJSONArray("servers")?.optJSONObject(0) ?: return
        val host = srv.optString("address")
        val ip = resolved[host] ?: return
        val sec = st.optString("security").ifEmpty { "none" }
        val sni = when (sec) {
            "tls" -> st.optJSONObject("tlsSettings")?.optString("serverName").orEmpty()
            "reality" -> st.optJSONObject("realitySettings")?.optString("serverName").orEmpty()
            else -> ""
        }
        if (sec != "none" && sni.isEmpty()) return
        val net = st.optString("network").ifEmpty { "raw" }
        val hostHeader = when (net) {
            "ws" -> st.optJSONObject("wsSettings")?.optString("host").orEmpty()
            "httpupgrade" -> st.optJSONObject("httpupgradeSettings")?.optString("host").orEmpty()
            "xhttp", "splithttp" -> (st.optJSONObject("xhttpSettings") ?: st.optJSONObject("splithttpSettings"))?.optString("host").orEmpty()
            "grpc" -> if (sec == "none") st.optJSONObject("grpcSettings")?.optString("authority").orEmpty() else "-"
            else -> "-"
        }
        if (hostHeader.isEmpty()) return
        srv.put("address", ip)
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
          port: ${LocalProxy.port}
          address: 127.0.0.1
          username: '${LocalProxy.user}'
          password: '${LocalProxy.pass}'
          udp: 'udp'
        misc:
          task-stack-size: 86016
          tcp-buffer-size: ${net.buf}
          connect-timeout: ${net.connectTimeout}
          read-write-timeout: 600000
          log-level: warn
    """.trimIndent()
}
