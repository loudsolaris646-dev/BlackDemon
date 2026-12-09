package online.blackdemon.app.data

import android.content.Context
import android.telephony.TelephonyManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import libv2ray.Libv2ray
import online.blackdemon.app.BuildConfig
import online.blackdemon.app.core.BD
import online.blackdemon.app.core.ConfigBuilder
import online.blackdemon.app.core.Node
import online.blackdemon.app.core.groupTitle
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Диагностика: почему не подключается к стране. Для каждого сервера и протокола три шага:
 *  1) DNS — находится ли адрес сервера;
 *  2) TCP — пускает ли сеть к серверу (блокировка по IP / сервер выключен);
 *  3) VPN — проходит ли рукопожатие протокола и открывается ли проверочная страница (DPI, белые списки).
 * По результату — понятный вывод для пользователя и подробный текст для поддержки.
 */
object Diagnostics {

    data class Step(val ok: Boolean, val ms: Int?, val err: String?)
    data class Check(val node: Node, val dns: Step, val tcp: Step, val vpn: Step) {
        val works get() = vpn.ok
        val verdict: String get() = when {
            vpn.ok -> "работает · ${vpn.ms} мс"
            !dns.ok -> "адрес сервера не находится (DNS)"
            !tcp.ok && isTimeout(tcp.err) -> "сервер не отвечает — блокировка по IP или сервер выключен"
            !tcp.ok -> "соединение отклонено — порт закрыт или заблокирован"
            isReset(vpn.err) -> "соединение рвётся после подключения — признаки DPI оператора"
            isTimeout(vpn.err) -> "рукопожатие не проходит — DPI или белые списки оператора"
            else -> "протокол не работает: ${vpn.err.orEmpty().take(80)}"
        }
    }
    data class Country(val group: String, val checks: List<Check>) {
        val title get() = groupTitle(group)
        val works get() = checks.any { it.works }
        val best get() = checks.filter { it.works }.minByOrNull { it.vpn.ms ?: Int.MAX_VALUE }
        /** Главная причина: самый частый вывод среди нерабочих. */
        val reason: String get() = if (notConfigured) "не настроен (нет DNS-записи)" else best?.let { "работает · ${it.vpn.ms} мс через ${proto(it.node)}" }
            // главное — что с основными протоколами: сеть пускает к серверу, но рвёт рукопожатие (DPI/белые списки);
            // закрытые запасные порты — второстепенно
            ?: (checks.filter { it.tcp.ok }.ifEmpty { checks })
                .groupingBy { it.verdict }.eachCount().maxByOrNull { it.value }?.key ?: "нет серверов"
        /** Мост White list без DNS-записи — не настроен, а не «сломан». */
        val notConfigured get() = group == "wl" && checks.isNotEmpty() && checks.all { !it.dns.ok }
    }
    data class Report(val env: String, val countries: List<Country>, val whitelist: Boolean) {
        val summary: String get() {
            val real = countries.filter { !it.notConfigured }
            val dead = real.filter { !it.works }
            val wlNote = if (countries.any { it.notConfigured }) " · сервер белых списков не настроен" else ""
            return when {
                real.isEmpty() -> "В подписке нет серверов$wlNote"
                dead.isEmpty() -> "Все страны работают$wlNote"
                whitelist && dead.size == real.size -> "Оператор включил белые списки — нужен сервер белых списков$wlNote"
                dead.size == real.size -> "Ни одна страна не работает: " + dead.first().reason + wlNote
                else -> dead.groupBy { it.reason }.entries.joinToString("; ") { (r, cs) -> cs.joinToString { it.title } + " — " + r } +
                    ". Работает: " + real.filter { it.works }.joinToString { it.title } + wlNote
            }
        }

        fun text(): String = buildString {
            appendLine("=== Диагностика BlackDemon ===")
            appendLine(env)
            appendLine("Итог: $summary")
            countries.forEach { c ->
                appendLine()
                appendLine("■ ${c.title} — ${c.reason}")
                c.checks.forEach { k ->
                    appendLine("  · ${proto(k.node)} ${k.node.host}:${k.node.port}")
                    appendLine("    DNS ${fmt(k.dns)} | TCP ${fmt(k.tcp)} | VPN ${fmt(k.vpn)}")
                    appendLine("    → ${k.verdict}")
                }
            }
        }
    }

    private fun fmt(s: Step) = if (s.ok) "ok ${s.ms ?: ""}мс" else "ошибка: ${s.err.orEmpty().take(120)}"
    fun proto(n: Node): String = n.transport.removePrefix("vless-").removePrefix("vmess-").removePrefix("trojan-")
        .replace(ConfigBuilder.FRAG, " (+дробление)")

    private fun isTimeout(e: String?) = e != null && Regex("timeout|timed out|deadline|i/o timeout", RegexOption.IGNORE_CASE).containsMatchIn(e)
    private fun isReset(e: String?) = e != null && Regex("reset|EOF|closed|broken pipe|refused", RegexOption.IGNORE_CASE).containsMatchIn(e)

    private var envReady = false

    suspend fun run(ctx: Context, nodes: List<Node>, mobile: Boolean, whitelist: Boolean, onProgress: (Int, Int) -> Unit): Report =
        withContext(Dispatchers.IO) {
            if (!envReady) runCatching { Libv2ray.initCoreEnv(ctx.filesDir.absolutePath, ""); envReady = true }
            val list = nodes.distinctBy { ConfigBuilder.fp(it) }
            var done = 0
            val sem = Semaphore(3)
            val checks = coroutineScope {
                list.map { n ->
                    async {
                        sem.withPermit {
                            val dns = timed { if (isIp(n.host)) "" else InetAddress.getAllByName(n.host).first().hostAddress.orEmpty() }
                            val tcp = if (!dns.ok) Step(false, null, "нет адреса") else timed {
                                Socket().use { it.connect(InetSocketAddress(n.host, n.port), 5_000) }; ""
                            }
                            val vpn = if (!tcp.ok) Step(false, null, "не дошли до сервера") else {
                                val t = System.nanoTime()
                                val r = withTimeoutOrNull(12_000) {
                                    runCatching { Libv2ray.measureOutboundDelay(ConfigBuilder.probeConfig(n, mobile, emptyMap()), BD.URL_TEST) }
                                } ?: Result.failure<Long>(Exception("timeout 12 s"))
                                r.fold(
                                    { ms -> if (ms > 0) Step(true, ms.toInt(), null) else Step(false, null, "нет ответа (${ms})") },
                                    { e -> Step(false, ((System.nanoTime() - t) / 1_000_000).toInt(), e.message ?: e.javaClass.simpleName) },
                                )
                            }
                            synchronized(this@Diagnostics) { done++ }
                            onProgress(done, list.size)
                            Check(n, dns, tcp, vpn)
                        }
                    }
                }.awaitAll()
            }
            Report(env(ctx, mobile, whitelist), checks.groupBy { it.node.group }.map { (g, cs) -> Country(g, cs) }
                .sortedWith(compareBy({ !it.works }, { it.title })), whitelist)
        }

    private inline fun timed(block: () -> String): Step {
        val t = System.nanoTime()
        return runCatching { block() }.fold(
            { Step(true, ((System.nanoTime() - t) / 1_000_000).toInt(), null) },
            { Step(false, null, it.message ?: it.javaClass.simpleName) },
        )
    }

    private fun isIp(h: String) = h.matches(Regex("^[0-9.]+$")) || h.contains(':')

    private fun env(ctx: Context, mobile: Boolean, whitelist: Boolean): String {
        val tm = ctx.getSystemService(TelephonyManager::class.java)
        val op = runCatching { tm?.networkOperatorName }.getOrNull().orEmpty()
        return "Версия ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Android ${android.os.Build.VERSION.RELEASE} · " +
            "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\n" +
            "Сеть: ${if (mobile) "мобильная" else "Wi-Fi/другая"}${if (op.isNotEmpty()) " · $op" else ""}" +
            (if (whitelist) " · обнаружены белые списки" else "") +
            "\nВремя: " + java.text.SimpleDateFormat("dd.MM.yyyy HH:mm:ss", java.util.Locale.US).format(java.util.Date())
    }

    /** Логи приложения и ядер (свои записи процесса) без ключей и паролей. */
    fun collectLogs(): String = runCatching {
        val p = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "time", "-t", "3000"))
        val txt = p.inputStream.bufferedReader().readText()
        sanitize(txt)
    }.getOrElse { "logcat недоступен: ${it.message}" }

    private val UUID = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
    private val LINK = Regex("(vless|vmess|trojan|ss|hysteria2?|tuic)://\\S+")
    private val KEYS = Regex("(\"(?:id|password|publicKey|privateKey|shortId|uuid)\"\\s*:\\s*\")[^\"]*\"")
    fun sanitize(s: String) = s.replace(LINK, "$1://***").replace(UUID, "********-uuid").replace(KEYS, "$1***\"")
}
