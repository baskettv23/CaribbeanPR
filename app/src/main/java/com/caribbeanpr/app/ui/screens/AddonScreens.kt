package com.caribbeanpr.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.caribbeanpr.addons.AddonId
import com.caribbeanpr.addons.AddonResult
import com.caribbeanpr.addons.ConfiguredAddon
import com.caribbeanpr.addons.DebridMode
import com.caribbeanpr.addons.ParsedStream
import com.caribbeanpr.app.ui.AccentButton
import com.caribbeanpr.app.ui.ChoiceChip
import com.caribbeanpr.app.ui.ColorBadge
import com.caribbeanpr.app.ui.Field
import com.caribbeanpr.app.ui.Load
import com.caribbeanpr.app.ui.LoadingBox
import com.caribbeanpr.app.ui.LocalContainer
import com.caribbeanpr.app.ui.LocalNavigator
import com.caribbeanpr.app.ui.MessageBox
import com.caribbeanpr.app.ui.PosterCard
import com.caribbeanpr.app.ui.Route
import com.caribbeanpr.app.ui.ScreenHeader
import com.caribbeanpr.app.ui.SectionTitle
import com.caribbeanpr.app.ui.SettingRow
import com.caribbeanpr.app.ui.SoftButton
import com.caribbeanpr.app.ui.focusGlow
import com.caribbeanpr.app.ui.posterUrls
import com.caribbeanpr.app.ui.toLoad
import com.caribbeanpr.app.ui.toast
import com.caribbeanpr.core.Core
import com.caribbeanpr.core.label
import com.caribbeanpr.core.onErr
import com.caribbeanpr.core.onOk
import com.caribbeanpr.core.settings.AppSettings
import com.caribbeanpr.core.settings.SettingsKeys
import com.caribbeanpr.tmdb.TmdbCatalog
import com.caribbeanpr.tmdb.TmdbItem
import kotlinx.coroutines.launch

// ======================= ÁREA DE ADDONS =======================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddonsScreen() {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by Core.settings.flow.collectAsStateWithLifecycle(AppSettings())
    var refresh by remember { mutableIntStateOf(0) }
    val presets = remember(refresh) { container.addons.presets() }
    val customs = remember(refresh) { container.addons.customAddons() }
    val tests = remember { mutableStateMapOf<String, String>() }
    var newUrl by remember { mutableStateOf("") }
    val hasTorBox = remember(refresh) { container.torbox.hasKey() }
    val hasRd = remember(refresh) { container.realDebrid.isConnected() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
        item {
            ScreenHeader("Addons") {
                SoftButton("Actualizar", icon = Icons.Filled.Refresh, onClick = { refresh++ })
            }
            Text(
                "Torrentio, Comet y Magnetar ya vienen configurados en español latino: primero Latino 🇲🇽 y luego Español 🇪🇸. " +
                    "Cada uno funciona con TorBox, con Real-Debrid o solo con torrents. Las fuentes aparecen al pulsar «Ver fuentes» en la ficha de una película o en un episodio.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(Modifier.height(12.dp))
            FlowRow(
                Modifier.padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ColorBadge(if (hasTorBox) "TorBox conectado" else "TorBox sin clave", if (hasTorBox) DebridMode.TORBOX.color else 0xFF616161)
                ColorBadge(if (hasRd) "Real-Debrid conectado" else "Real-Debrid sin conectar", if (hasRd) DebridMode.REALDEBRID.color else 0xFF616161)
                if (!hasTorBox || !hasRd) {
                    Text(
                        "Conectar cuentas ›",
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .focusGlow(RoundedCornerShape(8.dp))
                            .clickable { nav.push(Route.SettingsSection("accounts")) }
                            .padding(4.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Column(Modifier.padding(horizontal = 20.dp)) {
                val sizes = listOf(0 to "Sin límite", 10 to "10 GB", 20 to "20 GB", 40 to "40 GB")
                val index = sizes.indexOfFirst { it.first == settings.maxStreamSizeGb }.coerceAtLeast(0)
                SettingRow("Tamaño máximo por fuente", value = sizes[index].second, subtitle = "Oculta archivos más grandes") {
                    scope.launch { Core.settings.set(SettingsKeys.MAX_STREAM_SIZE_GB, sizes[(index + 1) % sizes.size].first) }
                }
            }
        }
        AddonId.values().forEach { addon ->
            item(key = addon.name) {
                SectionTitle(addon.label)
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.filter { it.addon == addon }.forEach { p ->
                        AddonRow(
                            addon = p,
                            masked = container.addons.maskedUrl(p),
                            enabled = p.id !in settings.disabledAddons,
                            testResult = tests[p.id],
                            onToggle = { on -> scope.launch { container.addons.setEnabled(p.id, on) } },
                            onTest = {
                                tests[p.id] = "Probando…"
                                scope.launch { tests[p.id] = container.addons.test(p).label { "${it.name} ${it.version} responde" } }
                            },
                        )
                    }
                }
            }
        }
        item(key = "custom") {
            SectionTitle("Addons propios")
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(newUrl, { newUrl = it }, "URL del manifest (https://…/manifest.json)", keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done)
                AccentButton("Añadir addon", icon = Icons.Filled.Add, onClick = {
                    scope.launch {
                        container.addons.addCustom(newUrl)
                            .onOk { context.toast("Añadido: ${it.name}"); newUrl = ""; refresh++ }
                            .onErr { context.toast(it) }
                    }
                })
                customs.forEach { c ->
                    AddonRow(
                        addon = c,
                        masked = c.manifestUrl,
                        enabled = c.id !in settings.disabledAddons,
                        testResult = tests[c.id],
                        onToggle = { on -> scope.launch { container.addons.setEnabled(c.id, on) } },
                        onTest = {
                            tests[c.id] = "Probando…"
                            scope.launch { tests[c.id] = container.addons.test(c).label { "${it.name} ${it.version} responde" } }
                        },
                        onRemove = {
                            container.addons.removeCustom(c.baseUrl)
                            refresh++
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AddonRow(
    addon: ConfiguredAddon,
    masked: String,
    enabled: Boolean,
    testResult: String?,
    onToggle: (Boolean) -> Unit,
    onTest: () -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .focusGlow(shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .clickable(enabled = addon.ready) { onToggle(!enabled) }
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(Color(addon.color)),
            )
            Spacer(Modifier.width(10.dp))
            addon.mode?.let { ColorBadge(it.tag, it.color) }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(addon.name, fontWeight = FontWeight.SemiBold)
                Text(
                    addon.missing ?: if (enabled) "Activo · latino" else "Desactivado",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (addon.missing != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = enabled && addon.ready, onCheckedChange = null, enabled = addon.ready)
        }
        Text(
            masked,
            style = MaterialTheme.typography.bodySmall,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SoftButton("Probar", icon = Icons.Filled.CheckCircle, onClick = onTest, enabled = addon.ready)
            if (onRemove != null) SoftButton("Quitar", icon = Icons.Filled.Delete, onClick = onRemove)
            testResult?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

// ======================= FUENTES DE UN TÍTULO =======================

private enum class StreamFilter(val label: String) {
    ALL("Todas"), CACHED("⚡ En caché"), LATINO("🇲🇽 Latino"), K4("4K"), FHD("1080p"), P2P("🧲 Solo torrent")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StreamsScreen(route: Route.Streams) {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var imdb by remember(route) { mutableStateOf<Load<String>>(Load.Loading) }
    val results = remember(route) { mutableStateListOf<AddonResult>() }
    var finished by remember(route) { mutableStateOf(false) }
    var filter by remember { mutableStateOf(StreamFilter.ALL) }
    var addonFilter by remember { mutableStateOf<AddonId?>(null) }
    var torrentChoice by remember { mutableStateOf<ParsedStream?>(null) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        // Enciende el motor de torrents de antemano para que encuentre pares antes.
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.caribbeanpr.torrent.TorrentEngine.warmUp() }
    }
    LaunchedEffect(route, attempt) {
        results.clear()
        finished = false
        imdb = Load.Loading
        val outcome = container.tmdb.imdbId(route.type, route.tmdbId)
        imdb = outcome.toLoad()
        val id = (imdb as? Load.Done)?.value ?: return@LaunchedEffect
        val stremioType = if (route.type == "tv") "series" else "movie"
        val streamId = if (route.season != null && route.episode != null) "$id:${route.season}:${route.episode}" else id
        container.addons.streams(stremioType, streamId).collect { results.add(it) }
        finished = true
    }

    val episodeLabel = if (route.season != null && route.episode != null) " · T${route.season} E${route.episode}" else ""
    val historyKey = "addon:${route.type}:${route.tmdbId}" + (if (route.season != null) ":${route.season}:${route.episode}" else "")
    val all = results.flatMap { it.streams }.sortedByDescending { it.score }
    val shown = all.filter { s ->
        when (filter) {
            StreamFilter.ALL -> true
            StreamFilter.CACHED -> s.cached == true
            StreamFilter.LATINO -> "Latino" in s.languages
            StreamFilter.K4 -> s.resolution == "4K"
            StreamFilter.FHD -> s.resolution == "1080p"
            StreamFilter.P2P -> s.isTorrentOnly
        } && (addonFilter == null || s.addon.addon == addonFilter)
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Fuentes: ${route.title}$episodeLabel", onBack = { nav.back() })
        when (val i = imdb) {
            Load.Loading -> {
                LoadingBox()
                return@Column
            }
            is Load.Failed -> {
                MessageBox(i.message, actionLabel = "Reintentar", onAction = { attempt++ })
                return@Column
            }
            is Load.Done -> Unit
        }
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!finished) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
            }
            Text(
                "${all.size} fuentes de ${results.count { it.error == null }} addons" + if (finished) "" else " · buscando…",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(StreamFilter.values().toList()) { f ->
                ChoiceChip(f.label, filter == f, { filter = f })
            }
            items(AddonId.values().toList()) { a ->
                ChoiceChip(a.label, addonFilter == a, { addonFilter = if (addonFilter == a) null else a })
            }
        }
        val errors = results.filter { it.error != null }
        if (errors.isNotEmpty()) {
            Text(
                errors.joinToString("\n") { "✗ ${it.addon.name}: ${it.error}" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }
        if (finished && all.isEmpty()) {
            MessageBox("Ningún addon encontró fuentes para este título.", actionLabel = "Gestionar addons", onAction = { nav.push(Route.Addons) })
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(shown) { s ->
                StreamCard(s) {
                    if (s.url != null) {
                        scope.launch {
                            container.playback.playAddonStream(s, route.title + episodeLabel, route.poster, historyKey).onErr { context.toast(it) }
                        }
                    } else {
                        torrentChoice = s
                    }
                }
            }
        }
    }

    torrentChoice?.let { s -> TorrentDialog(s, route.title + episodeLabel, route.poster, historyKey, onClose = { torrentChoice = null }) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StreamCard(s: ParsedStream, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .focusGlow(shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ColorBadge(s.addon.addon?.label ?: "Addon", s.addon.color)
            Spacer(Modifier.width(10.dp))
            Text(s.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            s.badges.forEach { b -> ColorBadge(b.text, b.color) }
        }
        if (s.details.isNotBlank()) {
            Text(
                s.details,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun TorrentDialog(s: ParsedStream, title: String, poster: String?, historyKey: String, onClose: () -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val magnet = s.magnet ?: return
    var progress by remember { mutableStateOf<com.caribbeanpr.torrent.TorrentProgress?>(null) }
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    fun cancel() {
        job?.cancel()
        job = null
        progress = null
        com.caribbeanpr.torrent.TorrentEngine.stop()
    }

    AlertDialog(
        onDismissRequest = { if (job == null) onClose() },
        title = { Text(if (job != null) "Preparando torrent" else "Fuente torrent (P2P)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(s.title, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                val p = progress
                if (job != null && p != null) {
                    Text(p.stage)
                    androidx.compose.material3.LinearProgressIndicator(progress = { p.buffered }, modifier = Modifier.fillMaxWidth())
                    Text(
                        "Búfer ${(p.buffered * 100).toInt()}% · ${p.peers} pares · ${com.caribbeanpr.addons.ParsedStream.formatBytes(p.speedBytes.toLong())}/s · " +
                            "${com.caribbeanpr.addons.ParsedStream.formatBytes(p.downloadedBytes)} descargados · ${p.seconds}s",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    SoftButton("Cancelar", onClick = { cancel() })
                } else if (job != null) {
                    CircularProgressIndicator()
                    SoftButton("Cancelar", onClick = { cancel() })
                } else {
                    Text(
                        "Se reproduce aquí mismo con el motor de torrents de la app. Empieza cuando hay suficiente búfer; lo descargado se borra al cerrar el reproductor. " +
                            "Mientras se ve, la app comparte partes del archivo con otros usuarios (así funciona BitTorrent).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    AccentButton("▶ Reproducir aquí", onClick = {
                        progress = com.caribbeanpr.torrent.TorrentProgress("Iniciando…", 0f, 0, 0)
                        job = scope.launch {
                            container.playback.playTorrent(s, title, poster, historyKey) { progress = it }
                                .onOk { onClose() }
                                .onErr { context.toast(it) }
                            job = null
                            progress = null
                        }
                    })
                    if (container.torbox.hasKey()) {
                        SoftButton("Enviar a TorBox", onClick = {
                            scope.launch {
                                container.playback.sendToTorBox(magnet)
                                    .onOk { context.toast("Enviado a TorBox. Lo verás en Nube."); onClose() }
                                    .onErr { context.toast(it) }
                            }
                        })
                    }
                    SoftButton("Copiar enlace magnet", onClick = {
                        clipboard.setText(AnnotatedString(magnet))
                        context.toast("Magnet copiado")
                    })
                }
            }
        },
        confirmButton = { if (job == null) TextButton(onClick = onClose) { Text("Cerrar") } },
    )
}

// ======================= CATÁLOGO COMPLETO (con paginación) =======================

@Composable
fun CatalogGridScreen(catalog: TmdbCatalog) {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val items = remember(catalog.key) { mutableStateListOf<TmdbItem>() }
    var page by remember(catalog.key) { mutableIntStateOf(0) }
    var totalPages by remember(catalog.key) { mutableIntStateOf(1) }
    var loading by remember(catalog.key) { mutableStateOf(false) }
    var error by remember(catalog.key) { mutableStateOf<String?>(null) }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()

    suspend fun loadNext() {
        if (loading || page >= totalPages || page >= 500) return
        loading = true
        container.tmdb.page(catalog, page + 1)
            .onOk { result ->
                page += 1
                totalPages = result.totalPages
                val known = items.map { it.id }.toHashSet()
                items.addAll(result.results.filter { it.id !in known })
                error = null
            }
            .onErr { error = it }
        loading = false
    }

    LaunchedEffect(catalog.key) { if (page == 0) loadNext() }
    val nearEnd by remember {
        derivedStateOf {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            items.isNotEmpty() && last >= items.size - 8
        }
    }
    LaunchedEffect(nearEnd) { if (nearEnd) loadNext() }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(catalog.title, onBack = { nav.back() })
        LazyVerticalGrid(
            columns = GridCells.Adaptive(130.dp),
            state = gridState,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(items, key = { it.id }) { item ->
                val (poster, backup) = posterUrls(item.type, item.id, item.posterPath)
                PosterCard(
                    title = item.displayTitle,
                    image = poster,
                    fallback = backup,
                    subtitle = item.year,
                    onClick = { nav.push(Route.Tmdb(item.type, item.id)) },
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    when {
                        loading -> CircularProgressIndicator()
                        error != null -> SoftButton("Error: $error · Reintentar", onClick = { scope.launch { loadNext() } })
                        page < totalPages -> SoftButton("Cargar más", onClick = { scope.launch { loadNext() } })
                        items.isEmpty() -> Text("Sin resultados")
                        else -> Text("Fin del catálogo · ${items.size} títulos", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
