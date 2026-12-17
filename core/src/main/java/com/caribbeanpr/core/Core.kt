package com.caribbeanpr.core

import android.content.Context
import com.caribbeanpr.core.data.AppDatabase
import com.caribbeanpr.core.security.SecureStore
import com.caribbeanpr.core.settings.SettingsRepository
import okhttp3.OkHttpClient

/**
 * Punto único de acceso a los servicios compartidos (base de datos, ajustes,
 * almacenamiento cifrado y cliente HTTP). Se inicializa en Application.onCreate.
 */
object Core {
    private lateinit var context: Context

    val isInitialized: Boolean get() = this::context.isInitialized
    val appContext: Context get() = context

    fun init(appContext: Context) {
        if (!isInitialized) {
            context = appContext.applicationContext
            ErrorLog.init(context)
        }
    }

    val db: AppDatabase by lazy { AppDatabase.build(context) }
    val settings: SettingsRepository by lazy { SettingsRepository(context) }
    val secure: SecureStore by lazy { SecureStore(context) }
    val http: OkHttpClient by lazy { Network.client(context) }
}
