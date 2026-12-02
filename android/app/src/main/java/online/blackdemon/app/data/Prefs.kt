package online.blackdemon.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** Настройки и кэш. Ключ подписки — в зашифрованном хранилище. */
class Prefs(ctx: Context) {
    val plain: SharedPreferences = ctx.getSharedPreferences("bd", Context.MODE_PRIVATE)

    private val secure: SharedPreferences = runCatching {
        EncryptedSharedPreferences.create(
            ctx, "bd_secure",
            MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.getOrElse { ctx.getSharedPreferences("bd_secure_fallback", Context.MODE_PRIVATE) }

    var subId: String?
        get() = secure.getString("sub_id", null)
        set(v) = secure.edit { if (v == null) remove("sub_id") else putString("sub_id", v) }

    fun str(k: String, def: String? = null): String? = plain.getString(k, def)
    fun putStr(k: String, v: String?) = plain.edit { if (v == null) remove(k) else putString(k, v) }
    fun bool(k: String, def: Boolean) = plain.getBoolean(k, def)
    fun putBool(k: String, v: Boolean) = plain.edit { putBoolean(k, v) }
    fun int(k: String, def: Int = 0) = plain.getInt(k, def)
    fun putInt(k: String, v: Int) = plain.edit { putInt(k, v) }
    fun long(k: String, def: Long = 0) = plain.getLong(k, def)
    fun putLong(k: String, v: Long) = plain.edit { putLong(k, v) }
    fun remove(vararg keys: String) = plain.edit { keys.forEach { remove(it) } }
}
