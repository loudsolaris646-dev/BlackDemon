package online.blackdemon.app.core

/** Все домены проекта. Подписка принимается ТОЛЬКО с [SUB_HOST]. */
object BD {
    const val SUB_HOST = "sub.layersync.online"

    /** Префикс пути подписки, если ссылки вида https://sub.layersync.online/<prefix>/<id>. Пусто — без префикса. */
    const val SUB_PATH_PREFIX = ""

    const val API_BASE = "https://api.layersync.online"
    const val APP_HOST = "app.blackdemon.online"
    const val APP_SITE = "https://app.blackdemon.online"
    const val SITE = "https://blackdemon.online"
    const val WL_HOST = "bs.blackdemon.online"
    /** Резервный источник обновлений — зеркало на app.blackdemon.online. */
    const val UPDATE_MANIFEST = "$APP_SITE/update/latest.json"
    /** Основной источник обновлений — GitHub Releases (тег app-latest). */
    const val GITHUB_REPO = "loudsolaris646-dev/BlackDemon"
    const val UPDATE_MANIFEST_GITHUB = "https://github.com/$GITHUB_REPO/releases/download/app-latest/latest.json"
    const val BOT_URL = "https://t.me/BlackDemonkvn_bot"
    /** Mini App бота сразу, минуя чат: ?startapp=ranks | app | me. */
    const val MINIAPP = "$BOT_URL?startapp"
    fun miniApp(page: String) = "$BOT_URL?startapp=$page"
    /** Кошелёк ЮMoney для оплаты картой (номер 4100…). Пусто — кнопка ЮMoney показывается, только если сервер прислал yoomoney_url. */
    const val YOOMONEY_WALLET = ""
    const val SUPPORT_URL = "https://t.me/blackdemon_support2"
    /** Постоянные ссылки бренда: куда они ведут, решает сервер (/setlink в боте) — менять приложение не нужно. */
    const val COMMUNITY_URL = "$SITE/tg/chat"   // t.me/blackdemon_hub
    /** Раздел сообщества: connect | plans | app | router | reviews | rules | status | talk. */
    fun topic(key: String) = "$SITE/tg/$key"
    const val NEWS_URL = "$SITE/tg/news"
    const val URL_TEST = "https://www.gstatic.com/generate_204"
    const val USER_AGENT = "BlackDemon/1.0 (Android)"
    const val CLASH_PORT = 9090
}
