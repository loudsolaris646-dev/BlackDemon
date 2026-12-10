package online.layersync.blackdemon.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import online.layersync.blackdemon.vpn.XrayConfig
import java.net.URL

object Config {
    const val SUB_HOST = "https://sub.layersync.online"   // базовая ссылка подписки
    const val SHOP_URL = "https://layersync.online"       // кнопка «корзина» открывает этот сайт
    const val USER_AGENT = "v2rayNG/1.10.0"                // Remnawave отдаёт список ссылок для этого UA
    const val BOT_URL = "https://t.me/BlackDemonkvn_bot"   // оплата / продление ранга
}

/** Ранги (тарифы). Названия и условия — сверьте с ботом; цены в приложении не показываем, оплата в боте. */
data class Plan(val name: String, val terms: String, val perks: List<String> = emptyList(),
                val featured: Boolean = false, val gold: Boolean = false)

val PLANS = listOf(
    Plan("Imp", "1 месяц · 1 устройство"),
    Plan("Demon", "3 месяца · 3 устройства", listOf("Все круги", "Без логов", "Обход белых списков"), featured = true),
    Plan("Archdemon", "12 месяцев · 5 устройств", gold = true),
)

/** Сколько дней осталось по заголовку subscription-userinfo (expire=unix-время). */
fun daysLeft(userInfo: String): Int? {
    val exp = Regex("expire=(\\d+)").find(userInfo)?.groupValues?.get(1)?.toLongOrNull() ?: return null
    if (exp <= 0L) return null
    return ((exp * 1000 - System.currentTimeMillis()) / 86_400_000L).toInt().coerceAtLeast(0)
}

/** Номер «круга» римскими цифрами: 1 → I, 4 → IV. */
fun roman(n: Int): String {
    var x = n; val sb = StringBuilder()
    listOf(10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I").forEach { (v, r) -> while (x >= v) { sb.append(r); x -= v } }
    return sb.toString()
}

data class Server(val name: String, val host: String, val port: Int, val link: String)
data class Fetched(val servers: List<Server>, val title: String, val userInfo: String)

class Store(ctx: Context) {
    private val sp = ctx.getSharedPreferences("blackdemon", Context.MODE_PRIVATE)
    var subUrl: String
        get() = sp.getString("sub", "") ?: ""
        set(v) = sp.edit().putString("sub", v).apply()
    var links: List<String>
        get() = (sp.getString("links", "") ?: "").lines().filter { it.isNotBlank() }
        set(v) = sp.edit().putString("links", v.joinToString("\n")).apply()
    var selected: Int
        get() = sp.getInt("selected", 0)
        set(v) = sp.edit().putInt("selected", v).apply()
    var provider: String
        get() = sp.getString("provider", "") ?: ""
        set(v) = sp.edit().putString("provider", v).apply()
    var userInfo: String
        get() = sp.getString("userinfo", "") ?: ""
        set(v) = sp.edit().putString("userinfo", v).apply()
    /** Сервер выбран вручную — тогда автовыбор по пингу не трогает выбор. */
    var manual: Boolean
        get() = sp.getBoolean("manual", false)
        set(v) = sp.edit().putBoolean("manual", v).apply()
    /** Пакеты приложений, которые ходят в сеть мимо VPN. */
    var bypass: Set<String>
        get() = sp.getStringSet("bypass", emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet("bypass", v.toSet()).apply()
    /** Сбрасывает подписку, но сохраняет список исключений. */
    fun clear() { val keep = bypass; sp.edit().clear().apply(); bypass = keep }
}

object SubscriptionRepo {
    /** Принимает полную ссылку, blackdemon://import/..., или просто токен (short UUID) — и добавляет sub.layersync.online. */
    fun normalize(input: String): String? {
        val t = input.trim()
        return when {
            t.startsWith("blackdemon://import/") -> Uri.decode(t.removePrefix("blackdemon://import/"))
            t.startsWith("https://") -> t
            Regex("[A-Za-z0-9_-]{6,}").matches(t) -> "${Config.SUB_HOST}/$t"
            else -> null
        }
    }

    suspend fun fetch(url: String): Fetched = withContext(Dispatchers.IO) {
        val first = http(url, Config.USER_AGENT)
        var servers = parse(first.body)
        if (servers.isEmpty()) error("В подписке нет серверов")
        servers = repairReality(servers, first.body)
        if (servers.any { XrayConfig.needsRealityRepair(it.link) }) {
            // Тот же хост, другой клиент: у v2ray-ссылки иногда pbk=заглушка, а в clash/sing-box ключ настоящий.
            for (ua in listOf("mihomo/1.19.0", "singbox")) {
                val alt = runCatching { http(url, ua).body }.getOrNull() ?: continue
                servers = repairReality(servers, alt)
                if (servers.none { XrayConfig.needsRealityRepair(it.link) }) break
            }
        }
        Fetched(servers, first.title, first.userInfo)
    }

    private fun repairReality(servers: List<Server>, body: String): List<Server> {
        val found = XrayConfig.harvestKeys(body)
        if (found.isEmpty()) return servers
        return servers.map { s ->
            if (!XrayConfig.needsRealityRepair(s.link)) s
            else {
                val key = found.firstOrNull { s.host.isNotBlank() && it.context.contains(s.host) }?.key
                    ?: found.map { it.key }.distinct().singleOrNull()
                    ?: found.first().key
                s.copy(link = XrayConfig.withRealityKey(s.link, key))
            }
        }
    }

    private data class HttpBody(val body: String, val title: String, val userInfo: String)

    private fun http(url: String, ua: String): HttpBody {
        val c = URL(url).openConnection() as HttpURLConnection
        c.instanceFollowRedirects = true
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", ua)
        try {
            if (c.responseCode != 200) error("HTTP ${c.responseCode}")
            val body = c.inputStream.bufferedReader().use { it.readText() }.trim()
            var title = c.getHeaderField("profile-title") ?: URL(url).host
            if (title.startsWith("base64:")) title = String(Base64.decode(title.removePrefix("base64:"), Base64.DEFAULT))
            return HttpBody(body, title, c.getHeaderField("subscription-userinfo") ?: "")
        } finally { c.disconnect() }
    }

    fun parse(body: String): List<Server> {
        val text = if (body.contains("://")) body else
            try { String(Base64.decode(body, Base64.DEFAULT)) } catch (e: Exception) { String(Base64.decode(body, Base64.URL_SAFE)) }
        return text.lines().mapNotNull { parseLink(it) }
    }

    fun parseLink(l: String): Server? {
        val s = l.trim()
        if (!(s.startsWith("vless://") || s.startsWith("trojan://") || s.startsWith("vmess://") || s.startsWith("ss://"))) return null
        if (s.startsWith("vmess://")) {
            return try {
                val json = org.json.JSONObject(String(Base64.decode(s.removePrefix("vmess://"), Base64.DEFAULT)))
                val host = json.optString("add")
                if (host.isBlank()) null else Server(json.optString("ps", host), host, json.optString("port").toIntOrNull() ?: 443, s)
            } catch (_: Exception) { null }
        }
        if (s.startsWith("ss://")) {
            val name = Uri.decode(s.substringAfter("#", ""))
            val host = s.substringAfter("@").substringBefore(":").substringBefore("#").ifBlank { "ss" }
            return Server(name.ifBlank { host }, host, s.substringAfterLast(":").substringBefore("#").toIntOrNull() ?: 443, s)
        }
        val u = Uri.parse(s)
        val host = u.host ?: return null
        return Server(u.fragment ?: host, host, if (u.port > 0) u.port else 443, s)
    }

    suspend fun tcpPing(host: String, port: Int): Int = withContext(Dispatchers.IO) {
        try {
            val t = System.nanoTime()
            Socket().use { it.connect(InetSocketAddress(host, port), 3000) }
            ((System.nanoTime() - t) / 1_000_000).toInt()
        } catch (e: Exception) { -1 }
    }
}
