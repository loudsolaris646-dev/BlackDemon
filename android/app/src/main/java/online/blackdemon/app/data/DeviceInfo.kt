package online.blackdemon.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import java.security.MessageDigest

/** HWID для лимита устройств в панели BlackDemon: стабильный и не раскрывает ANDROID_ID. */
object DeviceInfo {
    @SuppressLint("HardwareIds")
    fun hwid(ctx: Context): String {
        val id = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"
        val hash = MessageDigest.getInstance("SHA-256").digest("$id:${ctx.packageName}".toByteArray())
        return hash.joinToString("") { "%02x".format(it) }.take(32)
    }

    val model: String get() = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
    val osVersion: String get() = Build.VERSION.RELEASE
}
