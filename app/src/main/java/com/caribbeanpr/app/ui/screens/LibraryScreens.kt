package com.caribbeanpr.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.caribbeanpr.app.ui.ChannelTile
import com.caribbeanpr.app.ui.Field
import com.caribbeanpr.app.ui.LocalContainer
import com.caribbeanpr.app.ui.LocalNavigator
import com.caribbeanpr.app.ui.MessageBox
import com.caribbeanpr.app.ui.Route
import com.caribbeanpr.app.ui.ScreenHeader
import com.caribbeanpr.app.ui.SectionTitle
import com.caribbeanpr.app.ui.SoftButton
import com.caribbeanpr.app.ui.TmdbRowView
import com.caribbeanpr.app.ui.focusGlow
import com.caribbeanpr.app.ui.formatDate
import com.caribbeanpr.app.ui.toast
import com.caribbeanpr.core.Core
import com.caribbeanpr.core.data.ContentKind
import com.caribbeanpr.core.data.HistoryEntity
import com.caribbeanpr.core.getOrNull
import com.caribbeanpr.core.onErr
import com.caribbeanpr.tmdb.TmdbItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@Composable
fun FavoritesScreen() {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val favorites by remember { Core.db.channelDao().favorites() }.collectAsStateWithLifecycle(emptyList())

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Favoritos")
        if (favorites.isEmpty()) {
            MessageBox("Marca canales, películas o series con el corazón para tenerlos aquí.")
            return@Column
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(300.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ContentKindsInOrder.forEach { kind ->
                val group = favorites.filter { it.kind == kind }
                if (group.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(ContentKind.label(kind), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                    }
                    items(group, key = { it.id }) { ch ->
                        ChannelTile(
                            channel = ch,
                            nowTitle = null,
                            onClick = { scope.launch { openChannel(ch, container, nav) { context.toast(it) } } },
                            onToggleFavorite = { scope.launch { container.iptv.setFavorite(ch, false) } },
                        )
                    }
                }
            }
        }
    }
}

private val ContentKindsInOrder = listOf(ContentKind.LIVE, ContentKind.MOVIE, ContentKind.SERIES)

@Composable
fun HistoryScreen() {
    val container = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val history by remember { Core.db.historyDao().observeRecent() }.collectAsStateWithLifecycle(emptyList())
    var confirmClear by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Historial") {
            if (history.isNotEmpty()) SoftButton("Borrar todo", onClick = { confirmClear = true }, icon = Icons.Filled.Delete)
        }
        if (history.isEmpty()) {
            MessageBox("Aquí aparecerá lo que veas. Las películas y series guardan el punto donde te quedaste.")
            return@Column
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(history, key = { it.key }) { h ->
                HistoryRow(
                    item = h,
                    onPlay = { scope.launch { container.playback.playHistory(h).onErr { context.toast(it) } } },
                    onDelete = { scope.launch { Core.db.historyDao().delete(h.key) } },
                )
            }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Borrar historial") },
            text = { Text("Se borrará todo el historial y los puntos de reanudación. ¿Continuar?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    scope.launch { Core.db.historyDao().clear() }
                }) { Text("Borrar") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun HistoryRow(item: HistoryEntity, onPlay: () -> Unit, onDelete: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .focusGlow(shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onPlay)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(64.dp)
                .aspectRatio(if (item.kind == ContentKind.LIVE) 1f else 2f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (item.poster != null) {
                AsyncImage(model = item.poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(item.title.take(2).uppercase(), fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${ContentKind.label(item.kind)} · ${formatDate(item.lastPlayed)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (item.duration > 0 && item.kind != ContentKind.LIVE) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { (item.position.toFloat() / item.duration).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = "Quitar del historial") }
    }
}

@Composable
fun SearchScreen() {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    val trimmed = query.trim()
    val local by remember(trimmed) {
        if (trimmed.length >= 2) Core.db.channelDao().search(trimmed) else flowOf(emptyList())
    }.collectAsStateWithLifecycle(emptyList())
    var tmdbResults by remember { mutableStateOf<List<TmdbItem>>(emptyList()) }
    val hasTmdb = remember { container.tmdb.hasKey() }
    LaunchedEffect(trimmed) {
        if (!hasTmdb || trimmed.length < 2) {
            tmdbResults = emptyList()
            return@LaunchedEffect
        }
        delay(500)
        tmdbResults = container.tmdb.search(trimmed).getOrNull().orEmpty()
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Buscar")
        Field(
            value = query,
            onChange = { query = it },
            label = "Canales, películas o series",
            imeAction = ImeAction.Search,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        LazyColumn(contentPadding = PaddingValues(bottom = 30.dp)) {
            if (trimmed.length < 2) {
                item { MessageBox("Escribe al menos 2 letras. Se busca en tus listas y en TMDB.") }
            }
            if (local.isNotEmpty()) {
                item { SectionTitle("En tus listas (${local.size})") }
                items(local, key = { it.id }) { ch ->
                    ChannelTile(
                        channel = ch,
                        nowTitle = null,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        onClick = { scope.launch { openChannel(ch, container, nav) { context.toast(it) } } },
                        onToggleFavorite = { scope.launch { container.iptv.setFavorite(ch, !ch.favorite) } },
                    )
                }
            }
            if (tmdbResults.isNotEmpty()) {
                item { TmdbRowView("Información en TMDB", tmdbResults) { nav.push(Route.Tmdb(it.type, it.id)) } }
            }
            if (trimmed.length >= 2 && local.isEmpty() && tmdbResults.isEmpty()) {
                item { MessageBox("Sin resultados para “$trimmed”.") }
            }
        }
    }
}

