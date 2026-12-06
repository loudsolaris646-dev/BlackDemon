package online.blackdemon.app.core

import okhttp3.Dns
import okhttp3.OkHttpClient
import java.io.DataInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketAddress
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

/**
 * Локальный SOCKS ядра (Xray / sing-box), к которому подключается hev-socks5-tunnel.
 *
 * Скрытность: известная уязвимость VPN-клиентов — открытый SOCKS на 127.0.0.1:10808 без пароля.
 * Любое приложение на телефоне (банк, маркетплейс, «шпионский» SDK) может найти его сканированием
 * портов, пустить запрос через туннель и узнать IP сервера → сервер попадает в блок-лист.
 * Здесь порт случайный (новый при каждом запуске приложения), вход только по случайному логину
 * и паролю, которые знают ядро, туннель и само приложение. Чужое приложение получает отказ.
 */
object LocalProxy {
    private val rnd = SecureRandom()

    private data class Creds(val port: Int, val user: String, val pass: String)
    @Volatile private var creds: Creds? = null

    /**
     * Порт и пароль постоянны для установки приложения (хранятся в его закрытых настройках).
     * Иначе служба VPN, которую Android поднимает сам (после обновления, по виджету, при нехватке памяти),
     * запускалась со старым конфигом, а приложение стучалось с новым паролем — и VPN «зависал».
     */
    fun init(ctx: android.content.Context) {
        if (creds != null) return
        synchronized(this) {
            if (creds != null) return
            val sp = ctx.getSharedPreferences("lp", android.content.Context.MODE_PRIVATE)
            val p = sp.getInt("port", 0); val u = sp.getString("u", null); val w = sp.getString("p", null)
            creds = if (p in 20_000..60_000 && u != null && w != null) Creds(p, u, w)
            else Creds(pickPort(), token(12), token(24)).also {
                sp.edit().putInt("port", it.port).putString("u", it.user).putString("p", it.pass).commit()
            }
        }
    }

    private fun c(): Creds = creds ?: synchronized(this) { creds ?: Creds(pickPort(), token(12), token(24)).also { creds = it } }
    val port: Int get() = c().port
    val user: String get() = c().user
    val pass: String get() = c().pass

    /** Конфиг собран с текущими портом и паролем (сохранённый файл не устарел). */
    fun matches(config: String): Boolean = config.contains("\"port\":$port") && config.contains(pass)

    private fun token(n: Int): String {
        val abc = "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString { repeat(n) { append(abc[rnd.nextInt(abc.length)]) } }
    }

    private fun pickPort(): Int {
        repeat(20) {
            val p = 20_000 + rnd.nextInt(40_000)
            val free = runCatching { ServerSocket(p, 1, InetAddress.getByName("127.0.0.1")).use { } }.isSuccess
            if (free) return p
        }
        return 20_000 + rnd.nextInt(40_000)
    }

    /** Порт ядра открыт (без входа — только проверка, что слушает). */
    fun listening(timeoutMs: Int = 150): Boolean = runCatching {
        Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), timeoutMs) }; true
    }.getOrDefault(false)

    /**
     * Сокет, который при connect() проходит SOCKS5 с логином/паролем и просит ядро соединиться с адресом.
     * Имя хоста передаётся ядру как есть — DNS резолвит сервер, а не телефон.
     */
    private class AuthSocket : Socket() {
        override fun connect(endpoint: SocketAddress, timeout: Int) {
            val a = endpoint as InetSocketAddress
            val host = a.address?.hostName ?: a.hostString
            super.connect(InetSocketAddress("127.0.0.1", LocalProxy.port), timeout.coerceAtLeast(1000))
            val old = soTimeout
            soTimeout = timeout.coerceAtLeast(3000)
            handshake(host, a.port)
            soTimeout = old
        }

        private fun handshake(host: String, dport: Int) {
            val out = getOutputStream()
            val inp = DataInputStream(getInputStream())
            out.write(byteArrayOf(5, 1, 2)); out.flush()
            if (inp.readByte().toInt() != 5 || inp.readByte().toInt() != 2) throw IOException("SOCKS: нет входа по паролю")
            val u = LocalProxy.user.toByteArray(); val p = LocalProxy.pass.toByteArray()
            out.write(byteArrayOf(1, u.size.toByte()) + u + byteArrayOf(p.size.toByte()) + p); out.flush()
            inp.readByte(); if (inp.readByte().toInt() != 0) throw IOException("SOCKS: вход отклонён")
            val h = host.toByteArray()
            out.write(byteArrayOf(5, 1, 0, 3, h.size.toByte()) + h + byteArrayOf((dport shr 8).toByte(), dport.toByte())); out.flush()
            if (inp.readByte().toInt() != 5) throw IOException("SOCKS: неверный ответ")
            val rep = inp.readByte().toInt()
            inp.readByte()
            when (inp.readByte().toInt()) {
                1 -> inp.skipBytes(4)
                3 -> inp.skipBytes(inp.readUnsignedByte())
                4 -> inp.skipBytes(16)
            }
            inp.skipBytes(2)
            if (rep != 0) throw IOException("SOCKS: ядро не соединилось ($rep)")
        }
    }

    private object Factory : SocketFactory() {
        override fun createSocket(): Socket = AuthSocket()
        override fun createSocket(host: String, port: Int): Socket = AuthSocket().apply { connect(InetSocketAddress(host, port)) }
        override fun createSocket(host: String, port: Int, la: InetAddress?, lp: Int) = createSocket(host, port)
        override fun createSocket(host: InetAddress, port: Int): Socket = AuthSocket().apply { connect(InetSocketAddress(host, port)) }
        override fun createSocket(a: InetAddress, p: Int, la: InetAddress?, lp: Int) = createSocket(a, p)
    }

    /** «DNS» без запроса: имя уходит в ядро внутри SOCKS, там и резолвится. */
    private val passDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> =
            listOf(InetAddress.getByAddress(hostname, byteArrayOf(0, 0, 0, 0)))
    }

    /** OkHttp через туннель (с входом в локальный SOCKS). */
    fun client(b: OkHttpClient.Builder = OkHttpClient.Builder()): OkHttpClient =
        b.socketFactory(Factory).dns(passDns).proxy(java.net.Proxy.NO_PROXY).build()

    fun client(timeoutMs: Int): OkHttpClient = client(OkHttpClient.Builder()
        .connectTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
        .readTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
        .followRedirects(false))
}
