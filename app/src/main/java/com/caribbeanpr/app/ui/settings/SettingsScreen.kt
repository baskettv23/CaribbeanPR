package com.caribbeanpr.app.ui.settings

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import com.caribbeanpr.app.AppContainer
import com.caribbeanpr.app.BuildConfig
import com.caribbeanpr.app.ui.AccentBrush
import com.caribbeanpr.app.ui.AccentButton
import com.caribbeanpr.app.ui.LocalContainer
import com.caribbeanpr.app.ui.LocalNavigator
import com.caribbeanpr.app.ui.Route
import com.caribbeanpr.app.ui.ScreenHeader
import com.caribbeanpr.app.ui.SectionTitle
import com.caribbeanpr.app.ui.SettingRow
import com.caribbeanpr.app.ui.SoftButton
import com.caribbeanpr.app.ui.formatSize
import com.caribbeanpr.core.Core
import com.caribbeanpr.core.UserFacingException
import com.caribbeanpr.core.label
import com.caribbeanpr.core.outcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun SettingsScreen() {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showUpdate by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    var checks by remember { mutableStateOf<List<Pair<String, String>>?>(null) }

    fun run(label: String, block: suspend () -> String) {
        if (busy != null) return
        scope.launch {
            busy = label
            result = null
            result = try {
                block()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                "Error: ${e.message}"
            } finally {
                busy = null
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 40.dp),
    ) {
        ScreenHeader("Ajustes")

        // Botón principal God Mode
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surface)
                .padding(20.dp),
        ) {
            Text("CaribbeanPR ${BuildConfig.VERSION_NAME}", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(
                "Las versiones nuevas se publican en ${container.updater.repositoryUrl}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            AccentButton("ACTUALIZAR APLICACIÓN", onClick = { showUpdate = true }, icon = Icons.Filled.Refresh, modifier = Modifier.fillMaxWidth())
        }

        SectionTitle("Acciones rápidas")
        FlowRow(
            Modifier.padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SoftButton("Actualizar listas IPTV", icon = Icons.Filled.Refresh, onClick = {
                run("Actualizando listas…") {
                    val results = container.iptv.refreshAll()
                    if (results.isEmpty()) "No tienes listas todavía."
                    else results.joinToString("\n") { (name, r) -> "$name: " + r.label { n -> "$n elementos" } }
                }
            })
            SoftButton("Actualizar EPG", icon = Icons.Filled.DateRange, onClick = {
                run("Descargando guía EPG…") { "Guía EPG: " + container.iptv.refreshEpg().label { n -> "$n programas cargados" } }
            })
            SoftButton("Actualizar metadatos TMDB", icon = Icons.Filled.Star, onClick = {
                run("Renovando TMDB…") {
                    container.tmdb.clearCache()
                    if (!container.tmdb.hasKey()) "TMDB no está configurado."
                    else "TMDB: " + container.tmdb.validate().label { "caché renovada, los datos se volverán a descargar" }
                }
            })
            SoftButton("Limpiar caché", icon = Icons.Filled.Delete, onClick = {
                run("Limpiando caché…") { clearCaches(context, container) }
            })
            SoftButton("Comprobar conexiones", icon = Icons.Filled.CheckCircle, onClick = {
                run("Comprobando conexiones…") {
                    checks = checkConnections(container)
                    "Comprobación terminada."
                }
            })
        }
        busy?.let {
            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.height(22.dp).width(22.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text(it)
            }
        }
        result?.let {
            Text(
                it,
                modifier = Modifier
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(14.dp),
            )
        }

        SectionTitle("Configuración")
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingRow("General", subtitle = "Idioma, tema, inicio, actualización automática y caché") { nav.push(Route.SettingsSection("general")) }
            SettingRow("Reproductor", subtitle = "ExoPlayer, decodificación, subtítulos, audio, velocidad y calidad") { nav.push(Route.SettingsSection("player")) }
            SettingRow("Cuentas", subtitle = "TMDB, TorBox y Real-Debrid") { nav.push(Route.SettingsSection("accounts")) }
            SettingRow("Listas", subtitle = "M3U, Xtream Codes y guía EPG") { nav.push(Route.SettingsSection("lists")) }
            SettingRow("Sistema", subtitle = "Versión, compilación, diagnóstico y registro de errores") { nav.push(Route.SettingsSection("system")) }
        }
        Spacer(Modifier.height(20.dp))
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .fillMaxWidth()
                .height(3.dp)
                .background(AccentBrush),
        ) {}
        Text(
            "CaribbeanPR solo reproduce las fuentes y cuentas que tú configuras.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(20.dp),
        )
    }

    if (showUpdate) UpdateDialog(onClose = { showUpdate = false })
    checks?.let { list ->
        ConnectionsDialog(list, onClose = { checks = null })
    }
}

@Composable
fun ConnectionsDialog(list: List<Pair<String, String>>, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Estado de conexiones") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                list.forEach { (name, status) ->
                    Column {
                        Text(name, fontWeight = FontWeight.SemiBold)
                        Text(
                            status,
                            color = if (status.startsWith("✓")) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Cerrar") } },
    )
}

suspend fun checkConnections(container: AppContainer): List<Pair<String, String>> {
    val out = mutableListOf<Pair<String, String>>()
    val internet = outcome("check.internet") {
        withContext(Dispatchers.IO) {
            Core.http.newCall(Request.Builder().url("https://api.github.com/zen").build()).execute().use {
                if (!it.isSuccessful) throw UserFacingException("HTTP ${it.code}")
            }
        }
    }
    out += "Internet y GitHub" to internet.label { "Conectado" }
    out += "TMDB" to if (container.tmdb.hasKey()) container.tmdb.validate().label { "Clave válida" } else "Sin configurar"
    out += "TorBox" to if (container.torbox.hasKey()) container.torbox.account().label { "Conectado (${it.planName})" } else "Sin configurar"
    out += "Real-Debrid" to if (container.realDebrid.isConnected()) container.realDebrid.user().label { "Conectado (${it.type ?: "cuenta"})" } else "Sin configurar"
    Core.db.playlistDao().getAll().forEach { p ->
        out += "Lista: ${p.name}" to container.iptv.check(p).label { it }
    }
    return out
}

@OptIn(ExperimentalCoilApi::class)
suspend fun clearCaches(context: Context, container: AppContainer): String = withContext(Dispatchers.IO) {
    val before = dirSize(context.cacheDir)
    context.imageLoader.memoryCache?.clear()
    context.imageLoader.diskCache?.clear()
    try {
        Core.http.cache?.evictAll()
    } catch (_: Exception) {
    }
    container.tmdb.clearCache()
    container.updater.clearDownloads()
    val after = dirSize(context.cacheDir)
    "Caché limpiada: ${formatSize((before - after).coerceAtLeast(0))} liberados."
}

fun dirSize(dir: File): Long = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
