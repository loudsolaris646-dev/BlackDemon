package online.layersync.blackdemon.vpn

import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.Inet4Address
import java.net.InetAddress

/** Превращает ссылку подписки в конфиг Xray с TUN-входом. */
object XrayConfig {
    /** Заглушки, которые панель иногда пишет вместо публичного ключа Reality. */
    private val placeholders = setOf(
        "", "missing_key", "none", "null", "undefined", "changeme",
        "your_public_key", "public_key", "publickey", "password",
    )

    fun build(link: String, mtu: Int = 1280, blockQuic: Boolean = true, ruDirect: Boolean = false): String {
        val ready = pinServer(link)
        val proxy = when {
            ready.startsWith("vmess://") -> vmess(ready)
            ready.startsWith("ss://") -> shadowsocks(ready)
            else -> vlessOrTrojan(ready)
        }
        val rules = JSONArray()
            .put(JSONObject().put("type", "field").put("inboundTag", JSONArray().put("tun")).put("port", 53).put("outboundTag", "dns-out"))
        serverIp(ready)?.let { ip ->
            rules.put(JSONObject().put("type", "field").put("ip", JSONArray().put("$ip/32")).put("outboundTag", "direct"))
        }
        rules.put(JSONObject().put("type", "field").put("ip", JSONArray().put("geoip:private")).put("outboundTag", "direct"))
        if (ruDirect) {
            rules.put(JSONObject().put("type", "field").put("domain", ruDomains()).put("outboundTag", "direct"))
            rules.put(JSONObject().put("type", "field").put("ip", JSONArray().put("geoip:ru")).put("outboundTag", "direct"))
        }
        if (blockQuic) {
            rules.put(JSONObject().put("type", "field").put("network", "udp").put("port", 443).put("outboundTag", "block"))
        }
        val dnsServers = JSONArray()
        if (ruDirect) {
            dnsServers.put(JSONObject()
                .put("address", "77.88.8.8")
                .put("port", 53)
                .put("detour", "direct")
                .put("skipFallback", true)
                .put("domains", ruDomains()))
        }
        dnsServers
            .put(JSONObject().put("address", "https://1.1.1.1/dns-query").put("detour", "proxy"))
            .put(JSONObject().put("address", "tcp://8.8.8.8").put("port", 53).put("detour", "proxy"))
        return JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("dns", JSONObject()
                .put("queryStrategy", "UseIPv4")
                .put("servers", dnsServers))
            .put("inbounds", JSONArray().put(JSONObject().put("tag", "tun").put("protocol", "tun")
                .put("settings", JSONObject().put("name", "xray0").put("mtu", mtu))
                .put("sniffing", JSONObject().put("enabled", true).put("routeOnly", !ruDirect)
                    .put("destOverride", JSONArray().put("http").put("tls").put("quic")))))
            .put("outbounds", JSONArray().put(proxy)
                .put(JSONObject().put("tag", "direct").put("protocol", "freedom")
                    .put("settings", JSONObject().put("domainStrategy", "UseIPv4")))
                .put(JSONObject().put("tag", "block").put("protocol", "blackhole"))
                .put(JSONObject().put("tag", "dns-out").put("protocol", "dns")))
            .put("routing", JSONObject()
                .put("domainStrategy", if (ruDirect) "IPIfNonMatch" else "AsIs")
                .put("rules", rules))
            .toString()
    }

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

    fun pinServer(link: String): String {
        if (link.startsWith("vmess://")) return link
        val host = try { Uri.parse(link).host } catch (_: Exception) { null } ?: return link
        if (isIp(host)) return link
        val ip = try {
            InetAddress.getAllByName(host).firstOrNull { it is Inet4Address }?.hostAddress
        } catch (_: Exception) { null } ?: return link
        val at = link.indexOf('@')
        if (at < 0 || !link.startsWith(host, at + 1)) return link
        val cut = at + 1 + host.length
        return link.substring(0, at + 1) + ip + link.substring(cut)
    }

    fun serverIp(link: String): String? {
        val host = try { Uri.parse(link).host } catch (_: Exception) { null } ?: return null
        return if (isIp(host) && !host.contains(':')) host else null
    }

    private fun isIp(host: String): Boolean {
        if (host.contains(':')) return true
        val p = host.split('.')
        return p.size == 4 && p.all { (it.toIntOrNull() ?: -1) in 0..255 }
    }

    fun needsRealityRepair(link: String): Boolean {
        if (!(link.startsWith("vless://") || link.startsWith("trojan://"))) return false
        val q = query(link)
        val sec = q.firstOrNull { it.first.equals("security", true) }?.second?.lowercase()
        val reality = sec == "reality" || q.any { it.first.equals("pbk", true) || it.first.equals("publickey", true) }
        return reality && realityKey(q) == null
    }

    fun withRealityKey(link: String, keyRaw: String): String {
        val key = normalizeKey(keyRaw) ?: return link
        val hash = link.indexOf('#')
        val base = if (hash >= 0) link.substring(0, hash) else link
        val frag = if (hash >= 0) link.substring(hash) else ""
        val qAt = base.indexOf('?')
        if (qAt < 0) return "$base?pbk=$key$frag"
        val head = base.substring(0, qAt + 1)
        val parts = base.substring(qAt + 1).split('&').toMutableList()
        var replaced = false
        for (i in parts.indices) {
            val eq = parts[i].indexOf('=')
            val name = if (eq >= 0) parts[i].substring(0, eq) else parts[i]
            if (name.equals("pbk", true)) {
                parts[i] = "pbk=$key"
                replaced = true
            }
        }
        if (!replaced) parts.add("pbk=$key")
        return head + parts.joinToString("&") + frag
    }

    fun harvestKeys(body: String): List<Harvested> {
        val texts = LinkedHashSet<String>()
        texts.add(body)
        decodeText(body)?.let { texts.add(it) }
        val re = Regex("""(?i)(?:public[-_]?key|"publicKey"|pbk)["']?\s*[:=]\s*["']?([A-Za-z0-9_\-+/=]{40,120})""")
        val found = LinkedHashMap<String, String>()
        for (text in texts) {
            for (m in re.findAll(text)) {
                val key = normalizeKey(m.groupValues[1]) ?: continue
                val from = (m.range.first - 1500).coerceAtLeast(0)
                val ctx = text.substring(from, m.range.first)
                found.putIfAbsent(key, ctx)
            }
        }
        return found.map { Harvested(it.key, it.value) }
    }

    data class Harvested(val key: String, val context: String)

    private fun vlessOrTrojan(link: String): JSONObject {
        val u = Uri.parse(link)
        val q = query(link)
        fun qv(k: String) = q.firstOrNull { it.first.equals(k, true) }?.second?.ifBlank { null }
        val net = qv("type") ?: "tcp"
        val sec = qv("security") ?: "none"
        val port = if (u.port > 0) u.port else 443
        val key = if (sec.equals("reality", true)) realityKey(q) else null
        if (sec.equals("reality", true) && key == null) {
            val got = qv("pbk") ?: qv("publicKey") ?: qv("password")
            val shown = when {
                got.isNullOrBlank() -> "пусто"
                got.length > 28 -> got.take(12) + "…"
                else -> got
            }
            error("В подписке вместо ключа Reality заглушка «$shown». Сеть не отключаю. В панели ноды открой профиль Xray → realitySettings, удали publicKey и вставь privateKey из команды xray x25519, сохрани и обнови подписку в профиле.")
        }
        val stream = stream(
            net, sec, qv("sni") ?: u.host ?: "", qv("fp"), key, qv("sid"), qv("spx"),
            qv("alpn"), qv("path"), qv("host"), qv("serviceName"), qv("mode"), qv("pqv"),
        )
        val proxy = JSONObject().put("tag", "proxy").put("streamSettings", stream)
        if (link.startsWith("vless://")) {
            val user = JSONObject().put("id", u.userInfo).put("encryption", qv("encryption") ?: "none")
            qv("flow")?.let { user.put("flow", it) }
            proxy.put("protocol", "vless").put("settings", JSONObject().put("vnext", JSONArray().put(
                JSONObject().put("address", u.host).put("port", port).put("users", JSONArray().put(user)))))
        } else {
            proxy.put("protocol", "trojan").put("settings", JSONObject().put("servers", JSONArray().put(
                JSONObject().put("address", u.host).put("port", port).put("password", Uri.decode(u.userInfo ?: "")))))
        }
        return proxy
    }

    private fun vmess(link: String): JSONObject {
        val raw = link.removePrefix("vmess://")
        val json = JSONObject(String(Base64.decode(raw, Base64.DEFAULT)))
        val host = json.optString("add")
        val port = json.optString("port").toIntOrNull() ?: 443
        val net = json.optString("net", "tcp")
        val tls = json.optString("tls")
        val sec = if (tls == "tls") "tls" else "none"
        val stream = stream(net, sec, json.optString("sni", host), json.optString("fp"), null, null, null,
            json.optString("alpn").ifBlank { null }, json.optString("path").ifBlank { "/" },
            json.optString("host").ifBlank { null }, json.optString("path"), null, null)
        val user = JSONObject().put("id", json.optString("id")).put("security", json.optString("scy", "auto"))
        return JSONObject().put("tag", "proxy").put("protocol", "vmess").put("streamSettings", stream)
            .put("settings", JSONObject().put("vnext", JSONArray().put(
                JSONObject().put("address", host).put("port", port).put("users", JSONArray().put(user)))))
    }

    private fun shadowsocks(link: String): JSONObject {
        val parsed = parseSs(link)
        return JSONObject().put("tag", "proxy").put("protocol", "shadowsocks")
            .put("settings", JSONObject().put("servers", JSONArray().put(
                JSONObject().put("address", parsed.host).put("port", parsed.port)
                    .put("method", parsed.method).put("password", parsed.password))))
    }

    private fun stream(
        net: String, sec: String, sni: String, fp: String?, pbk: String?, sid: String?, spx: String?,
        alpn: String?, path: String?, host: String?, service: String?, mode: String?, pqv: String?,
    ): JSONObject {
        val network = when (net) {
            "splithttp" -> "xhttp"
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
                .put("headers", JSONObject().put("Host", host ?: "")))
            "grpc" -> stream.put("grpcSettings", JSONObject().put("serviceName", service ?: ""))
            "xhttp" -> stream.put("xhttpSettings", JSONObject()
                .put("path", path ?: "/").put("host", host ?: "").put("mode", mode ?: "auto"))
        }
        stream.put("sockopt", JSONObject().put("domainStrategy", "UseIPv4"))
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

    private data class Ss(val host: String, val port: Int, val method: String, val password: String)

    private fun parseSs(link: String): Ss {
        val bare = link.removePrefix("ss://").substringBefore("#")
        val decoded = if (bare.contains("@")) {
            val user = bare.substringBefore("@")
            val rest = bare.substringAfter("@")
            val creds = decode(user).ifBlank { user }
            "$creds@$rest"
        } else decode(bare)
        val at = decoded.lastIndexOf('@')
        require(at > 0) { "битая ссылка ss" }
        val method = decoded.substring(0, at).substringBefore(":")
        val password = decoded.substring(0, at).substringAfter(":")
        val hp = decoded.substring(at + 1)
        val host = hp.substringBeforeLast(":")
        val port = hp.substringAfterLast(":").toIntOrNull() ?: 443
        return Ss(host, port, method, password)
    }

    private fun decode(value: String): String = decodeText(value) ?: ""

    private fun decodeText(value: String): String? {
        val compact = value.trim().replace("\n", "").replace("\r", "")
        if (compact.length < 16) return null
        return try {
            String(Base64.decode(compact, Base64.DEFAULT))
        } catch (_: Exception) {
            try {
                String(Base64.decode(compact, Base64.URL_SAFE))
            } catch (_: Exception) {
                null
            }
        }
    }
}
