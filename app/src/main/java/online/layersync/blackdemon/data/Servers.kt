package online.layersync.blackdemon.data

import android.net.Uri
import android.util.Base64

data class Server(val name: String, val host: String, val port: Int, val link: String) {
    val network: String = Regex("[?&]type=([^&#]+)").find(link)?.groupValues?.get(1)?.lowercase()?.let {
        when (it) { "splithttp" -> "xhttp"; "tcp" -> "raw"; else -> it }
    } ?: "raw"
}

/** Подписка в base64 или обычным текстом: по ссылке на строку. */
object Servers {
    fun parse(body: String): List<Server> {
        val t = body.trim()
        val text = if (t.contains("://")) t else
            runCatching { String(Base64.decode(t, Base64.DEFAULT)) }.recoverCatching { String(Base64.decode(t, Base64.URL_SAFE)) }.getOrDefault("")
        return text.lines().mapNotNull { one(it.trim()) }
    }

    fun one(s: String): Server? {
        if (!s.startsWith("vless://") && !s.startsWith("trojan://")) return null
        val u = Uri.parse(s)
        val host = u.host?.takeIf { it.isNotBlank() } ?: return null
        return Server(u.fragment?.ifBlank { null } ?: host, host, if (u.port > 0) u.port else 443, s)
    }
}

data class Place(val title: String, val code: String)

private val PLACES: List<Triple<String, String, List<String>>> = listOf(
    Triple("Польша", "PL", listOf("польш", "poland", "warsaw")), Triple("Германия", "DE", listOf("герман", "germany", "frankfurt", "berlin")),
    Triple("Нидерланды", "NL", listOf("нидер", "netherlands", "amsterdam")), Triple("Финляндия", "FI", listOf("финлянд", "finland", "helsinki")),
    Triple("Швеция", "SE", listOf("швец", "sweden", "stockholm")), Triple("Франция", "FR", listOf("франц", "france", "paris")),
    Triple("Великобритания", "GB", listOf("британ", "англи", "london", "united kingdom")), Triple("США", "US", listOf("сша", "usa", "united states", "new york")),
    Triple("Турция", "TR", listOf("турц", "turkey", "istanbul")), Triple("Казахстан", "KZ", listOf("казах", "kazakh", "almaty", "astana")),
    Triple("Россия", "RU", listOf("росси", "russia", "moscow", "москва")), Triple("Латвия", "LV", listOf("латви", "latvia", "riga")),
    Triple("Литва", "LT", listOf("литв", "lithuania", "vilnius")), Triple("Эстония", "EE", listOf("эстон", "estonia", "tallinn")),
    Triple("Сингапур", "SG", listOf("сингап", "singapore")), Triple("Япония", "JP", listOf("япон", "japan", "tokyo")),
    Triple("Гонконг", "HK", listOf("гонконг", "hong kong", "hongkong")), Triple("Канада", "CA", listOf("канад", "canada", "toronto")),
    Triple("Чехия", "CZ", listOf("чех", "czech", "prague")), Triple("Австрия", "AT", listOf("австри", "austria", "vienna")),
    Triple("Швейцария", "CH", listOf("швейц", "switzerland", "zurich")), Triple("Италия", "IT", listOf("итал", "italy", "milan")),
    Triple("Испания", "ES", listOf("испан", "spain", "madrid")), Triple("Румыния", "RO", listOf("румын", "romania", "bucharest")),
    Triple("Болгария", "BG", listOf("болгар", "bulgaria", "sofia")), Triple("Армения", "AM", listOf("армен", "armenia", "yerevan")),
    Triple("Грузия", "GE", listOf("грузи", "georgia", "tbilisi")), Triple("ОАЭ", "AE", listOf("оаэ", "эмират", "dubai")),
    Triple("Израиль", "IL", listOf("израил", "israel", "tel aviv")), Triple("Молдова", "MD", listOf("молдов", "moldova")),
    Triple("Норвегия", "NO", listOf("норвег", "norway", "oslo")), Triple("Дания", "DK", listOf("дания", "denmark", "copenhagen")),
    Triple("Украина", "UA", listOf("украин", "ukraine", "kyiv")),
)

/** Страна по имени узла. Незнакомое имя показывается как есть, без префикса «BlackDemon». */
fun placeOf(name: String): Place {
    val low = name.lowercase()
    PLACES.firstOrNull { p -> p.third.any { low.contains(it) } }?.let { return Place(it.first, it.second) }
    val clean = name.replace(Regex("(?i)^blackdemon"), "").filter { it.isLetterOrDigit() || it in " -._" }.trim(' ', '-', '.', '_').ifBlank { name }
    return Place(clean, clean.take(2).uppercase())
}
