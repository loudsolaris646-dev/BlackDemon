package online.blackdemon.app.data

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Request
import online.blackdemon.app.BuildConfig
import online.blackdemon.app.core.BD
import online.blackdemon.app.update.InstallReceiver
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

data class AppUpdate(
    val versionCode: Int,
    val versionName: String,
    val urls: List<String>,
    val sha256: String,
    val cert: String,          // SHA-256 сертификата подписи (пусто — не проверяем заранее)
    val mandatory: Boolean,
    val changelog: String,
    val size: Long,
)

/**
 * Автообновление.
 * Источники манифеста: GitHub Releases (основной) и app.blackdemon.online (резервный зеркальный сайт).
 * Берётся самая новая версия из доступных; APK качается с первого рабочего адреса.
 * Защита: SHA-256 файла + совпадение сертификата подписи с установленным приложением.
 */
object Updater {

    private val allowedHosts = setOf(BD.APP_HOST, "github.com")

    private fun allowed(url: String): Boolean {
        val u = Uri.parse(url)
        if (u.scheme != "https") return false
        if (u.host == "github.com") return u.path.orEmpty().startsWith("/${BD.GITHUB_REPO}/releases/download/")
        return u.host in allowedHosts
    }

    suspend fun check(): AppUpdate? = withContext(Dispatchers.IO) {
        val found = coroutineScope {
            listOf(BD.UPDATE_MANIFEST, BD.UPDATE_MANIFEST_GITHUB).map { src ->
                async { UpdateNet.clients().firstNotNullOfOrNull { c -> runCatching { fetch(c, src) }.getOrNull() } }
            }.awaitAll()
        }.filterNotNull()
        val best = found.maxByOrNull { it.versionCode } ?: return@withContext null
        // Адреса APK из всех источников одной и той же версии — чем больше зеркал, тем надёжнее
        val urls = found.filter { it.versionCode == best.versionCode && it.sha256 == best.sha256 }
            .flatMap { it.urls }.distinct()
            .sortedBy { if (Uri.parse(it).host == BD.APP_HOST) 0 else 1 } // своё зеркало первым — GitHub режут чаще
        best.copy(urls = urls).takeIf { it.versionCode > BuildConfig.VERSION_CODE && it.urls.isNotEmpty() }
    }

    private fun fetch(client: okhttp3.OkHttpClient, src: String): AppUpdate? {
        val body = client.newCall(Request.Builder().url(src).header("Cache-Control", "no-cache").build()).execute().use {
            if (it.code != 200) return null
            it.body?.string().orEmpty()
        }
        val j = JSONObject(body)
        val urls = buildList {
            j.optJSONArray("urls")?.let { a -> for (i in 0 until a.length()) add(a.getString(i)) }
            j.optString("url").takeIf { it.isNotEmpty() }?.let { add(it) }
        }.filter(::allowed)
        val sha = j.optString("sha256").lowercase()
        if (sha.length != 64) return null
        return AppUpdate(
            j.getInt("versionCode"), j.optString("versionName"), urls, sha,
            j.optString("cert").lowercase().replace(":", ""), j.optBoolean("mandatory"),
            j.optString("changelog"), j.optLong("size"),
        )
    }

    /** SHA-256 сертификата, которым подписано установленное приложение. */
    fun installedCert(ctx: Context): String = runCatching {
        val pm = ctx.packageManager
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            val info = pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
            if (info == null) emptyArray() else if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
        } else {
            @Suppress("DEPRECATION") pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNATURES).signatures
        }
        sigs?.firstOrNull()?.toByteArray()?.let(::sha256) ?: ""
    }.getOrDefault("")

    /** Можно ли поставить обновление поверх (тот же ключ подписи). */
    fun sameSigner(ctx: Context, u: AppUpdate): Boolean = u.cert.isEmpty() || u.cert == installedCert(ctx)

    suspend fun download(ctx: Context, u: AppUpdate, onProgress: (Float) -> Unit = {}): File = withContext(Dispatchers.IO) {
        val file = File(ctx.cacheDir, "blackdemon-${u.versionCode}.apk")
        if (file.exists() && sha256(file) == u.sha256) return@withContext file
        ctx.cacheDir.listFiles { f: File -> f.name.startsWith("blackdemon-") && f.name.endsWith(".apk") }?.forEach { it.delete() }
        var last: Exception? = null
        val clients = UpdateNet.clients()
        for (client in clients) for (url in u.urls) {
            try {
                val md = MessageDigest.getInstance("SHA-256")
                client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    if (r.code != 200) throw Exception("HTTP ${r.code}")
                    val body = r.body ?: throw Exception("пустой ответ")
                    val total = body.contentLength().takeIf { it > 0 } ?: u.size
                    var got = 0L
                    body.byteStream().use { input ->
                        file.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n); md.update(buf, 0, n); got += n
                                if (total > 0) onProgress((got.toFloat() / total).coerceAtMost(1f))
                            }
                        }
                    }
                }
                val sha = md.digest().joinToString("") { "%02x".format(it) }
                if (sha == u.sha256) return@withContext file
                last = Exception("Файл обновления повреждён")
            } catch (e: Exception) {
                last = e
            }
            file.delete()
        }
        android.util.Log.w("BlackDemon", "update download failed", last)
        throw Exception(
            if (clients.size == 1 && last is java.io.IOException)
                "Не удалось скачать обновление: сервер обновлений недоступен в вашей сети. Включите VPN и нажмите «Проверить» ещё раз."
            else "Не удалось скачать обновление. Проверьте интернет и попробуйте ещё раз."
        )
    }

    /** Проверка подписи скачанного APK до установки. */
    fun apkCert(ctx: Context, file: File): String = runCatching {
        val pm = ctx.packageManager
        val sig = if (Build.VERSION.SDK_INT >= 28) {
            val info = pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNING_CERTIFICATES)?.signingInfo
            info?.apkContentsSigners?.firstOrNull()
        } else {
            @Suppress("DEPRECATION") pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNATURES)?.signatures?.firstOrNull()
        }
        sig?.toByteArray()?.let(::sha256) ?: ""
    }.getOrDefault("")

    /**
     * Установка через PackageInstaller. На Android 12+ после первого самообновления
     * приложение становится «установщиком» самого себя и следующие версии ставятся без вопросов.
     * Если система всё же попросит подтверждение — придёт уведомление (см. InstallReceiver).
     */
    fun install(ctx: Context, file: File, interactive: Boolean) {
        if (!ctx.packageManager.canRequestPackageInstalls() && interactive) {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            setSize(file.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            if (Build.VERSION.SDK_INT >= 34) setPackageSource(PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { s ->
            s.openWrite("base.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                s.fsync(out)
            }
            val intent = Intent(ctx, InstallReceiver::class.java)
                .setAction(InstallReceiver.ACTION)
                .putExtra(InstallReceiver.EXTRA_INTERACTIVE, interactive)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            s.commit(PendingIntent.getBroadcast(ctx, id, intent, flags).intentSender)
        }
    }

    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val buf = ByteArray(64 * 1024); while (true) { val n = i.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
