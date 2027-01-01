package online.layersync.blackdemon.data

import android.content.Context
import java.util.UUID

/**
 * Настройки приложения. Файл и ключи active_sub_url/device_id общие с линией 28.x:
 * после обновления подписка остаётся на месте, а панель видит то же устройство.
 */
class Store(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("blackdemon_prefs", Context.MODE_PRIVATE)

    init {
        if (p.getString("device_id", null).isNullOrBlank()) put("device_id", UUID.randomUUID().toString())
    }

    val deviceId: String get() = str("device_id")
    var subUrl: String
        get() = SubLink.normalize(str("active_sub_url")) ?: ""
        set(v) = put("active_sub_url", v)
    val token: String get() = SubLink.token(subUrl)

    var links: List<String>
        get() = str("v29_links").lines().filter { it.isNotBlank() }
        set(v) = put("v29_links", v.joinToString("\n"))
    var linksAt: Long
        get() = p.getLong("v29_links_at", 0L)
        set(v) { p.edit().putLong("v29_links_at", v).apply() }
    var userInfo: String
        get() = str("v29_userinfo")
        set(v) = put("v29_userinfo", v)

    /** Выбранная страна; пусто = авто. */
    var place: String
        get() = str("v29_place")
        set(v) = put("v29_place", v)
    /** Пользователь включил VPN и не выключал: служба обязана восстановиться после перезапуска. */
    var wanted: Boolean
        get() = p.getBoolean("v29_wanted", false)
        set(v) { p.edit().putBoolean("v29_wanted", v).apply() }
    var ruDirect: Boolean
        get() = p.getBoolean("v29_ru_direct", true)
        set(v) { p.edit().putBoolean("v29_ru_direct", v).apply() }
    /** off — VPN для всех, bypass — кроме выбранных, only — только выбранные. */
    var appMode: String
        get() = str("v29_app_mode").ifBlank { "off" }
        set(v) = put("v29_app_mode", v)
    var bypass: Set<String>
        get() = p.getStringSet("v29_bypass", emptySet())!!.toSet()
        set(v) { p.edit().putStringSet("v29_bypass", v).apply() }
    var only: Set<String>
        get() = p.getStringSet("v29_only", emptySet())!!.toSet()
        set(v) { p.edit().putStringSet("v29_only", v).apply() }

    /** Маршрут, который последним сработал в этой сети (оператор или Wi-Fi). */
    fun goodRoute(net: String): String = str("v29_good_$net")
    fun rememberRoute(net: String, id: String) { if (goodRoute(net) != id) put("v29_good_$net", id) }
    fun cachedIp(host: String): String = str("v29_ip_$host")
    fun cacheIp(host: String, ip: String) { if (cachedIp(host) != ip) put("v29_ip_$host", ip) }

    fun cached(key: String): String = str("v29_cache_$key")
    fun cache(key: String, json: String) = put("v29_cache_$key", json)
    fun long(key: String): Long = p.getLong("v29_$key", 0L)
    fun long(key: String, v: Long) { p.edit().putLong("v29_$key", v).apply() }

    fun clearAccount() {
        p.edit().apply {
            remove("active_sub_url"); remove("v29_userinfo"); remove("v29_links"); remove("v29_links_at")
            remove("v29_place"); remove("v29_wanted"); remove("v29_notice_seen"); remove("v29_notice_pushed")
            p.all.keys.filter { it.startsWith("v29_cache_") || it.startsWith("v29_good_") }.forEach { remove(it) }
        }.apply()
    }

    private fun str(k: String) = p.getString(k, "") ?: ""
    private fun put(k: String, v: String) { p.edit().putString(k, v).apply() }
}
