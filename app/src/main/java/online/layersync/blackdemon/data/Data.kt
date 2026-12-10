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

/** Трафик из заголовка subscription-userinfo: upload, download, total (байты). */
fun trafficOf(userInfo: String): LongArray? {
    fun g(k: String): Long? = Regex("$k=(\\d+)").find(userInfo)?.groupValues?.get(1)?.toLongOrNull()
    val up = g("upload") ?: return null
    val down = g("download") ?: return null
    return longArrayOf(up, down, g("total") ?: 0L)
}

fun formatBytes(n: Long): String {
    if (n < 1024) return "$n Б"
    val units = listOf("КБ", "МБ", "ГБ", "ТБ")
    var v = n.toDouble(); var i = -1
    while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
    return "%.1f %s".format(v, units[i])
}

data class Place(val title: String, val flag: String)

private data class KnownPlace(val place: Place, val keys: List<String>)

private val PLACES = listOf(
    KnownPlace(Place("Польша", "🇵🇱"), listOf("польш", "poland", "warsaw", "waw")),
    KnownPlace(Place("Германия", "🇩🇪"), listOf("герман", "germany", "frankfurt", "berlin", "falkenstein")),
    KnownPlace(Place("Нидерланды", "🇳🇱"), listOf("нидер", "holland", "netherlands", "amsterdam")),
    KnownPlace(Place("Финляндия", "🇫🇮"), listOf("финлянд", "finland", "helsinki")),
    KnownPlace(Place("Швеция", "🇸🇪"), listOf("швец", "sweden", "stockholm")),
    KnownPlace(Place("Франция", "🇫🇷"), listOf("франц", "france", "paris")),
    KnownPlace(Place("Великобритания", "🇬🇧"), listOf("британ", "англи", "london", "uk-", "united kingdom")),
    KnownPlace(Place("США", "🇺🇸"), listOf("сша", "usa", "united states", "new york", "ashburn", "miami", "los angeles")),
    KnownPlace(Place("Турция", "🇹🇷"), listOf("турц", "turkey", "istanbul")),
    KnownPlace(Place("Казахстан", "🇰🇿"), listOf("казах", "kazakh", "almaty", "astana")),
    KnownPlace(Place("Россия", "🇷🇺"), listOf("росси", "russia", "moscow", "москва")),
    KnownPlace(Place("Латвия", "🇱🇻"), listOf("латви", "latvia", "riga")),
    KnownPlace(Place("Литва", "🇱🇹"), listOf("литв", "lithuania", "vilnius")),
    KnownPlace(Place("Эстония", "🇪🇪"), listOf("эстон", "estonia", "tallinn")),
    KnownPlace(Place("Сингапур", "🇸🇬"), listOf("сингап", "singapore")),
    KnownPlace(Place("Япония", "🇯🇵"), listOf("япон", "japan", "tokyo")),
    KnownPlace(Place("Гонконг", "🇭🇰"), listOf("гонконг", "hong kong", "hongkong")),
    KnownPlace(Place("Канада", "🇨🇦"), listOf("канад", "canada", "toronto")),
    KnownPlace(Place("Украина", "🇺🇦"), listOf("украин", "ukraine", "kyiv", "kiev")),
    KnownPlace(Place("Чехия", "🇨🇿"), listOf("чех", "czech", "prague")),
    KnownPlace(Place("Австрия", "🇦🇹"), listOf("австр", "austria", "vienna")),
    KnownPlace(Place("Швейцария", "🇨🇭"), listOf("швейц", "switzerland", "zurich")),
    KnownPlace(Place("Италия", "🇮🇹"), listOf("итал", "italy", "milan")),
    KnownPlace(Place("Испания", "🇪🇸"), listOf("испан", "spain", "madrid")),
    KnownPlace(Place("Румыния", "🇷🇴"), listOf("румын", "romania", "bucharest")),
    KnownPlace(Place("Болгария", "🇧🇬"), listOf("болгар", "bulgaria", "sofia")),
    KnownPlace(Place("Армения", "🇦🇲"), listOf("армен", "armenia", "yerevan")),
    KnownPlace(Place("Грузия", "🇬🇪"), listOf("грузи", "georgia", "tbilisi")),
    KnownPlace(Place("ОАЭ", "🇦🇪"), listOf("оаэ", "эмират", "dubai", "uae")),
    KnownPlace(Place("Израиль", "🇮🇱"), listOf("израил", "israel", "tel aviv")),
    KnownPlace(Place("Молдова", "🇲🇩"), listOf("молдов", "moldova", "chisinau")),
    KnownPlace(Place("Норвегия", "🇳🇴"), listOf("норвег", "norway", "oslo")),
    KnownPlace(Place("Дания", "🇩🇰"), listOf("дани", "denmark", "copenhagen")),
)

/** Страна из имени ноды: «BlackDemon-Польша», флаг или город. */
fun placeOf(name: String): Place {
    val low = name.lowercase()
    PLACES.firstOrNull { it.keys.any { k -> low.contains(k) } }?.let { return it.place }
    val flag = Regex("[\uD83C][\uDDE6-\uDDFF][\uD83C][\uDDE6-\uDDFF]").find(name)?.value ?: "●"
    val tail = name.removePrefix("BlackDemon").trim(' ', '-', '—', '|', '·', ':')
        .substringAfterLast('-').substringAfterLast('—').substringAfterLast('|').trim()
        .replace(Regex("[\uD83C][\uDDE6-\uDDFF][\uD83C][\uDDE6-\uDDFF]"), "").trim()
    return Place(tail.ifBlank { name }, flag)
}

/** Короткое имя транспорта из ссылки: «TCP · Reality», «WS · TLS». */
fun transportOf(link: String): String {
    if (link.startsWith("ss://")) return "Shadowsocks"
    if (link.startsWith("vmess://")) {
        return try {
            val json = org.json.JSONObject(String(Base64.decode(link.removePrefix("vmess://"), Base64.DEFAULT)))
            hopLabel(json.optString("net", "tcp"), json.optString("tls"), null)
        } catch (_: Exception) { "VMess" }
    }
    val q = Uri.parse(link)
    return hopLabel(q.getQueryParameter("type") ?: "tcp", q.getQueryParameter("security"), q.getQueryParameter("flow"))
}

private fun hopLabel(net: String?, sec: String?, flow: String?): String {
    val n = when (net?.lowercase()) {
        "ws" -> "WS"
        "grpc" -> "gRPC"
        "xhttp", "splithttp" -> "XHTTP"
        "h2", "http" -> "HTTP/2"
        "kcp", "mkcp" -> "mKCP"
        "quic" -> "QUIC"
        "tcp", "raw", null, "" -> "TCP"
        else -> net.uppercase()
    }
    val s = when (sec?.lowercase()) {
        "reality" -> "Reality"
        "tls" -> "TLS"
        else -> if (flow?.contains("vision", true) == true) "Vision" else ""
    }
    return if (s.isBlank()) n else "$n · $s"
}

data class Hop(val index: Int, val transport: String, val ping: Int?, val host: String)
data class CountryGroup(val title: String, val flag: String, val hops: List<Hop>) {
    val bestPing: Int? get() = hops.mapNotNull { it.ping }.minOrNull()
    /** Самый быстрый живой транспорт, иначе первый. */
    fun bestIndex(): Int = hops.minWith(compareBy<Hop>({ it.ping == null }, { it.ping ?: Int.MAX_VALUE })).index
}

/** Страны по лучшему пингу, внутри — транспорты по доступности. */
fun groupCountries(servers: List<Server>, pings: Map<Int, Int>): List<CountryGroup> {
    val groups = servers.mapIndexed { i, s ->
        val place = placeOf(s.name)
        Triple(place, i, s)
    }.groupBy { it.first.title to it.first.flag }
    return groups.map { (key, items) ->
        val hops = items.map { (_, i, s) -> Hop(i, transportOf(s.link), pings[i], s.host) }
            .sortedWith(compareBy<Hop>({ it.ping == null }, { it.ping ?: Int.MAX_VALUE }, { it.transport }))
        CountryGroup(key.first, key.second, hops)
    }.sortedWith(compareBy({ it.bestPing == null }, { it.bestPing ?: Int.MAX_VALUE }, { it.title }))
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
    /** Когда подписка последний раз успешно скачана. */
    var subAt: Long
        get() = sp.getLong("subAt", 0L)
        set(v) = sp.edit().putLong("subAt", v).apply()
    /** Сервер выбран вручную — тогда автовыбор по пингу не трогает выбор. */
    var manual: Boolean
        get() = sp.getBoolean("manual", false)
        set(v) = sp.edit().putBoolean("manual", v).apply()
    /** Пакеты приложений, которые ходят в сеть мимо VPN. */
    var bypass: Set<String>
        get() = sp.getStringSet("bypass", emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet("bypass", v.toSet()).apply()
    /** auto | lte | wifi — профиль сети. */
    var net: String
        get() = sp.getString("net", "auto") ?: "auto"
        set(v) = sp.edit().putString("net", v).apply()
    /** all | whitelist | ru */
    var route: String
        get() = sp.getString("route", "ru") ?: "ru"
        set(v) = sp.edit().putString("route", v).apply()
    /** Приложения, которым разрешён туннель, когда включён WhiteList. */
    var whitelist: Set<String>
        get() = sp.getStringSet("whitelist", emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet("whitelist", v.toSet()).apply()
    /** Сбрасывает подписку, настройки сети и списки приложений оставляет. */
    fun clear() {
        val keepB = bypass; val keepW = whitelist; val n = net; val r = route
        sp.edit().clear().apply()
        bypass = keepB; whitelist = keepW; net = n; route = r
    }
}

object SubscriptionRepo {
    /** Только сайт подписки. Чужие https-ссылки не принимаются. */
    fun normalize(input: String): String? {
        val t = input.trim()
        val url = when {
            t.startsWith("blackdemon://import/") -> Uri.decode(t.removePrefix("blackdemon://import/"))
            t.startsWith("https://") -> t
            Regex("^[A-Za-z0-9_-]{6,}$").matches(t) -> "${Config.SUB_HOST}/$t"
            else -> return null
        }
        val host = runCatching { URL(url).host }.getOrNull() ?: return null
        if (!host.equals("sub.layersync.online", true)) return null
        return url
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
