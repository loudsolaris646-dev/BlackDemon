package online.blackdemon.app.data

import org.json.JSONArray
import org.json.JSONObject

/** Одна сессия VPN для истории подключений. */
data class Session(val startMs: Long, val endMs: Long, val country: String, val down: Long, val up: Long) {
    companion object {
        fun load(p: Prefs): List<Session> = runCatching {
            val a = JSONArray(p.str("history") ?: "[]")
            (0 until a.length()).map { a.getJSONObject(it) }
                .map { Session(it.getLong("s"), it.getLong("e"), it.optString("c"), it.optLong("d"), it.optLong("u")) }
        }.getOrDefault(emptyList())

        fun save(p: Prefs, list: List<Session>) = p.putStr("history", JSONArray().apply {
            list.forEach { put(JSONObject().put("s", it.startMs).put("e", it.endMs).put("c", it.country).put("d", it.down).put("u", it.up)) }
        }.toString())
    }
}
