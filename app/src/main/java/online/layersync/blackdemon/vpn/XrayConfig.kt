package online.layersync.blackdemon.vpn

import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/** Превращает ссылку подписки в конфиг Xray с TUN-входом. */
object XrayConfig {
    /** Заглушки, которые панель иногда пишет вместо публичного ключа Reality. */
    private val placeholders = setOf(
        "", "missing_key", "none", "null", "undefined", "changeme",
        "your_public_key", "public_key", "publickey", "password",
    )

    /**
     * @param ip адрес сервера, если он уже известен (ядро не ходит за ним в DNS через ещё не поднятый туннель)
     * @param cellular мобильная сеть: меньший MTU, частые keepalive и более быстрая смена соединений
     */
    fun build(link: String, ip: String?, cellular: Boolean, ruDirect: Boolean, packetUp: Boolean = false): String {
        val proxy = vlessOrTrojan(link, ip, cellular, packetUp)
        val rules = JSONArray()
            .put(rule("dns-out").put("inboundTag", JSONArray().put("tun")).put("port", 53))
        ip?.let { rules.put(rule("direct").put("ip", JSONArray().put("$it/32"))) }
        rules.put(rule("direct").put("ip", JSONArray().put("geoip:private")))
        if (ruDirect) {
            rules.put(rule("direct").put("domain", ruDomains()))
            rules.put(rule("direct").put("ip", JSONArray().put("geoip:ru")))
        }
        // QUIC в мобильной сети теряется первым: приложения сразу переходят на TCP
        if (cellular) rules.put(rule("block").put("network", "udp").put("port", 443))
        val dns = JSONArray()
        if (ruDirect) dns.put(JSONObject().put("address", "77.88.8.8").put("port", 53).put("skipFallback", true).put("domains", ruDomains()))
        dns.put("https://1.1.1.1/dns-query").put("tcp://8.8.8.8")
        return JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("dns", JSONObject().put("queryStrategy", "UseIPv4").put("servers", dns))
            .put("policy", JSONObject().put("levels", JSONObject().put("0", JSONObject()
                .put("handshake", 8).put("connIdle", 300).put("uplinkOnly", 2).put("downlinkOnly", 5))))
            .put("inbounds", JSONArray().put(JSONObject().put("tag", "tun").put("protocol", "tun")
                .put("settings", JSONObject().put("name", "xray0").put("mtu", mtu(cellular)))
                .put("sniffing", JSONObject().put("enabled", true).put("routeOnly", !ruDirect)
                    .put("destOverride", JSONArray().put("http").put("tls").put("quic")))))
            .put("outbounds", JSONArray().put(proxy)
                .put(JSONObject().put("tag", "direct").put("protocol", "freedom")
                    .put("streamSettings", JSONObject().put("sockopt", JSONObject().put("domainStrategy", "UseIPv4"))))
                .put(JSONObject().put("tag", "block").put("protocol", "blackhole"))
                .put(JSONObject().put("tag", "dns-out").put("protocol", "dns")))
            .put("routing", JSONObject()
                .put("domainStrategy", if (ruDirect) "IPIfNonMatch" else "AsIs")
                .put("rules", rules))
            .toString()
    }

    fun mtu(cellular: Boolean) = if (cellular) 1280 else 1420

    private fun rule(out: String) = JSONObject().put("type", "field").put("outboundTag", out)

    /** Домены, которые резолвятся и открываются с телефона, а не через узел. */
    private fun ruDomains(): JSONArray = JSONArray()
        .put("geosite:category-ru")
        .put("geosite:category-gov-ru")
        .put("geosite:category-media-ru")
        .put("regexp:\\.ru$")
        .put("regexp:\\.su$")
        .put("regexp:\\.xn--p1ai$")
        .put("domain:yandex.ru")
        .put("domain:yandex.net")
        .put("domain:yandex.com")
        .put("domain:ya.ru")
        .put("domain:yastatic.net")
        .put("domain:vk.com")
        .put("domain:vk.ru")
        .put("domain:vk.me")
        .put("domain:vkvideo.ru")
        .put("domain:userapi.com")
        .put("domain:vk-cdn.net")
        .put("domain:ok.ru")
        .put("domain:mail.ru")
        .put("domain:ozon.ru")
        .put("domain:ozon.com")
        .put("domain:wildberries.ru")
        .put("domain:wb.ru")
        .put("domain:megamarket.ru")
        .put("domain:market.yandex.ru")
        .put("domain:avito.ru")
        .put("domain:avito.st")
        .put("domain:gosuslugi.ru")
        .put("domain:gu-st.ru")
        .put("domain:nalog.gov.ru")
        .put("domain:nalog.ru")
        .put("domain:mos.ru")
        .put("domain:mosreg.ru")
        .put("domain:gibdd.ru")
        .put("domain:sudrf.ru")
        .put("domain:cbr.ru")
        .put("domain:sber.ru")
        .put("domain:sberbank.ru")
        .put("domain:sberbank.com")
        .put("domain:tbank.ru")
        .put("domain:tinkoff.ru")
        .put("domain:alfabank.ru")
        .put("domain:vtb.ru")
        .put("domain:gazprombank.ru")
        .put("domain:psbank.ru")
        .put("domain:mts.ru")
        .put("domain:megafon.ru")
        .put("domain:beeline.ru")
        .put("domain:tele2.ru")
        .put("domain:t2.ru")
        .put("domain:yota.ru")
        .put("domain:rt.ru")
        .put("domain:domru.ru")
        .put("domain:kinopoisk.ru")
        .put("domain:hd.kinopoisk.ru")
        .put("domain:rutube.ru")
        .put("domain:dzen.ru")
        .put("domain:ivi.ru")
        .put("domain:okko.tv")
        .put("domain:more.tv")
        .put("domain:wink.ru")
        .put("domain:smotrim.ru")
        .put("domain:kion.ru")
        .put("domain:2gis.ru")
        .put("domain:2gis.com")
        .put("domain:hh.ru")
        .put("domain:rabota.ru")
        .put("domain:superjob.ru")
        .put("domain:cian.ru")
        .put("domain:domclick.ru")
        .put("domain:auto.ru")
        .put("domain:rzd.ru")
        .put("domain:aeroflot.ru")
        .put("domain:s7.ru")
        .put("domain:utair.ru")
        .put("domain:pobeda.aero")
        .put("domain:pochta.ru")
        .put("domain:cdek.ru")
        .put("domain:boxberry.ru")
        .put("domain:dpd.ru")
        .put("domain:dns-shop.ru")
        .put("domain:mvideo.ru")
        .put("domain:citilink.ru")
        .put("domain:detmir.ru")
        .put("domain:lenta.com")
        .put("domain:magnit.ru")
        .put("domain:perekrestok.ru")
        .put("domain:samokat.ru")
        .put("domain:kuper.ru")
        .put("domain:gismeteo.ru")
        .put("domain:rbc.ru")
        .put("domain:lenta.ru")
        .put("domain:kommersant.ru")
        .put("domain:vedomosti.ru")

    private fun vlessOrTrojan(link: String, ip: String?, cellular: Boolean, packetUp: Boolean): JSONObject {
        val u = Uri.parse(link)
        val q = query(link)
        fun qv(k: String) = q.firstOrNull { it.first.equals(k, true) }?.second?.ifBlank { null }
        val sec = qv("security") ?: "none"
        val port = if (u.port > 0) u.port else 443
        val key = if (sec.equals("reality", true)) realityKey(q) else null
        if (sec.equals("reality", true) && key == null) error("Ключ сервера повреждён. Обновите подписку или напишите в поддержку")
        val stream = stream(
            qv("type") ?: "raw", sec, qv("sni") ?: u.host ?: "", qv("fp"), key, qv("sid"), qv("spx"),
            qv("alpn"), qv("path"), qv("host"), qv("serviceName"), if (packetUp) "packet-up" else qv("mode"), qv("pqv"), cellular,
        )
        val address = ip ?: u.host
        val proxy = JSONObject().put("tag", "proxy").put("streamSettings", stream)
        if (link.startsWith("vless://")) {
            // Плоский формат: ядро 26.12 отказалось от списков vnext и servers
            val s = JSONObject().put("address", address).put("port", port).put("id", u.userInfo).put("encryption", qv("encryption") ?: "none")
            qv("flow")?.let { s.put("flow", it) }
            proxy.put("protocol", "vless").put("settings", s)
        } else {
            proxy.put("protocol", "trojan").put("settings", JSONObject()
                .put("address", address).put("port", port).put("password", Uri.decode(u.userInfo ?: "")))
        }
        return proxy
    }

    private fun stream(
        net: String, sec: String, sni: String, fp: String?, pbk: String?, sid: String?, spx: String?,
        alpn: String?, path: String?, host: String?, service: String?, mode: String?, pqv: String?, cellular: Boolean,
    ): JSONObject {
        val network = when (net) {
            "splithttp" -> "xhttp"
            "tcp" -> "raw"
            else -> net
        }
        val stream = JSONObject().put("network", network).put("security", sec)
        when (sec) {
            "reality" -> {
                val reality = JSONObject()
                    .put("serverName", sni)
                    .put("fingerprint", fp?.ifBlank { null } ?: "chrome")
                    .put("password", pbk ?: "")
                    .put("shortId", validShortId(sid))
                    .put("spiderX", validSpider(spx))
                normalizeKey(pqv, 1952)?.let { reality.put("mldsa65Verify", it) }
                stream.put("realitySettings", reality)
            }
            "tls" -> stream.put("tlsSettings", JSONObject()
                .put("serverName", sni).put("fingerprint", fp?.ifBlank { null } ?: "chrome")
                .apply { alpn?.takeIf { it.isNotBlank() }?.let { put("alpn", JSONArray(it.split(","))) } })
        }
        when (network) {
            "ws" -> stream.put("wsSettings", JSONObject().put("path", path ?: "/")
                .put("host", host ?: ""))
            "grpc" -> stream.put("grpcSettings", JSONObject().put("serviceName", service ?: "")
                .put("idle_timeout", if (cellular) 20 else 60).put("health_check_timeout", 10))
            "xhttp" -> stream.put("xhttpSettings", JSONObject()
                .put("path", path ?: "/").put("host", host ?: "").put("mode", mode ?: "auto")
                // NAT оператора забывает молчащие соединения: пингуем каждые 20 с и регулярно открываем новые
                .put("extra", JSONObject().put("xmux", JSONObject()
                    .put("maxConcurrency", "8-16").put("hMaxRequestTimes", "600-900")
                    .put("hMaxReusableSecs", if (cellular) "300-600" else "1800-3000")
                    .put("hKeepAlivePeriod", if (cellular) 20 else 45))))
        }
        // Мёртвое соединение закрывается за 15–30 с, а не висит до системного таймаута
        stream.put("sockopt", JSONObject().put("domainStrategy", "UseIPv4")
            .put("tcpKeepAliveIdle", if (cellular) 20 else 45).put("tcpKeepAliveInterval", 10)
            .put("tcpUserTimeout", if (cellular) 15_000 else 30_000))
        return stream
    }

    private fun query(link: String): List<Pair<String, String>> {
        val bare = link.substringBefore('#')
        val qAt = bare.indexOf('?')
        if (qAt < 0) return emptyList()
        return bare.substring(qAt + 1).split('&').mapNotNull { part ->
            val eq = part.indexOf('=')
            if (eq <= 0) null
            else pctDecode(part.substring(0, eq)) to pctDecode(part.substring(eq + 1))
        }
    }

    private fun pctDecode(value: String): String {
        val bytes = ArrayList<Byte>(value.length)
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '%' && i + 2 < value.length) {
                val b = value.substring(i + 1, i + 3).toIntOrNull(16)
                if (b != null) {
                    bytes.add(b.toByte())
                    i += 3
                    continue
                }
            }
            bytes.add(c.code.toByte())
            i++
        }
        return String(bytes.toByteArray(), Charsets.UTF_8)
    }

    private fun realityKey(q: List<Pair<String, String>>): String? {
        val names = listOf("pbk", "publickey", "password", "pubkey")
        val ordered = names.flatMap { name -> q.filter { it.first.equals(name, true) }.map { it.second } } +
            q.map { it.second }
        return ordered.firstNotNullOfOrNull { normalizeKey(it) }
    }

    fun normalizeKey(raw: String?, size: Int = 32): String? {
        if (raw.isNullOrBlank()) return null
        var s = raw.trim().trim('"').trim('\'')
        s = s.replace(' ', '+')
        if (s.lowercase() in placeholders) return null
        val min = if (size == 32) 40 else 2000
        val max = if (size == 32) 120 else 2800
        if (s.length !in min..max) return null
        val bytes = b64(s) ?: return null
        if (bytes.size != size) return null
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP).trimEnd('=')
    }

    private fun b64(s: String): ByteArray? {
        val pad = when (s.length % 4) {
            0 -> s
            2 -> s + "=="
            3 -> s + "="
            else -> return null
        }.replace('-', '+').replace('_', '/')
        return try {
            Base64.decode(pad, Base64.DEFAULT)
        } catch (_: Exception) {
            null
        }
    }

    private fun validShortId(sid: String?): String {
        val s = sid?.trim()?.lowercase().orEmpty()
        if (s.length > 16 || s.length % 2 != 0 || s.any { it !in '0'..'9' && it !in 'a'..'f' }) return ""
        return s
    }

    private fun validSpider(spx: String?): String {
        val s = spx?.trim().orEmpty()
        return if (s.startsWith("/")) s else "/"
    }
}
