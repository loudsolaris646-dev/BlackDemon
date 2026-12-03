package online.blackdemon.app.vpn

import android.content.Context
import android.util.Log
import online.blackdemon.app.core.ConfigBuilder
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL

/**
 * Ядро sing-box: отдельный процесс (бинарник из APK, jniLibs/<abi>/libsingbox.so).
 * Слушает тот же локальный порт 10808, что и Xray, поэтому TUN и hev-socks5-tunnel не меняются.
 * Процесс работает под uid приложения, а приложение исключено из VPN — петли через туннель нет.
 */
object SingBox {
    private const val TAG = "sing-box"
    @Volatile private var proc: Process? = null

    fun binary(ctx: Context) = File(ctx.applicationInfo.nativeLibraryDir, "libsingbox.so")
    fun available(ctx: Context) = binary(ctx).let { it.exists() && it.length() > 0 }
    fun configFile(ctx: Context) = File(ctx.filesDir, "singbox.json")
    val running get() = proc?.isAlive == true

    /** Запуск и ожидание открытого порта. false — процесс упал или порт не открылся. */
    @Synchronized
    fun start(ctx: Context, timeoutMs: Long = 5_000): Boolean {
        stop()
        val cfg = configFile(ctx).takeIf { it.exists() } ?: return false
        val p = runCatching {
            ProcessBuilder(binary(ctx).absolutePath, "run", "-c", cfg.absolutePath, "-D", ctx.filesDir.absolutePath, "--disable-color")
                .redirectErrorStream(true).start()
        }.onFailure { Log.e(TAG, "start failed", it) }.getOrNull() ?: return false
        proc = p
        Thread { runCatching { p.inputStream.bufferedReader().forEachLine { Log.w(TAG, it) } } }.apply { isDaemon = true }.start()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (!p.isAlive) { Log.e(TAG, "exited: ${p.exitValue()}"); proc = null; return false }
            if (portOpen()) return true
            Thread.sleep(80)
        }
        stop(); return false
    }

    @Synchronized
    fun stop() {
        val p = proc ?: return
        proc = null
        runCatching {
            p.destroy()
            if (!p.waitFor(1_500, java.util.concurrent.TimeUnit.MILLISECONDS)) p.destroyForcibly()
        }
    }

    private fun portOpen(): Boolean = runCatching {
        Socket().use { it.connect(InetSocketAddress("127.0.0.1", ConfigBuilder.SOCKS_PORT), 150) }; true
    }.getOrDefault(false)

    /** Настоящий запрос через ядро: задержка в мс или null, если трафик не идёт. */
    fun probe(url: String, timeoutMs: Int): Int? = runCatching {
        val t0 = System.nanoTime()
        val c = URL(url).openConnection(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", ConfigBuilder.SOCKS_PORT))) as HttpURLConnection
        c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs; c.instanceFollowRedirects = false
        c.useCaches = false
        val code = c.responseCode
        c.disconnect()
        if (code in 200..399) ((System.nanoTime() - t0) / 1_000_000).toInt().coerceAtLeast(1) else null
    }.getOrNull()
}
