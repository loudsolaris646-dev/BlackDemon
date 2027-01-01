package online.layersync.blackdemon.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

sealed interface Download {
    data object Idle : Download
    data class Running(val progress: Float) : Download
    data class Ready(val file: File) : Download
    data class Failed(val text: String) : Download
}

/** Загрузка обновления с докачкой. Перед установкой сверяются SHA-256, имя пакета, номер сборки и подпись. */
class Updater(private val ctx: Context) {
    suspend fun download(r: Release, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        if (!r.apkUrl.startsWith("https://")) throw SecurityException("Небезопасный адрес обновления")
        if (r.sha256.length != 64) throw SecurityException("В выпуске нет контрольной суммы")
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        val out = File(dir, "BlackDemon-${r.code}.apk")
        dir.listFiles()?.filter { !it.name.startsWith("BlackDemon-${r.code}.") }?.forEach { it.delete() }
        if (!(out.exists() && sha(out) == r.sha256)) {
            out.delete()
            val part = File(dir, "BlackDemon-${r.code}.part")
            var fails = 0
            while (true) {
                try { fetch(r, part, progress) { ensureActive() }; break } catch (e: IOException) {
                    if (++fails > 6) throw e
                    delay(1500L * fails)      // обрыв сети: продолжаем с того же места
                }
            }
            if (sha(part) != r.sha256) { part.delete(); throw SecurityException("Файл повреждён. Загрузите ещё раз") }
            if (!part.renameTo(out)) throw IOException("rename")
        }
        check(out, r)
        out
    }

    private fun fetch(r: Release, part: File, progress: (Float) -> Unit, alive: () -> Unit) {
        val have = part.length()
        val c = URL(r.apkUrl).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 20_000
            if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
            val code = c.responseCode
            if (code == 416) { part.delete(); throw IOException("range") }
            if (code != 200 && code != 206) throw IOException("HTTP $code")
            val resumed = code == 206
            var done = if (resumed) have else 0L
            val total = c.contentLength.toLong().let { if (it > 0) it + done else r.size }
            c.inputStream.use { i ->
                FileOutputStream(part, resumed).use { o ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        alive()
                        val n = i.read(buf); if (n < 0) break
                        o.write(buf, 0, n); done += n
                        if (total > 0) progress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            if (total > 0 && done < total) throw IOException("short read")
        } finally { c.disconnect() }
    }

    private fun check(apk: File, r: Release) {
        val pm = ctx.packageManager
        val a = pm.getPackageArchiveInfo(apk.absolutePath, flags) ?: bad(apk, "Файл обновления не читается")
        if (a.packageName != ctx.packageName) bad(apk, "Этот выпуск предназначен для другой сборки приложения")
        if (code(a) != r.code.toLong() || code(a) <= code(pm.getPackageInfo(ctx.packageName, 0))) bad(apk, "Номер версии не совпадает с описанием")
        val mine = certs(pm.getPackageInfo(ctx.packageName, flags)); val theirs = certs(a)
        if (theirs.isEmpty() || theirs != mine) bad(apk, "Подпись обновления не совпадает. Установка отменена")
    }

    private fun bad(f: File, why: String): Nothing { f.delete(); throw SecurityException(why) }

    fun install(apk: File) {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", apk)
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun sha(f: File): String {
        val d = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }
        return d.digest().joinToString("") { "%02x".format(it) }
    }

    @Suppress("DEPRECATION")
    private val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    @Suppress("DEPRECATION")
    private fun code(i: PackageInfo) = if (Build.VERSION.SDK_INT >= 28) i.longVersionCode else i.versionCode.toLong()
    @Suppress("DEPRECATION")
    private fun certs(i: PackageInfo): Set<String> =
        (if (Build.VERSION.SDK_INT >= 28) i.signingInfo?.apkContentsSigners else i.signatures).orEmpty().map { it.toCharsString() }.toSet()
}
