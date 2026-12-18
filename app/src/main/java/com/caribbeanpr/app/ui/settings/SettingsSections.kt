package com.caribbeanpr.app.ui.settings

import android.app.UiModeManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.caribbeanpr.app.BuildConfig
import com.caribbeanpr.app.ui.AccentButton
import com.caribbeanpr.app.ui.Field
import com.caribbeanpr.app.ui.LocalContainer
import com.caribbeanpr.app.ui.LocalNavigator
import com.caribbeanpr.app.ui.ScreenHeader
import com.caribbeanpr.app.ui.SectionTitle
import com.caribbeanpr.app.ui.SettingRow
import com.caribbeanpr.app.ui.SoftButton
import com.caribbeanpr.app.ui.SwitchRow
import com.caribbeanpr.app.ui.formatDate
import com.caribbeanpr.app.ui.formatSize
import com.caribbeanpr.app.ui.toast
import com.caribbeanpr.core.Core
import com.caribbeanpr.core.ErrorLog
import com.caribbeanpr.core.Outcome
import com.caribbeanpr.core.data.PlaylistEntity
import com.caribbeanpr.core.data.PlaylistType
import com.caribbeanpr.core.label
import com.caribbeanpr.core.onErr
import com.caribbeanpr.core.onOk
import com.caribbeanpr.core.settings.AppSettings
import com.caribbeanpr.core.settings.SettingsKeys
import com.caribbeanpr.iptv.IptvScheduler
import com.caribbeanpr.realdebrid.RdDeviceCode
import kotlinx.coroutines.launch

@Composable
fun SettingsSectionScreen(section: String) {
    val nav = LocalNavigator.current
    val title = when (section) {
        "general" -> "General"
        "player" -> "Reproductor"
        "accounts" -> "Cuentas"
        "lists" -> "Listas"
        "system" -> "Sistema"
        else -> "Ajustes"
    }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title, onBack = { nav.back() })
        when (section) {
            "general" -> GeneralSection()
            "player" -> PlayerSection()
            "accounts" -> AccountsSection()
            "lists" -> ListsSection()
            "system" -> SystemSection()
        }
    }
}

@Composable
private fun ScrollBody(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
private fun CycleRow(title: String, subtitle: String?, options: List<Pair<String, String>>, current: String, onSelect: (String) -> Unit) {
    val index = options.indexOfFirst { it.first == current }.coerceAtLeast(0)
    SettingRow(title, value = options[index].second, subtitle = subtitle) {
        onSelect(options[(index + 1) % options.size].first)
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        content()
    }
}

@Composable
private fun settingsState(): AppSettings {
    val s by Core.settings.flow.collectAsStateWithLifecycle(AppSettings())
    return s
}

// ---------------- GENERAL ----------------

@Composable
private fun GeneralSection() {
    val container = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = settingsState()
    var cacheSize by remember { mutableStateOf<Long?>(null) }
    var refreshCache by remember { mutableIntStateOf(0) }
    LaunchedEffect(refreshCache) { cacheSize = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dirSize(context.cacheDir) } }

    ScrollBody {
        CycleRow(
            "Tema", "Fondo negro con azul eléctrico y violeta, o tema claro",
            listOf("dark" to "Oscuro", "light" to "Claro", "system" to "Según el sistema"), s.theme,
        ) { scope.launch { Core.settings.set(SettingsKeys.THEME, it) } }
        CycleRow(
            "Idioma", "Idioma de sinopsis, títulos y fichas de TMDB",
            listOf("es-MX" to "Español (Latinoamérica)", "es-ES" to "Español (España)", "en-US" to "English"), s.contentLanguage,
        ) {
            scope.launch {
                Core.settings.set(SettingsKeys.CONTENT_LANGUAGE, it)
                container.tmdb.clearCache()
            }
        }
        CycleRow(
            "Pantalla de inicio", "Qué se abre al iniciar CaribbeanPR",
            listOf("home" to "Inicio", "live" to "TV en directo", "movies" to "Películas", "series" to "Series", "last" to "Último canal visto"), s.startScreen,
        ) { scope.launch { Core.settings.set(SettingsKeys.START_SCREEN, it) } }
        SwitchRow(
            "Inicio automático", "Abrir CaribbeanPR al encender el equipo (algunos equipos pueden bloquearlo)", s.autoStart,
        ) { scope.launch { Core.settings.set(SettingsKeys.AUTO_START, it) } }
        CycleRow(
            "Actualización automática", "Listas IPTV y guía EPG en segundo plano",
            listOf("0" to "Desactivada", "6" to "Cada 6 h", "12" to "Cada 12 h", "24" to "Cada 24 h"), s.autoUpdateHours.toString(),
        ) { value ->
            scope.launch {
                val hours = value.toInt()
                Core.settings.set(SettingsKeys.AUTO_UPDATE_HOURS, hours)
                IptvScheduler.schedule(context, hours)
            }
        }
        SectionTitle("Caché", Modifier.padding(start = 0.dp))
        SettingRow("Espacio usado", value = cacheSize?.let { formatSize(it) } ?: "…", subtitle = "Imágenes, respuestas de red y descargas temporales") {}
        AccentButton("Limpiar caché", icon = Icons.Filled.Delete, onClick = {
            scope.launch {
                context.toast(clearCaches(context, container))
                refreshCache++
            }
        })
    }
}

// ---------------- REPRODUCTOR ----------------

@Composable
private fun PlayerSection() {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val s = settingsState()
    var userAgent by remember(s.userAgent) { mutableStateOf(s.userAgent) }
    val languages = listOf("es" to "Español", "en" to "Inglés", "pt" to "Portugués", "fr" to "Francés", "" to "Original")

    ScrollBody {
        SettingRow("Motor de reproducción", value = "ExoPlayer · Media3", subtitle = "HLS, MPEG-DASH, MP4 y TS") {}
        SwitchRow(
            "Decodificación de respaldo", "Si el decodificador por hardware falla, probar otro disponible", s.decoderFallback,
        ) { scope.launch { Core.settings.set(SettingsKeys.DECODER_FALLBACK, it) } }
        CycleRow(
            "Calidad máxima", "Limita la resolución para ahorrar datos o evitar cortes",
            listOf("auto" to "Automática", "1080" to "1080p", "720" to "720p", "480" to "480p"), s.maxQuality,
        ) { scope.launch { Core.settings.set(SettingsKeys.MAX_QUALITY, it) } }
        CycleRow(
            "Velocidad predeterminada", "Para películas y series (en directo siempre es normal)",
            listOf("0.75" to "0.75x", "1.0" to "Normal", "1.25" to "1.25x", "1.5" to "1.5x", "2.0" to "2x"), s.speed.toString(),
        ) { scope.launch { Core.settings.set(SettingsKeys.SPEED, it.toFloat()) } }
        CycleRow("Idioma de audio preferido", null, languages, s.audioLanguage) {
            scope.launch { Core.settings.set(SettingsKeys.AUDIO_LANGUAGE, it) }
        }
        SwitchRow("Subtítulos", "Activar subtítulos automáticamente si existen", s.subtitlesEnabled) {
            scope.launch { Core.settings.set(SettingsKeys.SUBTITLES_ENABLED, it) }
        }
        CycleRow("Idioma de subtítulos", null, languages, s.subtitleLanguage) {
            scope.launch { Core.settings.set(SettingsKeys.SUBTITLE_LANGUAGE, it) }
        }
        SwitchRow("Continuar reproducción", "Retomar películas y series donde las dejaste", s.resumePlayback) {
            scope.launch { Core.settings.set(SettingsKeys.RESUME_PLAYBACK, it) }
        }
        CycleRow(
            "Reconexión automática", "Intentos si se corta la señal",
            listOf("0" to "Desactivada", "3" to "3 intentos", "5" to "5 intentos", "10" to "10 intentos"), s.reconnectAttempts.toString(),
        ) { scope.launch { Core.settings.set(SettingsKeys.RECONNECT_ATTEMPTS, it.toInt()) } }
        SectionTitle("User-Agent", Modifier.padding(start = 0.dp))
        Field(userAgent, { userAgent = it }, "User-Agent para listas y streams", imeAction = ImeAction.Done)
        SoftButton("Guardar User-Agent", icon = Icons.Filled.Check, onClick = {
            scope.launch {
                Core.settings.set(SettingsKeys.USER_AGENT, userAgent.trim().ifEmpty { AppSettings().userAgent })
                context.toast("Guardado")
            }
        })
        Text(
            "En el reproductor: botones Audio, Subtítulos, Velocidad y Aspecto arriba. En el mando, la tecla Menú cambia el aspecto. En móvil, desliza a la izquierda para el brillo y a la derecha para el volumen.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---------------- CUENTAS ----------------

@Composable
private fun AccountsSection() {
    val container = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var tmdbKey by remember { mutableStateOf("") }
    var tmdbStatus by remember { mutableStateOf(if (container.tmdb.hasKey()) "Clave guardada" else "Sin configurar") }
    var torboxKey by remember { mutableStateOf("") }
    var torboxStatus by remember { mutableStateOf(if (container.torbox.hasKey()) "Clave guardada" else "Sin configurar") }
    var rdToken by remember { mutableStateOf("") }
    var rdStatus by remember {
        mutableStateOf(
            when {
                !container.realDebrid.isConnected() -> "Sin conectar"
                container.realDebrid.mode() == "oauth" -> "Conectado con código de dispositivo"
                else -> "Conectado con token privado"
            }
        )
    }
    var deviceCode by remember { mutableStateOf<RdDeviceCode?>(null) }
    var omdbKey by remember { mutableStateOf("") }
    var omdbStatus by remember { mutableStateOf(if (container.ratings.hasOmdb()) "Clave guardada" else "Sin configurar") }
    var rpdbKey by remember { mutableStateOf("") }
    val appSettings = settingsState()

    ScrollBody {
        if (!Core.secure.isPersistent) {
            Text(
                "Aviso: el almacenamiento cifrado de este equipo no está disponible. Las claves se guardarán solo hasta cerrar la app.",
                color = MaterialTheme.colorScheme.error,
            )
        }
        SettingsCard("TMDB") {
            Text("Estado: $tmdbStatus", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Field(tmdbKey, { tmdbKey = it }, "Clave API (v3) o token de lectura (v4)", secret = true, imeAction = ImeAction.Done)
            FlowButtons {
                AccentButton("Guardar y validar", onClick = {
                    if (tmdbKey.isBlank()) context.toast("Escribe tu clave de TMDB") else scope.launch {
                        container.tmdb.saveKey(tmdbKey)
                        tmdbKey = ""
                        tmdbStatus = "Validando…"
                        tmdbStatus = container.tmdb.validate().label { "Conectado" }
                    }
                })
                SoftButton("Comprobar", onClick = { scope.launch { tmdbStatus = container.tmdb.validate().label { "Conectado" } } })
                SoftButton("Desconectar", icon = Icons.Filled.Close, onClick = {
                    container.tmdb.saveKey(null)
                    tmdbStatus = "Sin configurar"
                })
            }
            Hint("Gratis en themoviedb.org › Ajustes › API. TMDB solo aporta información, no contenido.")
        }

        SettingsCard("TorBox") {
            Text("Estado: $torboxStatus", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Field(torboxKey, { torboxKey = it }, "API key de TorBox", secret = true, imeAction = ImeAction.Done)
            FlowButtons {
                AccentButton("Guardar y validar", onClick = {
                    if (torboxKey.isBlank()) context.toast("Escribe tu API key") else scope.launch {
                        container.torbox.saveKey(torboxKey)
                        torboxKey = ""
                        torboxStatus = "Validando…"
                        torboxStatus = container.torbox.account().label { "Conectado: ${it.email ?: ""} · ${it.planName}" }
                    }
                })
                SoftButton("Comprobar", onClick = {
                    scope.launch { torboxStatus = container.torbox.account().label { "Conectado: ${it.email ?: ""} · ${it.planName}" } }
                })
                SoftButton("Desconectar", icon = Icons.Filled.Close, onClick = {
                    container.torbox.saveKey(null)
                    torboxStatus = "Sin configurar"
                })
            }
            Hint("Encuéntrala en torbox.app › Settings › API Key.")
        }

        SettingsCard("Real-Debrid") {
            Text("Estado: $rdStatus", color = MaterialTheme.colorScheme.onSurfaceVariant)
            deviceCode?.let { code ->
                Text("Abre ${code.verificationUrl} en tu móvil o PC e introduce este código:")
                Text(code.userCode, fontSize = 34.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary, fontFamily = FontFamily.Monospace)
                CircularProgressIndicator()
            }
            FlowButtons {
                AccentButton("Iniciar sesión con código", onClick = {
                    if (deviceCode == null) scope.launch {
                        when (val start = container.realDebrid.startDeviceLogin()) {
                            is Outcome.Err -> {
                                rdStatus = "✗ ${start.message}"
                            }
                            is Outcome.Ok -> {
                                deviceCode = start.value
                                rdStatus = "Esperando tu aprobación…"
                                val done = container.realDebrid.completeDeviceLogin(start.value)
                                deviceCode = null
                                rdStatus = if (done is Outcome.Ok) {
                                    container.realDebrid.user().label { "Conectado: ${it.username ?: ""} · ${it.type ?: ""}" }
                                } else {
                                    done.label { "" }
                                }
                            }
                        }
                    }
                })
                SoftButton("Comprobar", onClick = {
                    scope.launch { rdStatus = container.realDebrid.user().label { "Conectado: ${it.username ?: ""} · ${it.type ?: ""}" } }
                })
                SoftButton("Desconectar", icon = Icons.Filled.Close, onClick = {
                    container.realDebrid.disconnect()
                    deviceCode = null
                    rdStatus = "Sin conectar"
                })
            }
            Field(rdToken, { rdToken = it }, "O pega tu token privado de la API", secret = true, imeAction = ImeAction.Done)
            SoftButton("Usar token privado", icon = Icons.Filled.Check, onClick = {
                if (rdToken.isBlank()) context.toast("Pega tu token") else scope.launch {
                    container.realDebrid.savePrivateToken(rdToken)
                    rdToken = ""
                    rdStatus = container.realDebrid.user().label { "Conectado: ${it.username ?: ""} · ${it.type ?: ""}" }
                }
            })
            Hint("El token privado está en real-debrid.com/apitoken. El inicio con código renueva el acceso solo.")
        }

        SettingsCard("Rotten Tomatoes · IMDb · Metacritic (OMDb)") {
            Text("Estado: $omdbStatus", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Field(omdbKey, { omdbKey = it }, "Clave de OMDb", secret = true, imeAction = ImeAction.Done)
            FlowButtons {
                AccentButton("Guardar y validar", onClick = {
                    if (omdbKey.isBlank()) context.toast("Escribe tu clave de OMDb") else scope.launch {
                        container.ratings.saveOmdb(omdbKey)
                        omdbKey = ""
                        omdbStatus = "Validando…"
                        omdbStatus = container.ratings.validateOmdb().label { "Conectado (🍅 ${it.rottenTomatoes ?: "?"}% de prueba)" }
                    }
                })
                SoftButton("Desconectar", icon = Icons.Filled.Close, onClick = {
                    container.ratings.saveOmdb(null)
                    omdbStatus = "Sin configurar"
                })
            }
            Hint("Gratis en omdbapi.com/apikey.aspx. Muestra el Tomatómetro, IMDb y Metacritic en cada ficha.")
        }

        SettingsCard("RPDB · pósters con calificaciones") {
            SwitchRow("Usar pósters de RPDB", "Carátulas con las notas impresas (IMDb, Rotten Tomatoes…)", appSettings.rpdbEnabled) {
                scope.launch { Core.settings.set(SettingsKeys.RPDB_ENABLED, it) }
            }
            Text(
                if (container.ratings.hasOwnRpdbKey()) "Usando tu clave de RPDB" else "Usando la clave gratuita de RPDB",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Field(rpdbKey, { rpdbKey = it }, "Tu clave de RPDB (opcional)", secret = true, imeAction = ImeAction.Done)
            FlowButtons {
                SoftButton("Guardar clave", icon = Icons.Filled.Check, onClick = {
                    container.ratings.saveRpdb(rpdbKey.ifBlank { null })
                    rpdbKey = ""
                    context.toast("Guardado. Reinicia la app para aplicar la clave.")
                })
                SoftButton("Usar clave gratuita", onClick = {
                    container.ratings.saveRpdb(null)
                    context.toast("Usando la clave gratuita")
                })
            }
            Hint("Si un póster no está en RPDB se muestra el de TMDB.")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowButtons(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// ---------------- LISTAS ----------------

private sealed interface ListDialog {
    data object AddM3u : ListDialog
    data object AddXtream : ListDialog
    data class Edit(val playlist: PlaylistEntity) : ListDialog
    data class Delete(val playlist: PlaylistEntity) : ListDialog
}

@Composable
private fun ListsSection() {
    val container = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val playlists by container.iptv.playlists.collectAsStateWithLifecycle(emptyList())
    var dialog by remember { mutableStateOf<ListDialog?>(null) }
    var working by remember { mutableStateOf<String?>(null) }

    fun work(label: String, block: suspend () -> Unit) {
        if (working != null) return
        scope.launch {
            working = label
            try {
                block()
            } finally {
                working = null
            }
        }
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
            }
            val name = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')?.ifBlank { null } ?: "Lista importada"
            work("Importando $name…") {
                container.iptv.addM3u(name, uri.toString(), null)
                    .onOk { context.toast("Lista importada: $it elementos") }
                    .onErr { context.toast(it) }
            }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            FlowButtons {
                AccentButton("Añadir M3U (URL)", icon = Icons.Filled.Add, onClick = { dialog = ListDialog.AddM3u })
                AccentButton("Añadir Xtream Codes", icon = Icons.Filled.Add, onClick = { dialog = ListDialog.AddXtream })
                SoftButton("Importar archivo M3U", icon = Icons.Filled.Share, onClick = {
                    try {
                        importer.launch(arrayOf("*/*"))
                    } catch (_: ActivityNotFoundException) {
                        context.toast("Este equipo no tiene selector de archivos. Usa una URL.")
                    }
                })
                SoftButton("Actualizar todas", icon = Icons.Filled.Refresh, onClick = {
                    work("Actualizando listas…") {
                        val results = container.iptv.refreshAll()
                        context.toast(results.joinToString("\n") { (n, r) -> "$n: " + r.label { c -> "$c elementos" } }.ifEmpty { "No hay listas" })
                    }
                })
                SoftButton("Actualizar EPG", icon = Icons.Filled.DateRange, onClick = {
                    work("Descargando guía…") { context.toast("Guía EPG: " + container.iptv.refreshEpg().label { "$it programas" }) }
                })
            }
        }
        working?.let { label ->
            item {
                androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    CircularProgressIndicator()
                    Text("  $label")
                }
            }
        }
        if (playlists.isEmpty()) {
            item { Hint("Aún no tienes listas. Añade la URL M3U que te dio tu proveedor o tus datos de Xtream Codes.") }
        }
        items(playlists, key = { it.id }) { p ->
            SettingsCard(p.name) {
                Text(
                    (if (p.type == PlaylistType.XTREAM) "Xtream Codes · ${p.username ?: ""}" else "M3U") +
                        " · ${p.channelCount} elementos · actualizada ${formatDate(p.lastUpdated)}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    if (p.epgUrl != null || p.type == PlaylistType.XTREAM) "Guía EPG configurada" else "Sin guía EPG",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                p.lastError?.let { Text("Último error: $it", color = MaterialTheme.colorScheme.error) }
                FlowButtons {
                    SoftButton("Actualizar", icon = Icons.Filled.Refresh, onClick = {
                        work("Actualizando ${p.name}…") {
                            container.iptv.refresh(p.id).onOk { context.toast("${p.name}: $it elementos") }.onErr { context.toast(it) }
                        }
                    })
                    SoftButton("Editar", icon = Icons.Filled.Edit, onClick = { dialog = ListDialog.Edit(p) })
                    SoftButton("Eliminar", icon = Icons.Filled.Delete, onClick = { dialog = ListDialog.Delete(p) })
                }
            }
        }
    }

    when (val d = dialog) {
        ListDialog.AddM3u -> PlaylistDialog(
            title = "Añadir lista M3U",
            initial = null,
            isXtream = false,
            onDismiss = { dialog = null },
        ) { form ->
            dialog = null
            work("Cargando ${form.name.ifBlank { "lista" }}…") {
                container.iptv.addM3u(form.name, form.url, form.epg).onOk { context.toast("Lista añadida: $it elementos") }.onErr { context.toast(it) }
            }
        }
        ListDialog.AddXtream -> PlaylistDialog(
            title = "Añadir Xtream Codes",
            initial = null,
            isXtream = true,
            onDismiss = { dialog = null },
        ) { form ->
            dialog = null
            work("Conectando con ${form.url}…") {
                container.iptv.addXtream(form.name, form.url, form.username, form.password, form.epg)
                    .onOk { context.toast("Cuenta añadida: $it elementos") }
                    .onErr { context.toast(it) }
            }
        }
        is ListDialog.Edit -> PlaylistDialog(
            title = "Editar ${d.playlist.name}",
            initial = d.playlist,
            isXtream = d.playlist.type == PlaylistType.XTREAM,
            onDismiss = { dialog = null },
        ) { form ->
            dialog = null
            work("Guardando…") {
                val updated = d.playlist.copy(
                    name = form.name.ifBlank { d.playlist.name },
                    url = form.url.trim(),
                    username = if (d.playlist.type == PlaylistType.XTREAM) form.username.trim() else null,
                    epgUrl = form.epg?.trim()?.ifEmpty { null },
                    autoUpdate = form.autoUpdate,
                )
                container.iptv.update(updated, form.password.ifBlank { null })
                    .onOk { context.toast("Guardado. Pulsa Actualizar para recargar.") }
                    .onErr { context.toast(it) }
            }
        }
        is ListDialog.Delete -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Eliminar lista") },
            text = { Text("¿Eliminar “${d.playlist.name}” y todos sus canales? Los favoritos de esta lista se perderán.") },
            confirmButton = {
                TextButton(onClick = {
                    dialog = null
                    work("Eliminando…") { container.iptv.delete(d.playlist.id).onErr { context.toast(it) } }
                }) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancelar") } },
        )
        null -> Unit
    }
}

private data class PlaylistForm(
    val name: String,
    val url: String,
    val username: String,
    val password: String,
    val epg: String?,
    val autoUpdate: Boolean,
)

@Composable
private fun PlaylistDialog(
    title: String,
    initial: PlaylistEntity?,
    isXtream: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (PlaylistForm) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var url by remember { mutableStateOf(initial?.url ?: "") }
    var username by remember { mutableStateOf(initial?.username ?: "") }
    var password by remember { mutableStateOf("") }
    var epg by remember { mutableStateOf(initial?.epgUrl ?: "") }
    var autoUpdate by remember { mutableStateOf(initial?.autoUpdate ?: true) }
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Field(name, { name = it }, "Nombre")
                Field(url, { url = it }, if (isXtream) "Servidor (http://dominio:puerto)" else "URL de la lista M3U", keyboardType = KeyboardType.Uri)
                if (isXtream) {
                    Field(username, { username = it }, "Usuario")
                    Field(password, { password = it }, if (initial == null) "Contraseña" else "Nueva contraseña (opcional)", secret = true)
                }
                Field(epg, { epg = it }, if (isXtream) "URL EPG (opcional, se usa la del servidor)" else "URL de guía EPG XMLTV (opcional)", keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done)
                if (initial != null) {
                    SwitchRow("Actualización automática", "Incluir en la actualización programada", autoUpdate) { autoUpdate = it }
                }
                Hint("Las contraseñas se guardan cifradas en el equipo.")
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    url.isBlank() -> context.toast("Escribe la URL")
                    isXtream && username.isBlank() -> context.toast("Escribe el usuario")
                    isXtream && initial == null && password.isBlank() -> context.toast("Escribe la contraseña")
                    else -> onConfirm(PlaylistForm(name, url, username, password, epg.ifBlank { null }, autoUpdate))
                }
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

// ---------------- SISTEMA ----------------

@Composable
private fun SystemSection() {
    val container = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var stats by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var logs by remember { mutableStateOf(ErrorLog.entries().asReversed()) }
    var showUpdate by remember { mutableStateOf(false) }
    var checks by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var checking by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val db = Core.db
        stats = listOf(
            "Listas" to db.playlistDao().count().toString(),
            "Canales, películas y series" to db.channelDao().count().toString(),
            "Programas en la guía EPG" to db.epgDao().count().toString(),
            "Elementos en el historial" to db.historyDao().count().toString(),
            "Almacenamiento cifrado" to if (Core.secure.isPersistent) "Activo" else "No disponible (solo memoria)",
            "Modo TV" to if (isTv(context)) "Sí" else "No",
        )
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            SettingsCard("Versión instalada") {
                Text("CaribbeanPR ${BuildConfig.VERSION_NAME} (código ${BuildConfig.VERSION_CODE})")
                FlowButtons {
                    AccentButton("Buscar actualizaciones", icon = Icons.Filled.Refresh, onClick = { showUpdate = true })
                }
            }
        }
        item {
            SettingsCard("Información de compilación") {
                Text("Tipo: ${BuildConfig.BUILD_TYPE} · Paquete: ${BuildConfig.APPLICATION_ID}")
                Text("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                Text("Equipo: ${Build.MANUFACTURER} ${Build.MODEL}")
                Text("Repositorio: ${container.updater.repositoryUrl}")
            }
        }
        item {
            SettingsCard("Diagnóstico") {
                stats.forEach { (k, v) -> Text("$k: $v") }
                FlowButtons {
                    SoftButton(if (checking) "Comprobando…" else "Comprobar conexiones", onClick = {
                        if (!checking) scope.launch {
                            checking = true
                            checks = checkConnections(container)
                            checking = false
                        }
                    })
                }
            }
        }
        item {
            SettingsCard("Registro de errores") {
                Text(
                    if (logs.isEmpty()) "Sin errores registrados." else "${logs.size} entradas (las claves y contraseñas se ocultan).",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowButtons {
                    SoftButton("Recargar", icon = Icons.Filled.Refresh, onClick = { logs = ErrorLog.entries().asReversed() })
                    SoftButton("Borrar registro", icon = Icons.Filled.Delete, onClick = {
                        ErrorLog.clear()
                        logs = emptyList()
                    })
                }
            }
        }
        items(logs.take(150)) { line ->
            Text(line, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item { Spacer(Modifier.height(20.dp)) }
    }

    if (showUpdate) UpdateDialog(onClose = { showUpdate = false })
    checks?.let { ConnectionsDialog(it, onClose = { checks = null }) }
}

private fun isTv(context: Context): Boolean {
    val ui = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    return ui?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
}
