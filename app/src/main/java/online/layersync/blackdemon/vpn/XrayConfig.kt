import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/** Превращает ссылку подписки в конфиг Xray с TUN-входом. */
object XrayConfig {
    fun build(link: String): String {
        val proxy = when {
            link.startsWith("vmess://") -> vmess(link)
            link.startsWith("ss://") -> shadowsocks(link)
            else -> vlessOrTrojan(link)
        }
        return JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("dns", JSONObject().put("servers", JSONArray().put("1.1.1.1").put("8.8.8.8")))
            .put("inbounds", JSONArray().put(JSONObject().put("tag", "tun").put("protocol", "tun")
                .put("settings", JSONObject().put("name", "xray0").put("mtu", 1500))
                .put("sniffing", JSONObject().put("enabled", true)
                    .put("destOverride", JSONArray().put("http").put("tls").put("quic")))))
            .put("outbounds", JSONArray().put(proxy)
                .put(JSONObject().put("tag", "direct").put("protocol", "freedom"))
                .put(JSONObject().put("tag", "block").put("protocol", "blackhole")))
            .put("routing", JSONObject().put("domainStrategy", "IPIfNonMatch").put("rules", JSONArray().put(
                JSONObject().put("type", "field").put("ip", JSONArray().put("geoip:private")).put("outboundTag", "direct"))))
            .toString()
    }

    private fun vlessOrTrojan(link: String): JSONObject {
        val u = Uri.parse(link)
        fun q(k: String) = u.getQueryParameter(k)
        val net = q("type") ?: "tcp"
        val sec = q("security") ?: "none"
        val port = if (u.port > 0) u.port else 443
        val stream = stream(net, sec, q("sni") ?: u.host ?: "", q("fp"), q("pbk"), q("sid"), q("spx"), q("alpn"), q("path"), q("host"), q("serviceName"), q("mode"))
        val proxy = JSONObject().put("tag", "proxy").put("streamSettings", stream)
        if (link.startsWith("vless://")) {
            val user = JSONObject().put("id", u.userInfo).put("encryption", q("encryption") ?: "none")
            q("flow")?.takeIf { it.isNotEmpty() }?.let { user.put("flow", it) }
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
            json.optString("host").ifBlank { null }, json.optString("path"), null)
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
        alpn: String?, path: String?, host: String?, service: String?, mode: String?,
    ): JSONObject {
        val stream = JSONObject().put("network", if (net == "splithttp") "xhttp" else net).put("security", sec)
        when (sec) {
            "reality" -> stream.put("realitySettings", JSONObject()
                .put("serverName", sni).put("fingerprint", fp?.ifBlank { null } ?: "chrome")
                .put("publicKey", pbk ?: "").put("shortId", sid ?: "").put("spiderX", spx ?: ""))
            "tls" -> stream.put("tlsSettings", JSONObject()
                .put("serverName", sni).put("fingerprint", fp?.ifBlank { null } ?: "chrome")
                .apply { alpn?.takeIf { it.isNotBlank() }?.let { put("alpn", JSONArray(it.split(","))) } })
        }
        when (net) {
            "ws" -> stream.put("wsSettings", JSONObject().put("path", path ?: "/")
                .put("headers", JSONObject().put("Host", host ?: "")))
            "grpc" -> stream.put("grpcSettings", JSONObject().put("serviceName", service ?: ""))
            "xhttp", "splithttp" -> stream.put("xhttpSettings", JSONObject()
                .put("path", path ?: "/").put("host", host ?: "").put("mode", mode ?: "auto"))
        }
        return stream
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

    private fun decode(value: String): String = try {
        String(Base64.decode(value, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING))
    } catch (_: Exception) {
        try { String(Base64.decode(value, Base64.DEFAULT)) } catch (_: Exception) { "" }
    }
}
