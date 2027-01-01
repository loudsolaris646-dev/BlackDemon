package online.layersync.blackdemon.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Device(val hwid: String, val model: String, val os: String, val last: Long)

data class Account(
    val plan: String, val status: String, val expireAt: Long, val usedBytes: Long, val totalBytes: Long,
    val deviceLimit: Int, val devices: List<Device>, val telegram: Boolean, val balance: Int,
    val daysLeft: Int, val autorenew: Boolean, val invited: Int, val paidInvites: Int, val earnedDays: Int,
)

data class Plan(val id: String, val title: String, val days: Int, val price: Int, val trafficGb: Int, val devices: Int)
data class Plans(val items: List<Plan>, val providers: List<String>)
data class NewsItem(val id: Long, val title: String, val text: String, val url: String, val ts: Long, val pinned: Boolean)
data class Notice(val id: Long, val title: String, val body: String, val ts: Long)
data class ChatMsg(val id: Long, val mine: Boolean, val text: String, val ts: Long)
data class Chat(val items: List<ChatMsg>, val eta: String, val online: Boolean)
data class ServerState(val name: String, val status: String)
data class Payment(val title: String, val amount: Int, val ts: Long, val paid: Boolean)
data class AppConfig(val supportUrl: String, val tosUrl: String, val newsUrl: String, val help: String,
                     val providers: List<String>, val topupMin: Int, val topupMax: Int)
data class Release(val code: Int, val name: String, val apkUrl: String, val sha256: String, val size: Long,
                   val notes: String, val minCode: Int, val released: String)

object Parse {
    private fun JSONObject.text(k: String) = if (isNull(k)) "" else optString(k, "")
    private fun <T> JSONArray?.map(f: (JSONObject) -> T): List<T> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it)?.let(f) }
    private fun JSONArray?.strings(): List<String> =
        if (this == null) emptyList() else (0 until length()).map { optString(it) }.filter { it.isNotBlank() }

    fun account(s: String): Account? = obj(s)?.takeIf { it.has("status") }?.let { o ->
        val r = o.optJSONObject("referrals")
        Account(o.text("plan"), o.text("status"), o.optLong("expire_at"), o.optLong("used_bytes"), o.optLong("total_bytes"),
            o.optInt("device_limit"), o.optJSONArray("devices").map { Device(it.text("hwid"), it.text("model"), it.text("os"), it.optLong("last")) },
            o.optBoolean("bound"), o.optInt("balance"), o.optInt("days_left"), o.optBoolean("autorenew"),
            r?.optInt("invited") ?: 0, r?.optInt("paid") ?: 0, r?.optInt("earned") ?: 0)
    }

    fun plans(s: String): Plans? = obj(s)?.let { o ->
        Plans(o.optJSONArray("plans").map { Plan(it.text("id"), it.text("title"), it.optInt("days"), it.optInt("price_rub"), it.optInt("traffic_gb"), it.optInt("devices")) },
            o.optJSONArray("providers").strings())
    }

    fun news(s: String): List<NewsItem> = obj(s)?.optJSONArray("items").map {
        NewsItem(it.optLong("id"), it.text("title"), it.text("text"), it.text("url").takeIf { u -> u.startsWith("https://") } ?: "", it.optLong("ts"), it.optBoolean("pinned"))
    }

    fun notices(s: String): List<Notice> = obj(s)?.optJSONArray("items").map {
        Notice(it.optLong("id"), it.text("title"), it.text("body"), it.optLong("ts"))
    }

    fun chat(s: String): Chat? = obj(s)?.let { o ->
        Chat(o.optJSONArray("items").map { ChatMsg(it.optLong("id"), it.text("author") == "user", it.text("text"), it.optLong("ts")) },
            o.text("eta"), o.optJSONObject("operators")?.text("state") == "online")
    }

    fun servers(s: String): List<ServerState> = obj(s)?.optJSONArray("items").map { ServerState(it.text("name"), it.text("status")) }
    fun usage(s: String): List<Pair<String, Long>> = obj(s)?.optJSONArray("items").map { it.text("day") to it.optLong("bytes") }
    fun history(s: String): List<Payment> = obj(s)?.optJSONArray("items").map {
        Payment(it.text("title"), it.optInt("amount"), it.optLong("ts"), it.text("kind") == "payment")
    }

    fun config(s: String): AppConfig? = obj(s)?.let { o ->
        AppConfig(o.text("support_url"), o.text("tos_url"), o.text("news_url"), o.text("help"), o.optJSONArray("providers").strings(),
            o.optInt("topup_min", 50), o.optInt("topup_max", 50_000))
    }

    fun release(s: String): Release? = obj(s)?.let { o ->
        Release(o.optInt("versionCode"), o.text("versionName"), o.text("apkUrl").ifBlank { o.text("url") }, o.text("sha256").lowercase(),
            o.optLong("size"), o.text("changelog").ifBlank { o.text("notes") }, o.optInt("minVersionCode"), o.text("released"))
    }

    private fun obj(s: String): JSONObject? = if (s.isBlank()) null else runCatching { JSONObject(s) }.getOrNull()
}

private val RU = Locale("ru")
fun dateOf(ts: Long): String = if (ts <= 0) "" else SimpleDateFormat("dd.MM.yyyy", RU).format(Date(ts * 1000))
fun timeOf(ts: Long): String = if (ts <= 0) "" else SimpleDateFormat("dd.MM, HH:mm", RU).format(Date(ts * 1000))

fun bytesOf(n: Long): String {
    if (n < 1024) return "$n Б"
    var v = n.toDouble(); var i = -1
    val u = listOf("КБ", "МБ", "ГБ", "ТБ")
    while (v >= 1024 && i < u.lastIndex) { v /= 1024; i++ }
    return (if (v >= 100 || i == 0) "%.0f %s" else "%.1f %s").format(RU, v, u[i])
}

fun rub(n: Int): String = "%,d".format(Locale.US, n).replace(',', ' ') + " ₽"

/** 1 день, 2 дня, 5 дней. */
fun plural(n: Int, one: String, few: String, many: String): String {
    val a = n % 100; val b = n % 10
    return "$n " + if (a in 11..14) many else if (b == 1) one else if (b in 2..4) few else many
}
fun days(n: Int) = plural(n, "день", "дня", "дней")
