package online.layersync.blackdemon.data

import java.net.URLDecoder

/** Разбор ссылки подписки. Чужие адреса не принимаются: ссылка может прийти с любого сайта. */
object SubLink {
    const val HOST = "sub.layersync.online"
    private val TOKEN = Regex("[A-Za-z0-9_-]{16,64}")

    fun normalize(raw: String): String? {
        var s = raw.trim()
        if (s.startsWith("blackdemon://", true)) {
            s = when {
                s.contains("?url=") -> s.substringAfter("?url=").substringBefore('&')
                s.startsWith("blackdemon://import/", true) -> s.substring("blackdemon://import/".length)
                else -> return null
            }
            s = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrNull() ?: return null
        }
        if (TOKEN.matches(s)) return url(s)
        val rest = when {
            s.startsWith("https://$HOST/", true) -> s.substring("https://$HOST/".length)
            s.startsWith("$HOST/", true) -> s.substring("$HOST/".length)
            else -> return null
        }.substringBefore('?').substringBefore('#').trimEnd('/')
        val token = if (rest.startsWith("sub/")) rest.removePrefix("sub/") else rest
        return if (TOKEN.matches(token)) url(token) else null
    }

    fun token(url: String): String = url.substringAfterLast('/', "")
    private fun url(token: String) = "https://$HOST/sub/$token"
}
