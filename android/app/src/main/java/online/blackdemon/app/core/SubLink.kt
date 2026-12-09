package online.blackdemon.app.core

import java.net.URI
import java.net.URLDecoder

/**
 * Ключ подписки. Хранится путь на sub.layersync.online (обычно просто ID, но панель может
 * отдавать и путь с префиксом, например /api/sub/<id>); URL всегда собирается заново на нашем домене —
 * подменить домен невозможно.
 */
class SubLink private constructor(
    /** Путь без начального «/»: «<id>» или «<префикс>/<id>». */
    val path: String,
) {
    /** ID подписки (shortUuid) — последний сегмент пути. */
    val shortId: String get() = path.substringAfterLast('/')

    val url: String
        get() = when {
            path.contains('/') -> "https://${BD.SUB_HOST}/$path"
            BD.SUB_PATH_PREFIX.isEmpty() -> "https://${BD.SUB_HOST}/$path"
            else -> "https://${BD.SUB_HOST}/${BD.SUB_PATH_PREFIX}/$path"
        }

    /** Маска для UI: ключ целиком пользователю не показывается. */
    val masked: String get() = "••••" + shortId.takeLast(4)

    companion object {
        private val ID = Regex("^[A-Za-z0-9_-]{6,64}$")
        private val SEG = Regex("^[A-Za-z0-9._~-]{1,64}$")
        private val PATH = Regex("^([A-Za-z0-9._~-]{1,64}/){0,4}[A-Za-z0-9_-]{6,64}$")
        /** Ссылки в тексте: https://…, наши схемы, а также ссылка без схемы на домен подписки. */
        private val IN_TEXT = Regex(
            "(?i)(?:https?://|blackdemon://)[^\\s\"'<>«»]+|(?<![\\w.])${Regex.escape(BD.SUB_HOST)}/[^\\s\"'<>«»]+",
        )

        /**
         * Принимает всё, что пользователь мог скопировать из бота:
         *  https://sub.layersync.online/<id>, …/<префикс>/<id>, со «/» в конце, с ?параметрами и #меткой;
         *  ссылку без https://; сообщение целиком (ссылка ищется в тексте);
         *  ссылки-обёртки других клиентов (happ://add/…, v2raytun://import/…, в т.ч. закодированные);
         *  https://app.layersync.online/import/<id> (и прежний app.blackdemon.online), blackdemon://import/<id>;
         *  просто ID или сохранённый путь «<префикс>/<id>».
         * Любые другие домены — null.
         */
        fun parse(raw: String?): SubLink? {
            val input = raw?.trim()?.trim('"', '\'', '<', '>', '«', '»').orEmpty()
            if (input.isEmpty()) return null
            if (ID.matches(input)) return SubLink(input)
            if (PATH.matches(input)) return SubLink(input)
            // 1) сама строка, 2) раскодированная, 3) все ссылки внутри текста (в т.ч. обёрнутые)
            val decoded = runCatching { URLDecoder.decode(input, "UTF-8") }.getOrDefault(input)
            val candidates = buildList {
                add(input); add(decoded)
                listOf(input, decoded).forEach { t -> IN_TEXT.findAll(t).forEach { add(it.value) } }
            }
            for (c in candidates) fromUrl(c.trimEnd('.', ',', ';', ':', ')', ']', '!', '?'))?.let { return it }
            return null
        }

        private fun fromUrl(raw: String): SubLink? {
            var s = raw
            if (s.startsWith(BD.SUB_HOST, ignoreCase = true)) s = "https://$s"
            val u = runCatching { URI(s) }.getOrNull() ?: return null
            val scheme = u.scheme?.lowercase() ?: return null
            val host = u.host?.lowercase()
            val segs = (u.rawPath ?: "").split('/').filter { it.isNotEmpty() }
            return when {
                (scheme == "https" || scheme == "http") && host == BD.SUB_HOST -> {
                    if (segs.isEmpty() || segs.size > 5 || !segs.all { SEG.matches(it) }) null
                    else segs.joinToString("/").takeIf { PATH.matches(it) }?.let(::SubLink)
                }
                scheme == "https" && (host == BD.APP_HOST || host == BD.APP_HOST_OLD) && segs.size == 2 && segs[0] == "import" ->
                    segs[1].takeIf { ID.matches(it) }?.let(::SubLink)
                scheme == "blackdemon" && host == "import" && segs.isNotEmpty() ->
                    segs[0].takeIf { ID.matches(it) }?.let(::SubLink)
                else -> null
            }
        }
    }
}
