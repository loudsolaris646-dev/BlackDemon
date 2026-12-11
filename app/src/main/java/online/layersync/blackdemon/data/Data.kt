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
    const val API_HOST = "https://api.layersync.online"   // кабинет: баланс, тариф, устройства
    const val SHOP_URL = "https://layersync.online"
    const val USER_AGENT = "v2rayNG/1.10.0"
    const val BOT_URL = "https://t.me/BlackDemonkvn_bot"
    const val SUPPORT_URL = "https://t.me/+ekmb-1NiFO84Y2Zi"
    const val NEWS_URL = "https://t.me/+ekmb-1NiFO84Y2Zi/1"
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

data class DeviceRow(val title: String, val detail: String)

/** Кабинет с панели и бота. Пустые поля — панель их ещё не прислала. */
data class Account(
    val userId: String = "",
    val login: String = "",
    val tariff: String = "",
    val balance: String = "",
    val password: String = "",
    val devices: List<DeviceRow> = emptyList(),
)

fun Account.encode(): String = org.json.JSONObject().apply {
    put("userId", userId); put("login", login); put("tariff", tariff)
    put("balance", balance); put("password", password)
    put("devices", org.json.JSONArray().apply {
        devices.forEach { put(org.json.JSONObject().put("title", it.title).put("detail", it.detail)) }
    })
}.toString()

fun decodeAccount(raw: String): Account = runCatching {
    val o = org.json.JSONObject(raw.ifBlank { "{}" })
    val arr = o.optJSONArray("devices")
    val devices = buildList {
        if (arr != null) for (i in 0 until arr.length()) {
            val d = arr.optJSONObject(i) ?: continue
            add(DeviceRow(d.optString("title"), d.optString("detail")))
        }
    }
    Account(o.optString("userId"), o.optString("login"), o.optString("tariff"),
        o.optString("balance"), o.optString("password"), devices)
}.getOrDefault(Account())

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
data class Fetched(val servers: List<Server>, val title: String, val userInfo: String, val account: Account)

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
    var account: String
        get() = sp.getString("account", "") ?: ""
        set(v) = sp.edit().putString("account", v).apply()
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

    suspend fun fetch(url: String, hwid: String): Fetched = withContext(Dispatchers.IO) {
        val token = url.trimEnd('/').substringAfterLast('/').substringBefore('?')
        val candidates = linkedSetOf(url)
        if (token.isNotBlank()) {
            candidates += "${Config.SUB_HOST}/sub/$token"
            candidates += "${Config.API_HOST}/sub/$token"
        }
        var servers = emptyList<Server>()
        var title = ""
        var userInfo = ""
        var accountBody = ""
        var last = "В подписке нет серверов"
        for (candidate in candidates) {
            val result = runCatching { http(candidate, Config.USER_AGENT, hwid) }
            val body = result.getOrElse {
                last = it.message ?: last
                null
            } ?: continue
            if (title.isBlank()) title = body.title
            if (userInfo.isBlank()) userInfo = body.userInfo
            if (body.body.trim().startsWith("{") || body.body.trim().startsWith("[")) accountBody = body.body
            val parsed = parseAny(body.body)
            if (parsed.isNotEmpty() && servers.isEmpty()) {
                servers = parsed
                title = body.title
                userInfo = body.userInfo
            }
        }
        if (servers.isEmpty()) error(last)
        servers = repairReality(servers, accountBody.ifBlank { servers.joinToString("\n") { it.link } })
        if (servers.any { XrayConfig.needsRealityRepair(it.link) }) {
            for (ua in listOf("mihomo/1.19.0", "singbox")) {
                val alt = candidates.firstNotNullOfOrNull { u -> runCatching { http(u, ua, hwid).body }.getOrNull() } ?: continue
                servers = repairReality(servers, alt)
                if (servers.none { XrayConfig.needsRealityRepair(it.link) }) break
            }
        }
        Fetched(servers, title, userInfo, readAccount(accountBody, title, userInfo, token))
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

    private fun http(url: String, ua: String, hwid: String): HttpBody {
        val c = URL(url).openConnection() as HttpURLConnection
        c.instanceFollowRedirects = true
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", ua)
        c.setRequestProperty("x-hwid", hwid)
        c.setRequestProperty("x-device-os", "Android")
        c.setRequestProperty("x-ver-os", android.os.Build.VERSION.RELEASE ?: "")
        c.setRequestProperty("x-device-model", android.os.Build.MODEL ?: "Android")
        try {
            if (c.responseCode != 200) error("HTTP ${c.responseCode}")
            val body = c.inputStream.bufferedReader().use { it.readText() }.trim()
            var title = c.getHeaderField("profile-title") ?: ""
            if (title.startsWith("base64:")) title = String(Base64.decode(title.removePrefix("base64:"), Base64.DEFAULT))
            return HttpBody(body, title, c.getHeaderField("subscription-userinfo") ?: "")
        } finally { c.disconnect() }
    }

    private fun parseAny(body: String): List<Server> {
        val t = body.trim()
        if (t.startsWith("{")) {
            val o = runCatching { org.json.JSONObject(t) }.getOrNull()
            val links = o?.optJSONArray("links") ?: o?.optJSONObject("response")?.optJSONArray("links")
            if (links != null) return (0 until links.length()).mapNotNull { parseLink(links.optString(it)) }
        }
        if (t.startsWith("[")) {
            val a = runCatching { org.json.JSONArray(t) }.getOrNull()
            if (a != null && a.length() > 0 && a.opt(0) is String) {
                return (0 until a.length()).mapNotNull { parseLink(a.optString(it)) }
            }
        }
        return parse(t)
    }

    private fun pick(o: org.json.JSONObject?, keys: List<String>): String {
        if (o == null) return ""
        for (k in keys) {
            if (!o.has(k) || o.isNull(k)) continue
            val v = o.get(k)
            if (v is org.json.JSONObject || v is org.json.JSONArray) continue
            val s = v.toString().trim()
            if (s.isNotEmpty() && s != "null") return s
        }
        return ""
    }

    private fun readAccount(body: String, title: String, userInfo: String, token: String): Account {
        val root = body.trim().let { if (it.startsWith("{")) runCatching { org.json.JSONObject(it) }.getOrNull() else null }
        val user = root?.optJSONObject("user") ?: root?.optJSONObject("response")?.optJSONObject("user") ?: root
        val userId = pick(user, listOf("userId", "user_id", "telegramId", "telegram_id", "tgId", "id")).ifBlank { token }
        val login = pick(user, listOf("login", "username", "name")).ifBlank {
            title.takeIf { it.isNotBlank() && !it.contains("://") && !it.contains('.') } ?: ""
        }
        val days = daysLeft(userInfo)
        val tariff = pick(user, listOf("tariff", "plan", "planName", "rank", "squad")).ifBlank {
            when {
                days != null -> "Активна · $days дн."
                title.isNotBlank() -> title
                else -> ""
            }
        }
        var balance = pick(user, listOf("balance", "balanceRub", "rub", "money"))
        if (balance.isNotBlank() && balance.all { it.isDigit() || it == '.' || it == ',' || it == '-' }) balance = "$balance ₽"
        val password = pick(user, listOf("password", "pass")).takeIf { it.length in 1..48 } ?: ""
        val arr = user?.optJSONArray("devices") ?: user?.optJSONArray("hwidDevices") ?: root?.optJSONArray("devices")
        val devices = buildList {
            if (arr != null) for (i in 0 until arr.length()) {
                val d = arr.optJSONObject(i) ?: continue
                val name = pick(d, listOf("deviceModel", "model", "name", "platform")).ifBlank { "Устройство" }
                val detail = listOf(pick(d, listOf("platform", "os")), pick(d, listOf("osVersion", "lastSeen")))
                    .filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "панель" }
                add(DeviceRow(name, detail))
            }
        }
        return Account(userId, login, tariff, balance, password, devices)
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
