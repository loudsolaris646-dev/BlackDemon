package online.blackdemon.app.core

/** Режим маршрутизации. */
enum class RouteMode(val title: String, val hint: String) {
    RU_DIRECT("Российское — напрямую", "Сайты и сервисы РФ, банки и Госуслуги идут без VPN, остальное — через VPN"),
    BLOCKED_ONLY("Через VPN — только заблокированное", "Через VPN только недоступные в РФ сайты и мессенджеры, всё остальное напрямую"),
    ALL("Всё через VPN", "Весь трафик через защищённое соединение, кроме российских сайтов");

    companion object {
        // «Всё через VPN» больше не выбирается: российское теперь всегда напрямую, остальное — через VPN
        fun of(s: String?) = entries.firstOrNull { it.name == s && it != ALL } ?: RU_DIRECT
    }
}

data class Routing(
    val mode: RouteMode = RouteMode.RU_DIRECT,
    val directDomains: List<String> = emptyList(),   // свои сайты: всегда напрямую
    val proxyDomains: List<String> = emptyList(),    // свои сайты: всегда через VPN
    val bypassApps: Set<String> = emptySet(),        // приложения в обход VPN
) {
    companion object {
        /** «example.ru», «https://example.ru/path», «*.example.ru» → «example.ru». Мусор отбрасываем. */
        fun parseDomains(text: String): List<String> = text.split('\n', ',', ' ', ';')
            .map { it.trim().lowercase().removePrefix("https://").removePrefix("http://").removePrefix("*.").removePrefix(".") }
            .map { it.substringBefore('/').substringBefore(':') }
            .filter { Regex("^[a-z0-9а-яё-]+(\\.[a-z0-9а-яё-]+)+$").matches(it) }
            .map { java.net.IDN.toASCII(it) }
            .distinct()
    }
}

/**
 * Популярные российские приложения, которые лучше пускать мимо VPN:
 * банки и Госуслуги часто не работают с зарубежным IP или при включённом VPN.
 * Показываются только те, что установлены на телефоне.
 */
val RU_APPS = linkedMapOf(
    "ru.sberbankmobile" to "СберБанк",
    "com.idamob.tinkoff.android" to "Т-Банк",
    "ru.vtb24.mobilebanking.android" to "ВТБ",
    "ru.alfabank.mobile.android" to "Альфа-Банк",
    "ru.raiffeisennews" to "Райффайзен",
    "ru.gazprombank.android.mobilebank.app" to "Газпромбанк",
    "ru.psbank.mobile" to "ПСБ",
    "ru.mts.money" to "МТС Банк",
    "ru.pochtabank.pochtaapp" to "Почта Банк",
    "ru.sovcomcard.halva.v1" to "Халва",
    "ru.rshb.dbo" to "Россельхозбанк",
    "ru.ozon.fintech.finance" to "Ozon Банк",
    "ru.nspk.mirpay" to "Mir Pay",
    "ru.nspk.sbpay" to "СБПэй",
    "ru.rostel" to "Госуслуги",
    "ru.gosuslugi.goskey" to "Госключ",
    "ru.fns.lkfl" to "Налоги ФЛ",
    "ru.mos.app" to "Моя Москва",
    "ru.mos.polls" to "Активный гражданин",
    "ru.vk.store" to "RuStore",
    "com.vkontakte.android" to "ВКонтакте",
    "ru.ok.android" to "Одноклассники",
    "ru.mail.mailapp" to "Почта Mail",
    "ru.yandex.searchplugin" to "Яндекс",
    "ru.yandex.taxi" to "Яндекс Go",
    "ru.yandex.yandexmaps" to "Яндекс Карты",
    "ru.yandex.yandexnavi" to "Яндекс Навигатор",
    "ru.yandex.music" to "Яндекс Музыка",
    "ru.yandex.disk" to "Яндекс Диск",
    "ru.yandex.mail" to "Яндекс Почта",
    "com.yandex.browser" to "Яндекс Браузер",
    "ru.kinopoisk" to "Кинопоиск",
    "ru.rutube.app" to "RUTUBE",
    "ru.ivi.client" to "Иви",
    "ru.more.play" to "Okko",
    "ru.ozon.app.android" to "Ozon",
    "com.wildberries.ru" to "Wildberries",
    "com.avito.android" to "Авито",
    "ru.dublgis.dgismobile" to "2ГИС",
    "ru.beru.android" to "Яндекс Маркет",
    "ru.megamarket.marketplace" to "Мегамаркет",
    "ru.mts.mymts" to "Мой МТС",
    "ru.megafon.mlk" to "МегаФон",
    "ru.beeline.services" to "Билайн",
    "ru.tele2.mytele2" to "T2",
    "ru.rzd.pass" to "РЖД Пассажирам",
    "ru.hh.android" to "hh.ru",
    "ru.cdek.ae" to "СДЭК",
    "com.octopod.russianpost.client.android" to "Почта России",
    "ru.dodopizza.app" to "Додо",
    "ru.samokat.app" to "Самокат",
    "com.deliveryclub" to "Delivery Club",
    "ru.sbcs.store" to "СберМаркет",
    "ru.foodfox.client" to "Яндекс Еда",
    "ru.lentaonline" to "Лента",
    "ru.vkusvill" to "ВкусВилл",
    "ru.perekrestok.app" to "Перекрёсток",
    "ru.pyaterochka.app.browser" to "Пятёрочка",
    "ru.magnit.express.android" to "Магнит",
    "ru.oneme.app" to "MAX",
    "com.vk.vkvideo" to "VK Видео",
    "com.yandex.bank" to "Яндекс Банк",
    "ru.yoo.money" to "ЮMoney",
    "ru.sberbank.sbbol" to "СберБизнес",
    "ru.nalog.www" to "Мой налог",
    "ru.aeroflot" to "Аэрофлот",
    "ru.tinkoff.investing" to "Т-Инвестиции",
)
