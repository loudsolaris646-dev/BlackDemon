package online.blackdemon.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import online.blackdemon.app.core.BD
import org.json.JSONArray
import org.json.JSONObject

data class Device(val hwid: String, val model: String, val platform: String, val osVersion: String, val addedAt: String?)
data class Plan(val code: String, val title: String, val days: Int, val stars: Int, val url: String,
                val perMonth: Int = 0, val discount: Int = 0,
                val rub: Int = 0,               // цена в рублях для оплаты картой через ЮMoney
                val yoomoneyUrl: String = "")   // готовая ссылка оплаты от сервера (приоритетнее)

/** Аккаунт из панели BlackDemon Control (через api.layersync.online). */
data class Account(
    val status: String,          // ACTIVE | DISABLED | LIMITED | EXPIRED
    val expireAt: String?,
    val daysLeft: Int?,
    val usedBytes: Long,
    val limitBytes: Long,        // 0 = безлимит
    val deviceLimit: Int,
    val devices: List<Device>,
    val plans: List<Plan>,
    val renewUrl: String,
    // Профиль как в боте. Поля необязательные: появятся, когда API начнёт их отдавать.
    val balance: String? = null,      // «150 ₽»
    val tariff: String? = null,       // название тарифа
    val cabinetLogin: String? = null,
    val cabinetPassword: String? = null,
    val cabinetUrl: String? = null,
    // Как в Mini App: пополнение баланса, оплата звёздами, поддержка
    val balanceRub: Int = 0,
    val topups: List<Topup> = emptyList(),
    val starsUrl: String = BD.miniApp("ranks"),
    val miniAppUrl: String = BD.miniApp("me"),
    val supportUrl: String = "",
) {
    val active get() = status == "ACTIVE"
}

data class Topup(val sum: Int, val url: String)

data class SyncState(val status: String, val userVersion: Int, val globalVersion: Int, val refresh: Boolean, val lastNoticeId: Int)

/** Состояние страны по данным панели. */
data class CountryStat(val country: String, val online: Int, val available: Boolean, val nodes: Int)

data class Notice(val id: Int, val title: String, val body: String, val level: String, val atMs: Long, var read: Boolean = false)

/** Ключ сброшен или пользователь удалён в панели. */
class KeyRevokedException : Exception()

/** API приложения: синхронизация с панелью, аккаунт, ноды, устройства, уведомления. */
object PanelApi {

    private suspend fun get(path: String, sub: String?): Pair<Int, String> = withContext(Dispatchers.IO) {
        val b = Request.Builder().url(BD.API_BASE + path)
        if (sub != null) b.header("X-Sub-Id", sub)
        runCatching { Net.http.newCall(b.build()).execute().use { it.code to it.body?.string().orEmpty() } }
            .getOrElse { 0 to "" }
    }

    /** null — API недоступно (работаем по кэшу). */
    suspend fun poll(sub: String, uv: Int, gv: Int): SyncState? {
        val (code, body) = get("/v1/sync?uv=$uv&gv=$gv", sub)
        if (code == 410) throw KeyRevokedException()
        if (code != 200) return null
        val j = JSONObject(body)
        return SyncState(
            j.optString("status", "ACTIVE"), j.optInt("user_version"), j.optInt("global_version"),
            j.optBoolean("refresh_subscription"), j.optInt("last_notice_id"),
        )
    }

    suspend fun account(sub: String): Pair<Account, String>? {
        val (code, body) = get("/v1/account", sub)
        if (code == 410) throw KeyRevokedException()
        if (code != 200) return null
        return parseAccount(body) to body
    }

    fun parseAccount(body: String): Account {
        val j = JSONObject(body)
        val devs = j.optJSONArray("devices")
        val plans = j.optJSONArray("plans")
        return Account(
            status = j.optString("status", "ACTIVE"),
            expireAt = j.optString("expire_at").takeIf { it.isNotEmpty() && it != "null" },
            daysLeft = if (j.isNull("days_left")) null else j.optInt("days_left"),
            usedBytes = j.optLong("used_bytes"),
            limitBytes = j.optLong("limit_bytes"),
            deviceLimit = j.optInt("device_limit", 3),
            devices = (0 until (devs?.length() ?: 0)).map {
                val d = devs!!.getJSONObject(it)
                Device(d.optString("hwid"), d.optString("model"), d.optString("platform"), d.optString("os_version"),
                    d.optString("added_at").takeIf { s -> s.isNotEmpty() && s != "null" })
            },
            plans = (0 until (plans?.length() ?: 0)).map {
                val p = plans!!.getJSONObject(it)
                Plan(p.optString("code"), p.optString("title"), p.optInt("days"), p.optInt("stars"), p.optString("url"),
                    p.optInt("per_month"), p.optInt("discount"),
                    rub = p.optInt("price_rub", p.optInt("rub")), yoomoneyUrl = p.optString("yoomoney_url"))
            },
            renewUrl = j.optString("renew_url", BD.BOT_URL),
            balance = balanceOf(j),
            tariff = str(j, "tariff") ?: str(j, "plan_title") ?: j.optJSONObject("plan")?.let { str(it, "title") } ?: str(j, "plan"),
            cabinetLogin = j.optJSONObject("cabinet")?.let { str(it, "login") } ?: str(j, "cabinet_login") ?: str(j, "login"),
            cabinetPassword = j.optJSONObject("cabinet")?.let { str(it, "password") } ?: str(j, "cabinet_password") ?: str(j, "password"),
            cabinetUrl = j.optJSONObject("cabinet")?.let { str(it, "url") } ?: str(j, "cabinet_url"),
            balanceRub = j.optDouble("balance", 0.0).toInt(),
            topups = j.optJSONArray("topups")?.let { a ->
                (0 until a.length()).mapNotNull { a.optJSONObject(it) }
                    .map { Topup(it.optInt("sum"), it.optString("url")) }.filter { it.sum > 0 && it.url.startsWith("https://") }
            }.orEmpty(),
            starsUrl = str(j, "stars_url") ?: BD.miniApp("ranks"),
            miniAppUrl = str(j, "miniapp_url") ?: BD.miniApp("me"),
            supportUrl = str(j, "support_url").orEmpty(),
        )
    }

    private fun str(j: JSONObject, k: String): String? =
        if (!j.has(k) || j.isNull(k)) null else j.opt(k)?.takeIf { it !is JSONObject && it !is org.json.JSONArray }?.toString()?.takeIf { it.isNotBlank() }

    /** Баланс: число (рубли) или готовая строка; валюта — из currency, по умолчанию ₽. */
    private fun balanceOf(j: JSONObject): String? {
        val v = str(j, "balance") ?: return null
        val cur = str(j, "currency") ?: "₽"
        val n = v.toDoubleOrNull() ?: return v
        val txt = if (n % 1.0 == 0.0) "%,d".format(n.toLong()).replace(',', ' ') else "%.2f".format(n)
        return "$txt ${if (cur.equals("RUB", true)) "₽" else cur}"
    }

    /** Тарифы из бота (GET /v1/plans). null — API недоступно. */
    suspend fun plans(sub: String? = null): List<Plan>? {
        val (code, body) = get("/v1/plans", sub)  // с ключом сервер добавляет ссылку оплаты ЮMoney
        if (code != 200) return null
        val arr = runCatching { JSONObject(body).optJSONArray("plans") }.getOrNull() ?: return null
        return (0 until arr.length()).map {
            val p = arr.getJSONObject(it)
            Plan(p.optString("code"), p.optString("title"), p.optInt("days"), p.optInt("price"), p.optString("buy_url"),
                p.optInt("per_month"), p.optInt("discount"),
                rub = p.optInt("price_rub", p.optInt("rub")), yoomoneyUrl = p.optString("yoomoney_url"))
        }.takeIf { it.isNotEmpty() }
    }

    /** (страны, global_version) или null. */
    suspend fun nodes(sub: String): Pair<Map<String, CountryStat>, Int>? {
        val (code, body) = get("/v1/nodes", sub)
        if (code != 200) return null
        val j = JSONObject(body)
        val arr = j.optJSONArray("countries") ?: return null
        val map = (0 until arr.length()).associate {
            val c = arr.getJSONObject(it)
            val code2 = c.optString("country")
            code2 to CountryStat(code2, c.optInt("online"), c.optBoolean("available"), c.optInt("nodes", 1))
        }
        return map to j.optInt("global_version")
    }

    suspend fun notifications(sub: String?, sinceId: Int): List<Notice> {
        val (code, body) = get("/v1/notifications?since_id=$sinceId", sub)
        if (code != 200) return emptyList()
        val arr = JSONObject(body).optJSONArray("items") ?: return emptyList()
        return (0 until arr.length()).map {
            val n = arr.getJSONObject(it)
            Notice(n.getInt("id"), n.optString("title"), n.optString("body"), n.optString("level", "info"), n.optLong("created_at") * 1000)
        }
    }

    suspend fun deleteDevice(sub: String, hwid: String): Boolean = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("${BD.API_BASE}/v1/devices/${java.net.URLEncoder.encode(hwid, "UTF-8")}")
            .header("X-Sub-Id", sub).delete().build()
        runCatching { Net.http.newCall(req).execute().use { it.code == 200 } }.getOrDefault(false)
    }

    /** Покупка ранга с баланса (как кнопка «С баланса» в Mini App). */
    suspend fun buy(ctx: android.content.Context, sub: String, plan: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val body = JSONObject().put("plan", plan).toString().toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url("${BD.API_BASE}/v1/buy")
            .header("X-Sub-Id", sub).header("X-Hwid", DeviceInfo.hwid(ctx)).post(body).build()
        runCatching {
            Net.http.newCall(req).execute().use { r ->
                val j = runCatching { JSONObject(r.body?.string().orEmpty()) }.getOrDefault(JSONObject())
                (r.code == 200 && j.optBoolean("ok")) to j.optString("message").ifEmpty { if (r.code == 200) "Готово" else "Не получилось, попробуйте позже" }
            }
        }.getOrDefault(false to "Нет связи с сервером")
    }

    // ── онлайн-поддержка (Telegram @blackdemon_support2)
    data class SupportMsg(val id: Int, val mine: Boolean, val text: String, val atMs: Long)
    data class SupportState(val messages: List<SupportMsg>, val online: Boolean, val telegram: String)

    suspend fun support(sub: String, after: Int): SupportState? {
        val (code, body) = get("/v1/support?after=$after", sub)
        if (code != 200) return null
        return runCatching {
            val j = JSONObject(body)
            val a = j.optJSONArray("messages") ?: JSONArray()
            SupportState(
                (0 until a.length()).map { a.getJSONObject(it) }.map {
                    SupportMsg(it.getInt("id"), it.optString("from") == "me", it.optString("text"), it.optLong("at") * 1000)
                },
                j.optBoolean("online"), j.optString("telegram").ifEmpty { BD.SUPPORT_URL },
            )
        }.getOrNull()
    }

    suspend fun supportSend(sub: String, text: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val body = JSONObject().put("text", text).toString().toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url("${BD.API_BASE}/v1/support/send").header("X-Sub-Id", sub).post(body).build()
        runCatching {
            Net.http.newCall(req).execute().use { r ->
                val j = runCatching { JSONObject(r.body?.string().orEmpty()) }.getOrDefault(JSONObject())
                (r.code == 200 && j.optBoolean("ok")) to j.optString("message")
            }
        }.getOrDefault(false to "Нет связи с сервером")
    }

    /** Логи и диагностика → файлом в чат поддержки (Telegram). */
    suspend fun supportLogs(sub: String, log: String, note: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val body = JSONObject().put("log", log).put("note", note).toString().toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url("${BD.API_BASE}/v1/support/logs").header("X-Sub-Id", sub).post(body).build()
        runCatching {
            Net.http.newCall(req).execute().use { r ->
                val j = runCatching { JSONObject(r.body?.string().orEmpty()) }.getOrDefault(JSONObject())
                (r.code == 200 && j.optBoolean("ok")) to j.optString("message").ifEmpty { "Не удалось отправить" }
            }
        }.getOrDefault(false to "Нет связи с сервером")
    }
}
