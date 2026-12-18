package com.caribbeanpr.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.caribbeanpr.core.Core
import com.caribbeanpr.addons.AddonRepository
import com.caribbeanpr.core.ErrorLog
import com.caribbeanpr.iptv.IptvRepository
import com.caribbeanpr.iptv.IptvScheduler
import com.caribbeanpr.realdebrid.RealDebridRepository
import com.caribbeanpr.tmdb.RatingsRepository
import com.caribbeanpr.tmdb.TmdbRepository
import com.caribbeanpr.torbox.TorBoxRepository
import com.caribbeanpr.updater.UpdateManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CaribbeanApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        Core.init(this)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            ErrorLog.record("crash", error, "Cierre inesperado en ${thread.name}")
            previous?.uncaughtException(thread, error)
        }
        // Al cerrar el reproductor se detiene el torrent y se borra lo descargado.
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityDestroyed(activity: android.app.Activity) {
                if (activity is com.caribbeanpr.player.PlayerActivity && com.caribbeanpr.torrent.TorrentEngine.isActive) {
                    appScope.launch { com.caribbeanpr.torrent.TorrentEngine.stop() }
                }
            }
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) = Unit
            override fun onActivityStarted(activity: android.app.Activity) = Unit
            override fun onActivityResumed(activity: android.app.Activity) = Unit
            override fun onActivityPaused(activity: android.app.Activity) = Unit
            override fun onActivityStopped(activity: android.app.Activity) = Unit
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) = Unit
        })
        appScope.launch {
            IptvScheduler.schedule(this@CaribbeanApp, Core.settings.current().autoUpdateHours)
        }
    }
}

/** Contenedor de dependencias (inyección manual): un repositorio por módulo. */
class AppContainer(app: Application) {
    val iptv: IptvRepository by lazy { IptvRepository(app, Core.db, Core.http, Core.secure, Core.settings) }
    val tmdb: TmdbRepository by lazy { TmdbRepository(Core.secure, Core.settings, Core.http) }
    val torbox: TorBoxRepository by lazy { TorBoxRepository(Core.secure, Core.http) }
    val realDebrid: RealDebridRepository by lazy { RealDebridRepository(Core.secure, Core.http) }
    val updater: UpdateManager by lazy { UpdateManager(app, Core.http, BuildConfig.GITHUB_REPO, BuildConfig.VERSION_NAME) }
    val addons: AddonRepository by lazy { AddonRepository(Core.secure, Core.settings, Core.http) }
    val ratings: RatingsRepository by lazy { RatingsRepository(Core.secure, Core.http) }
    val playback: Playback by lazy { Playback(app, this) }
}

/** Abre la app al encender el equipo si el usuario lo activó en Ajustes. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        val app = context.applicationContext as CaribbeanApp
        app.appScope.launch {
            try {
                if (Core.settings.current().autoStart) {
                    context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            } catch (e: Exception) {
                ErrorLog.record("boot", e, "Android no permitió abrir la app al inicio")
            } finally {
                pending.finish()
            }
        }
    }
}
