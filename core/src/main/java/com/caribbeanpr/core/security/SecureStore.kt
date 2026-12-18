package com.caribbeanpr.core.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.caribbeanpr.core.ErrorLog

/**
 * Almacén cifrado (AES-256 con Android Keystore) para claves de API, tokens y
 * contraseñas. Si el Keystore del equipo falla, los datos se guardan solo en
 * memoria durante la sesión: nunca en texto plano.
 */
class SecureStore(context: Context) {
    private val memory = mutableMapOf<String, String>()
    private val prefs: SharedPreferences? = create(context.applicationContext)

    val isPersistent: Boolean get() = prefs != null

    fun get(key: String): String? = prefs?.getString(key, null) ?: memory[key]

    fun put(key: String, value: String?) {
        if (value.isNullOrBlank()) {
            prefs?.edit()?.remove(key)?.apply()
            memory.remove(key)
            return
        }
        if (prefs != null) prefs.edit().putString(key, value).apply() else memory[key] = value
    }

    private fun create(context: Context): SharedPreferences? = try {
        open(context)
    } catch (e: Exception) {
        ErrorLog.record("secure.open", e)
        try {
            context.deleteSharedPreferences(FILE)
            open(context)
        } catch (e2: Exception) {
            ErrorLog.record("secure.reopen", e2, "Almacenamiento cifrado no disponible; se usará memoria")
            null
        }
    }

    private fun open(context: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            FILE,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    object Keys {
        const val TMDB = "tmdb_key"
        const val TORBOX = "torbox_key"
        const val RD_ACCESS = "rd_access"
        const val RD_REFRESH = "rd_refresh"
        const val RD_CLIENT_ID = "rd_client_id"
        const val RD_CLIENT_SECRET = "rd_client_secret"
        const val RD_EXPIRES_AT = "rd_expires_at"
        const val RD_MODE = "rd_mode"
        const val OMDB = "omdb_key"
        const val RPDB = "rpdb_key"
        const val CUSTOM_ADDONS = "custom_addons"
        fun historyUrl(historyKey: String) = "hist_url_$historyKey"
        fun xtream(playlistId: Long) = "xtream_pw_$playlistId"
    }

    private companion object {
        const val FILE = "caribbeanpr_secure"
    }
}
