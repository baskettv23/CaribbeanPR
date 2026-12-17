package com.caribbeanpr.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.caribbeanpr.app.ui.AccentButton
import com.caribbeanpr.app.ui.ChoiceChip
import com.caribbeanpr.app.ui.Field
import com.caribbeanpr.app.ui.Load
import com.caribbeanpr.app.ui.LoadingBox
import com.caribbeanpr.app.ui.LocalContainer
import com.caribbeanpr.app.ui.LocalNavigator
import com.caribbeanpr.app.ui.MessageBox
import com.caribbeanpr.app.ui.Route
import com.caribbeanpr.app.ui.ScreenHeader
import com.caribbeanpr.app.ui.SectionTitle
import com.caribbeanpr.app.ui.SoftButton
import com.caribbeanpr.app.ui.focusGlow
import com.caribbeanpr.app.ui.formatSize
import com.caribbeanpr.app.ui.toLoad
import com.caribbeanpr.app.ui.toast
import com.caribbeanpr.core.getOrNull
import com.caribbeanpr.core.onErr
import com.caribbeanpr.core.onOk
import com.caribbeanpr.realdebrid.RdDownload
import com.caribbeanpr.realdebrid.RdTorrent
import com.caribbeanpr.realdebrid.RdTorrentInfo
import com.caribbeanpr.realdebrid.RdUser
import com.caribbeanpr.torbox.TbTorrent
import com.caribbeanpr.torbox.TbUser
import kotlinx.coroutines.launch

/** Tu contenido en TorBox y Real-Debrid (solo lo que tú añadiste a tus cuentas). */
@Composable
fun CloudScreen() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Nube")
        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ChoiceChip("TorBox", tab == 0, { tab = 0 })
            ChoiceChip("Real-Debrid", tab == 1, { tab = 1 })
        }
        Spacer(Modifier.height(10.dp))
        if (tab == 0) TorBoxTab() else RealDebridTab()
    }
}

@Composable
private fun TorBoxTab() {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    if (!container.torbox.hasKey()) {
        MessageBox("Conecta tu cuenta de TorBox con tu API key.", actionLabel = "Ir a Cuentas", onAction = { nav.push(Route.SettingsSection("accounts")) })
        return
    }
    var reload by remember { mutableIntStateOf(0) }
    var user by remember { mutableStateOf<TbUser?>(null) }
    var list by remember { mutableStateOf<Load<List<TbTorrent>>>(Load.Loading) }
    var expanded by remember { mutableStateOf<Long?>(null) }
    var magnet by remember { mutableStateOf("") }
    var toDelete by remember { mutableStateOf<TbTorrent?>(null) }
    LaunchedEffect(reload) {
        list = Load.Loading
        if (user == null) user = container.torbox.account().getOrNull()
        list = container.torbox.torrents().toLoad()
    }

    LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            user?.let { Text("Cuenta: ${it.email ?: "—"} · ${it.planName}", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Spacer(Modifier.height(8.dp))
            Field(magnet, { magnet = it }, "Enlace magnet propio (opcional)", keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AccentButton("Añadir a TorBox", icon = Icons.Filled.Add, onClick = {
                    scope.launch {
                        container.torbox.addMagnet(magnet)
                            .onOk { magnet = ""; context.toast("Añadido. TorBox lo está procesando."); reload++ }
                            .onErr { context.toast(it) }
                    }
                })
                SoftButton("Actualizar", icon = Icons.Filled.Refresh, onClick = { reload++ })
            }
        }
        when (val s = list) {
            Load.Loading -> item { LoadingBox() }
            is Load.Failed -> item { MessageBox(s.message, actionLabel = "Reintentar", onAction = { reload++ }) }
            is Load.Done -> {
                if (s.value.isEmpty()) item { MessageBox("Tu TorBox está vacío.") }
                items(s.value, key = { it.id }) { t ->
                    val shape = RoundedCornerShape(12.dp)
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .focusGlow(shape)
                            .clip(shape)
                            .background(MaterialTheme.colorScheme.surface)
                            .clickable { expanded = if (expanded == t.id) null else t.id }
                            .padding(14.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(t.name ?: "Sin nombre", fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${formatSize(t.size)} · ${t.downloadState ?: "—"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { toDelete = t }) { Icon(Icons.Filled.Delete, contentDescription = "Eliminar") }
                        }
                        if (!t.downloadFinished) {
                            LinearProgressIndicator(progress = { t.progress.toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                        }
                        if (expanded == t.id) {
                            val files = t.files.filter { it.isVideo }.ifEmpty { t.files }
                            if (files.isEmpty()) Text("Sin archivos todavía", modifier = Modifier.padding(top = 8.dp))
                            files.forEach { f ->
                                Spacer(Modifier.height(6.dp))
                                SoftButton(
                                    "${f.displayName}  (${formatSize(f.size)})",
                                    icon = Icons.Filled.PlayArrow,
                                    enabled = t.downloadFinished,
                                    onClick = { scope.launch { container.playback.playTorBox(t, f).onErr { context.toast(it) } } },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    toDelete?.let { t ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Eliminar de TorBox") },
            text = { Text("¿Eliminar “${t.name}” de tu cuenta de TorBox? No se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = {
                    toDelete = null
                    scope.launch { container.torbox.delete(t.id).onOk { reload++ }.onErr { context.toast(it) } }
                }) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun RealDebridTab() {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    if (!container.realDebrid.isConnected()) {
        MessageBox("Conecta Real-Debrid (código de dispositivo o token privado).", actionLabel = "Ir a Cuentas", onAction = { nav.push(Route.SettingsSection("accounts")) })
        return
    }
    var reload by remember { mutableIntStateOf(0) }
    var user by remember { mutableStateOf<RdUser?>(null) }
    var torrents by remember { mutableStateOf<Load<List<RdTorrent>>>(Load.Loading) }
    var downloads by remember { mutableStateOf<List<RdDownload>>(emptyList()) }
    val infos = remember { mutableStateMapOf<String, RdTorrentInfo>() }
    var expanded by remember { mutableStateOf<String?>(null) }
    var link by remember { mutableStateOf("") }
    LaunchedEffect(reload) {
        torrents = Load.Loading
        if (user == null) user = container.realDebrid.user().getOrNull()
        torrents = container.realDebrid.torrents().toLoad()
        downloads = container.realDebrid.downloads().getOrNull().orEmpty().take(30)
    }

    LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            user?.let {
                Text(
                    "Cuenta: ${it.username ?: "—"} · ${it.type ?: ""}" + (it.expiration?.take(10)?.let { e -> " · vence $e" } ?: ""),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            Field(link, { link = it }, "Enlace propio para desrestringir", keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AccentButton("Reproducir enlace", icon = Icons.Filled.PlayArrow, onClick = {
                    scope.launch { container.playback.playRealDebrid(link, null).onErr { context.toast(it) } }
                })
                SoftButton("Actualizar", icon = Icons.Filled.Refresh, onClick = { reload++ })
            }
        }
        item { SectionTitle("Torrents", Modifier.padding(start = 0.dp)) }
        when (val s = torrents) {
            Load.Loading -> item { LoadingBox() }
            is Load.Failed -> item { MessageBox(s.message, actionLabel = "Reintentar", onAction = { reload++ }) }
            is Load.Done -> {
                if (s.value.isEmpty()) item { Text("No tienes torrents en Real-Debrid.") }
                items(s.value, key = { "t" + it.id }) { t ->
                    val shape = RoundedCornerShape(12.dp)
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .focusGlow(shape)
                            .clip(shape)
                            .background(MaterialTheme.colorScheme.surface)
                            .clickable {
                                expanded = if (expanded == t.id) null else t.id
                                if (expanded == t.id && infos[t.id] == null) scope.launch {
                                    container.realDebrid.torrentInfo(t.id).onOk { infos[t.id] = it }.onErr { context.toast(it) }
                                }
                            }
                            .padding(14.dp),
                    ) {
                        Text(t.filename ?: t.id, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${formatSize(t.bytes)} · ${t.status ?: "—"} · ${t.progress.toInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (expanded == t.id) {
                            val info = infos[t.id]
                            if (info == null) {
                                Text("Cargando archivos…", modifier = Modifier.padding(top = 6.dp))
                            } else {
                                val selected = info.files.filter { it.selected == 1 }
                                if (info.links.isEmpty()) Text("Todavía no hay enlaces listos.", modifier = Modifier.padding(top = 6.dp))
                                info.links.forEachIndexed { i, l ->
                                    val name = selected.getOrNull(i)?.path?.substringAfterLast('/') ?: "Parte ${i + 1}"
                                    Spacer(Modifier.height(6.dp))
                                    SoftButton(name, icon = Icons.Filled.PlayArrow, onClick = {
                                        scope.launch { container.playback.playRealDebrid(l, name).onErr { context.toast(it) } }
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }
        if (downloads.isNotEmpty()) {
            item { SectionTitle("Descargas recientes", Modifier.padding(start = 0.dp)) }
            items(downloads, key = { "d" + it.id }) { d ->
                val shape = RoundedCornerShape(12.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .focusGlow(shape)
                        .clip(shape)
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable {
                            scope.launch {
                                val original = d.link
                                if (original != null) container.playback.playRealDebrid(original, d.filename).onErr { context.toast(it) }
                                else context.toast("Este elemento no tiene enlace original")
                            }
                        }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(d.filename ?: "Archivo", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(formatSize(d.filesize ?: 0), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
