package online.blackdemon.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.Request
import online.blackdemon.app.core.Node
import online.blackdemon.app.core.NodeParser
import online.blackdemon.app.core.SubLink
import org.json.JSONObject
import java.io.IOException

data class SubInfo(
    val upload: Long = 0, val download: Long = 0, val total: Long = 0,
    val expireMs: Long? = null, val refreshMin: Int = 60,
) {
    val used get() = upload + download
    val expired get() = expireMs != null && expireMs < System.currentTimeMillis()
    fun toJson(): String = JSONObject().put("u", upload).put("d", download).put("t", total)
        .put("e", expireMs ?: 0).put("r", refreshMin).toString()

    companion object {
        fun fromJson(s: String) = JSONObject(s).let {
            SubInfo(it.optLong("u"), it.optLong("d"), it.optLong("t"), it.optLong("e").takeIf { e -> e > 0 }, it.optInt("r", 60))
        }
    }
}

class SubscriptionException(message: String) : Exception(message)

/** Подписка: ключ, загрузка, кэш, интервал автообновления. */
class Subscription(private val ctx: Context, private val prefs: Prefs) {
    var link: SubLink? = SubLink.parse(prefs.subId)
        private set
    var nodes: List<Node> = prefs.str("sub_nodes")?.let { runCatching { Node.listFromJson(it) }.getOrNull() } ?: emptyList()
        private set
    var info: SubInfo = prefs.str("sub_info")?.let { runCatching { SubInfo.fromJson(it) }.getOrNull() } ?: SubInfo()
        private set
    var updatedAt: Long = prefs.long("sub_updated")
        private set

    val needsRefresh: Boolean
        get() = updatedAt == 0L || System.currentTimeMillis() - updatedAt > info.refreshMin * 60_000L

    /** Сохраняет новый ключ (только sub.layersync.online) после успешной загрузки. */
    suspend fun setLink(l: SubLink) {
        val prev = link
        link = l
        try {
            refresh()
            prefs.subId = l.shortId
        } catch (e: Exception) {
            link = prev
            throw e
        }
    }

    fun clear() {
        prefs.subId = null
        prefs.remove("sub_nodes", "sub_info", "sub_updated")
        link = null; nodes = emptyList(); info = SubInfo(); updatedAt = 0
    }

    /** true — список серверов изменился. */
    suspend fun refresh(): Boolean = withContext(Dispatchers.IO) {
        val l = link ?: throw SubscriptionException("Нет ключа")
        val req = Request.Builder().url(l.url)
            .header("x-hwid", DeviceInfo.hwid(ctx))
            .header("x-device-os", "Android")
            .header("x-ver-os", DeviceInfo.osVersion)
            .header("x-device-model", DeviceInfo.model)
            .header("accept", "text/plain")
            .build()
        val (code, body, headers) = try {
            Net.http.newCall(req).execute().use { Triple(it.code, it.body?.string().orEmpty(), it.headers) }
        } catch (e: IOException) {
            throw SubscriptionException("Нет соединения с сервером подписки")
        }
        if (code == 404) throw SubscriptionException("Ключ не найден. Получите новый в боте.")
        if (code != 200) throw SubscriptionException("Сервер подписки недоступен ($code)")
        val parsed = NodeParser.parseBody(body)
        if (parsed.isEmpty()) throw SubscriptionException("Подписка неактивна или превышен лимит устройств. Проверьте в боте.")
        val newJson = Node.listToJson(parsed)
        val changed = newJson != Node.listToJson(nodes)
        nodes = parsed
        info = parseInfo(headers)
        updatedAt = System.currentTimeMillis()
        prefs.putStr("sub_nodes", newJson)
        prefs.putStr("sub_info", info.toJson())
        prefs.putLong("sub_updated", updatedAt)
        changed
    }

    private fun parseInfo(h: Headers): SubInfo {
        val m = mutableMapOf<String, Long>()
        h["subscription-userinfo"]?.split(';')?.forEach { part ->
            val kv = part.trim().split('=')
            if (kv.size == 2) m[kv[0].trim()] = kv[1].trim().toLongOrNull() ?: 0
        }
        val hours = h["profile-update-interval"]?.toIntOrNull()?.coerceIn(1, 24) ?: 1
        val exp = m["expire"] ?: 0
        return SubInfo(m["upload"] ?: 0, m["download"] ?: 0, m["total"] ?: 0, if (exp > 0) exp * 1000 else null, hours * 60)
    }
}
