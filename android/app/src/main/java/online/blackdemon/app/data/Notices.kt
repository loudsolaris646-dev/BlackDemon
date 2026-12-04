package online.blackdemon.app.data

import org.json.JSONArray
import org.json.JSONObject

/** Уведомления: хранятся локально, удаляются свайпом или «Очистить всё». */
class Notices(private val prefs: Prefs) {
    var items: List<Notice> = load()
        private set
    var lastId: Int = prefs.int("notices_last")
        private set
    val unread get() = items.count { !it.read }

    private fun load(): List<Notice> = runCatching {
        val a = JSONArray(prefs.str("notices") ?: "[]")
        (0 until a.length()).map {
            val j = a.getJSONObject(it)
            Notice(j.getInt("id"), j.getString("title"), j.getString("body"), j.optString("level", "info"),
                j.getLong("at"), j.optBoolean("read"))
        }
    }.getOrDefault(emptyList())

    private fun save() {
        val a = JSONArray(items.map {
            JSONObject().put("id", it.id).put("title", it.title).put("body", it.body).put("level", it.level)
                .put("at", it.atMs).put("read", it.read)
        })
        prefs.putStr("notices", a.toString())
        prefs.putInt("notices_last", lastId)
    }

    /** Возвращает новые. */
    suspend fun fetch(sub: String?): List<Notice> {
        // фоновая задача могла уже забрать новые — перечитываем сохранённое, чтобы не показать дважды
        items = load(); lastId = maxOf(lastId, prefs.int("notices_last"))
        val fresh = PanelApi.notifications(sub, lastId)
        if (fresh.isEmpty()) return fresh
        lastId = maxOf(lastId, fresh.maxOf { it.id })
        items = (fresh + items).distinctBy { it.id }.take(100)
        save()
        return fresh
    }

    /** Локальное уведомление (объявление панели и т.п.). */
    fun addLocal(title: String, body: String): Notice {
        val n = Notice(-(System.currentTimeMillis() / 1000).toInt(), title, body, "info", System.currentTimeMillis())
        items = (listOf(n) + items).take(100); save()
        return n
    }

    fun markAllRead() { items = items.map { it.copy(read = true) }; save() }
    fun remove(id: Int) { items = items.filter { it.id != id }; save() }
    fun clear() { items = emptyList(); save() }
}
