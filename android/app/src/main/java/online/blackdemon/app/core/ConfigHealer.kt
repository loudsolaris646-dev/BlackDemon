package online.blackdemon.app.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * Самолечение конфига Xray: если ядро на телефоне отказалось его принять («failed to parse json config»),
 * убираем то, что мешает, и пробуем снова — пользователь не должен видеть ошибку из-за одного кривого сервера
 * или поля, которое эта версия ядра не понимает.
 *
 * Шаги (каждый вызов — следующий шаг, null — лечить больше нечего):
 *  1. в ошибке есть тег сервера out-N → убираем только его;
 *  2. ошибка про geosite/geoip → убираем правила маршрутизации с geo-списками;
 *  3. у всех серверов оставляем только базовые поля (без extra/xmux/finalmask/mux/лишних sockopt);
 *  4. убираем серверы с XHTTP (самый «новый» транспорт);
 *  5. оставляем только Reality и TLS по TCP.
 */
object ConfigHealer {
    private val TAG = Regex("""tag\s*[:=]?\s*"?(out-\d+)""")
    private val ANY_OUT = Regex("""\b(out-\d+)\b""")

    fun heal(config: String, error: String, step: Int): Pair<String, Int>? {
        val cfg = runCatching { JSONObject(config) }.getOrNull() ?: return null
        var s = step
        while (s < 5) {
            val fixed = when (s) {
                0 -> (TAG.find(error) ?: ANY_OUT.find(error))?.groupValues?.get(1)?.let { tag ->
                    removeOutbounds(cfg) { it.optString("tag") == tag }
                }
                1 -> if (Regex("geo(site|ip)|\\.dat|list not found|failed to load", RegexOption.IGNORE_CASE).containsMatchIn(error))
                    dropGeoRules(cfg) else false
                2 -> proxies(cfg).fold(false) { acc, ob -> strip(ob) || acc }
                3 -> removeOutbounds(cfg) { net(it) in setOf("xhttp", "splithttp") }
                4 -> removeOutbounds(cfg) { net(it) !in setOf("raw", "tcp") }
                else -> false
            }
            s++
            // после шага 0 возвращаемся к нему же: в следующей ошибке может быть другой тег
            if (fixed == true && proxies(cfg).isNotEmpty()) return cfg.toString() to (if (s == 1) 0 else s)
        }
        return null
    }

    private fun proxies(cfg: JSONObject): List<JSONObject> {
        val outs = cfg.optJSONArray("outbounds") ?: return emptyList()
        return (0 until outs.length()).mapNotNull { outs.optJSONObject(it) }
            .filter { it.optString("tag").startsWith("out-") || it.optString("tag") == "proxy" }
    }

    private fun net(ob: JSONObject) =
        ob.optJSONObject("streamSettings")?.optString("network").orEmpty().ifEmpty { "raw" }

    /** Убирает подходящие серверы, но никогда не все. */
    private fun removeOutbounds(cfg: JSONObject, pred: (JSONObject) -> Boolean): Boolean {
        val outs = cfg.optJSONArray("outbounds") ?: return false
        val all = (0 until outs.length()).mapNotNull { outs.optJSONObject(it) }
        val proxy = { o: JSONObject -> o.optString("tag").startsWith("out-") || o.optString("tag") == "proxy" }
        val drop = all.filter { proxy(it) && pred(it) }
        if (drop.isEmpty() || drop.size == all.count(proxy)) return false
        val left = all.filter { it !in drop }
        cfg.put("outbounds", JSONArray(left))
        // запасной сервер балансировщика мог оказаться среди убранных — назначаем первый оставшийся,
        // иначе до первых замеров ядра трафику некуда идти
        val firstProxy = left.first(proxy).optString("tag")
        val tags = left.map { it.optString("tag") }.toSet()
        cfg.optJSONObject("routing")?.optJSONArray("balancers")?.let { bs ->
            for (i in 0 until bs.length()) bs.optJSONObject(i)?.let { if (it.optString("fallbackTag") !in tags) it.put("fallbackTag", firstProxy) }
        }
        return true
    }

    private fun dropGeoRules(cfg: JSONObject): Boolean {
        val rules = cfg.optJSONObject("routing")?.optJSONArray("rules") ?: return false
        val keep = JSONArray()
        var changed = false
        for (i in 0 until rules.length()) {
            val r = rules.optJSONObject(i) ?: continue
            if (r.toString().contains("geosite:") || r.toString().contains("geoip:")) changed = true else keep.put(r)
        }
        if (changed) cfg.getJSONObject("routing").put("rules", keep)
        // DNS тоже может ссылаться на geo-списки
        cfg.optJSONObject("dns")?.optJSONArray("servers")?.let { arr ->
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { it.remove("domains"); it.remove("expectIPs") }
        }
        return changed
    }

    /** Только то, что понимает любое ядро Xray последних двух лет. */
    private fun strip(ob: JSONObject): Boolean {
        val before = ob.toString()
        ob.keys().asSequence().toList().forEach { if (it !in setOf("tag", "protocol", "settings", "streamSettings")) ob.remove(it) }
        ob.optJSONObject("streamSettings")?.let { st ->
            st.keys().asSequence().toList().forEach {
                if (it !in setOf("network", "security", "tlsSettings", "realitySettings", "wsSettings", "grpcSettings",
                        "xhttpSettings", "splithttpSettings", "httpupgradeSettings", "rawSettings", "tcpSettings", "sockopt")) st.remove(it)
            }
            st.optJSONObject("sockopt")?.let { so ->
                so.keys().asSequence().toList().forEach { if (it !in setOf("tcpKeepAliveIdle", "tcpKeepAliveInterval")) so.remove(it) }
            }
            (st.optJSONObject("xhttpSettings") ?: st.optJSONObject("splithttpSettings"))?.let { x ->
                x.keys().asSequence().toList().forEach { if (it !in setOf("path", "host", "mode")) x.remove(it) }
            }
            st.optJSONObject("realitySettings")?.let { r ->
                r.keys().asSequence().toList().forEach {
                    if (it !in setOf("serverName", "fingerprint", "publicKey", "shortId", "spiderX")) r.remove(it)
                }
            }
            st.optJSONObject("tlsSettings")?.let { t ->
                t.keys().asSequence().toList().forEach {
                    if (it !in setOf("serverName", "fingerprint", "alpn", "allowInsecure")) t.remove(it)
                }
            }
        }
        return ob.toString() != before
    }
}
