package online.blackdemon.app.core

import java.net.URI

/**
 * Ключ подписки. Хранится только короткий ID; URL всегда собирается заново
 * на sub.layersync.online — подменить домен невозможно.
 */
class SubLink private constructor(val shortId: String) {

    val url: String
        get() = if (BD.SUB_PATH_PREFIX.isEmpty()) "https://${BD.SUB_HOST}/$shortId"
                else "https://${BD.SUB_HOST}/${BD.SUB_PATH_PREFIX}/$shortId"

    /** Маска для UI: ключ целиком пользователю не показывается. */
    val masked: String get() = "••••" + shortId.takeLast(4)

    companion object {
        private val ID = Regex("^[A-Za-z0-9_-]{6,64}$")

        /**
         * Принимает:
         *  https://sub.layersync.online/<id> (и /<prefix>/<id>)
         *  https://app.blackdemon.online/import/<id>
         *  blackdemon://import/<id>
         * Любые другие домены — null.
         */
        fun parse(raw: String?): SubLink? {
            val input = raw?.trim().orEmpty()
            if (ID.matches(input)) return SubLink(input)
            val u = runCatching { URI(input) }.getOrNull() ?: return null
            val segs = (u.path ?: "").split('/').filter { it.isNotEmpty() }
            val id = when {
                u.scheme == "https" && u.host == BD.SUB_HOST && segs.isNotEmpty() ->
                    if (segs.size >= 2 && segs[0] == BD.SUB_PATH_PREFIX) segs[1] else segs[0]
                u.scheme == "https" && u.host == BD.APP_HOST && segs.size == 2 && segs[0] == "import" -> segs[1]
                u.scheme == "blackdemon" && u.host == "import" && segs.isNotEmpty() -> segs[0]
                else -> null
            } ?: return null
            return if (ID.matches(id)) SubLink(id) else null
        }
    }
}
