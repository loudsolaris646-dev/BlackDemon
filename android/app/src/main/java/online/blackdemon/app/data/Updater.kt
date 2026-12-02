package online.blackdemon.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import online.blackdemon.app.BuildConfig
import online.blackdemon.app.core.BD
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

data class AppUpdate(val versionCode: Int, val versionName: String, val url: String, val sha256: String,
                     val mandatory: Boolean, val changelog: String)

/** Автообновление с app.blackdemon.online: APK только с этого домена, проверка SHA-256. */
object Updater {

    suspend fun check(): AppUpdate? = withContext(Dispatchers.IO) {
        runCatching {
            val body = Net.http.newCall(Request.Builder().url(BD.UPDATE_MANIFEST).build()).execute().use {
                if (it.code != 200) return@runCatching null
                it.body?.string().orEmpty()
            }
            val j = JSONObject(body)
            val url = Uri.parse(j.getString("url"))
            if (url.scheme != "https" || url.host != BD.APP_HOST) return@runCatching null
            val code = j.getInt("versionCode")
            if (code <= BuildConfig.VERSION_CODE) return@runCatching null
            AppUpdate(code, j.optString("versionName"), url.toString(), j.optString("sha256").lowercase(),
                j.optBoolean("mandatory"), j.optString("changelog"))
        }.getOrNull()
    }

    suspend fun download(ctx: Context, u: AppUpdate, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val file = File(ctx.cacheDir, "blackdemon-${u.versionCode}.apk")
        val md = MessageDigest.getInstance("SHA-256")
        Net.http.newCall(Request.Builder().url(u.url).build()).execute().use { r ->
            if (r.code != 200) throw Exception("Ошибка загрузки (${r.code})")
            val total = r.body!!.contentLength()
            var got = 0L
            r.body!!.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n); md.update(buf, 0, n); got += n
                        if (total > 0) onProgress(got.toFloat() / total)
                    }
                }
            }
        }
        val sha = md.digest().joinToString("") { "%02x".format(it) }
        if (sha != u.sha256) { file.delete(); throw Exception("Файл обновления повреждён") }
        file
    }

    fun install(ctx: Context, file: File) {
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
