package com.caribbeanpr.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.caribbeanpr.app.ui.AppRoot
import com.caribbeanpr.app.ui.CaribbeanTheme
import com.caribbeanpr.app.ui.LocalContainer
import com.caribbeanpr.app.ui.LocalRpdb
import com.caribbeanpr.app.ui.RpdbConfig
import com.caribbeanpr.app.ui.Route
import com.caribbeanpr.core.Core
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as CaribbeanApp).container
        val initial = runBlocking { Core.settings.current() }
        val start = when (initial.startScreen) {
            "live", "last" -> Route.Live
            "movies" -> Route.Movies
            "series" -> Route.Series
            else -> Route.Home
        }
        setContent {
            val settings by Core.settings.flow.collectAsStateWithLifecycle(initialValue = initial)
            CaribbeanTheme(settings.theme) {
                val rpdb = if (settings.rpdbEnabled) RpdbConfig(container.ratings.rpdbKey()) else null
                CompositionLocalProvider(LocalContainer provides container, LocalRpdb provides rpdb) {
                    AppRoot(start)
                }
            }
        }
        if (savedInstanceState == null && initial.startScreen == "last" && initial.lastChannelId > 0) {
            lifecycleScope.launch {
                Core.db.channelDao().get(initial.lastChannelId)?.let { container.playback.playChannel(it) }
            }
        }
    }
}
