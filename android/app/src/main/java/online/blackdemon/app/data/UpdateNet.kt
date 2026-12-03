package online.blackdemon.app.data

import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import online.blackdemon.app.core.BD
import online.blackdemon.app.core.ConfigBuilder
import org.json.JSONObject
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * Сеть для обновлений приложения. Обычный Net не годится:
 *  - GitHub отдаёт файлы релиза через переадресацию на *.githubusercontent.com — её нужно пройти
 *    (но только на свои домены);
 *  - у части провайдеров не резолвится github.com — тогда спрашиваем адрес у DNS-over-HTTPS (1.1.1.1, 8.8.8.8);
 *  - если GitHub заблокирован, а VPN включён — качаем через сам туннель (локальный SOCKS ядра):
 *    приложение исключено из VPN, поэтому без этого обновление шло бы мимо туннеля.
 */
object UpdateNet {
    private val okHosts = setOf(BD.APP_HOST, "github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com")

    private fun hostOk(h: String) = h in okHosts || h.endsWith(".githubusercontent.com")

    /** Клиент без своего DNS — им делаем DoH-запросы к 1.1.1.1/8.8.8.8 по IP. */
    private val dohClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS).readTimeout(5, TimeUnit.SECONDS).build()

    private fun doh(host: String): List<InetAddress> {
        val sources = listOf(
            "https://1.1.1.1/dns-query?name=$host&type=A",
            "https://8.8.8.8/resolve?name=$host&type=A",
            "https://1.0.0.1/dns-query?name=$host&type=A",
        )
        for (src in sources) {
            val ips = runCatching {
                dohClient.newCall(Request.Builder().url(src).header("accept", "application/dns-json").build()).execute().use { r ->
                    val a = JSONObject(r.body?.string().orEmpty()).optJSONArray("Answer") ?: return@use emptyList()
                    (0 until a.length()).mapNotNull { a.optJSONObject(it) }
                        .filter { it.optInt("type") == 1 }
                        .mapNotNull { runCatching { InetAddress.getByName(it.getString("data")) }.getOrNull() }
                }
            }.getOrDefault(emptyList())
            if (ips.isNotEmpty()) return ips
        }
        return emptyList()
    }

    private val dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val sys = runCatching { Dns.SYSTEM.lookup(hostname) }
            sys.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
            val alt = doh(hostname)
            if (alt.isNotEmpty()) return alt
            throw (sys.exceptionOrNull() as? UnknownHostException) ?: UnknownHostException(hostname)
        }
    }

    private fun builder() = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(false)
        .addNetworkInterceptor { chain ->
            val r = chain.request()
            if (r.url.scheme != "https" || !hostOk(r.url.host)) throw java.io.IOException("переход на чужой адрес")
            chain.proceed(if (r.header("User-Agent") == null) r.newBuilder().header("User-Agent", BD.USER_AGENT).build() else r)
        }

    /** Напрямую (системный DNS → DoH). */
    val direct: OkHttpClient = builder().dns(dns).build()

    /** Через включённый VPN: локальный SOCKS ядра, DNS резолвит сервер. */
    val viaVpn: OkHttpClient = builder()
        .proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", ConfigBuilder.SOCKS_PORT)))
        .build()

    /** Клиенты по порядку: при включённом VPN туннель первым — он обходит блокировки. */
    fun clients(): List<OkHttpClient> {
        val vpn = runCatching { online.blackdemon.app.vpn.XrayVpnService.realStatus() == "connected" }.getOrDefault(false)
        return if (vpn) listOf(viaVpn, direct) else listOf(direct)
    }
}
