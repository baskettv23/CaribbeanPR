package com.caribbeanpr.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.caribbeanpr.app.ui.AccentBrush
import com.caribbeanpr.app.ui.AccentButton
import com.caribbeanpr.app.ui.ChannelTile
import com.caribbeanpr.app.ui.LocalContainer
import com.caribbeanpr.app.ui.LocalNavigator
import com.caribbeanpr.app.ui.MessageBox
import com.caribbeanpr.app.ui.PosterCard
import com.caribbeanpr.app.ui.Route
import com.caribbeanpr.app.ui.SectionTitle
import com.caribbeanpr.app.ui.SoftButton
import com.caribbeanpr.app.ui.TmdbRowView
import com.caribbeanpr.app.ui.toast
import com.caribbeanpr.core.Core
import com.caribbeanpr.core.data.ContentKind
import com.caribbeanpr.core.onErr
import com.caribbeanpr.core.onOk
import com.caribbeanpr.tmdb.TmdbImages
import com.caribbeanpr.tmdb.TmdbItem
import com.caribbeanpr.tmdb.TmdbRow
import kotlinx.coroutines.launch

@Composable
fun HomeScreen() {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val playlists by container.iptv.playlists.collectAsStateWithLifecycle(emptyList())
    val history by remember { Core.db.historyDao().observeRecent() }.collectAsStateWithLifecycle(emptyList())
    val favorites by remember { Core.db.channelDao().favorites() }.collectAsStateWithLifecycle(emptyList())
    val hasTmdb = remember { container.tmdb.hasKey() }
    val rows = remember { mutableStateMapOf<TmdbRow, List<TmdbItem>>() }
    var tmdbError by remember { mutableStateOf<String?>(null) }
    val homeRows = listOf(TmdbRow.TRENDING, TmdbRow.POPULAR_MOVIES, TmdbRow.POPULAR_TV, TmdbRow.TOP_MOVIES, TmdbRow.TOP_TV)

    LaunchedEffect(hasTmdb) {
        if (hasTmdb) homeRows.forEach { row ->
            container.tmdb.row(row).onOk { rows[row] = it }.onErr { tmdbError = it }
        }
    }

    val continueWatching = history.filter { it.kind != ContentKind.LIVE && it.duration > 0 && it.position < it.duration * 0.95 }
    val recentLive = history.filter { it.kind == ContentKind.LIVE }.take(12)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
        item {
            Hero(rows[TmdbRow.TRENDING]?.firstOrNull { it.backdropPath != null }) { item ->
                nav.push(Route.Tmdb(item.type, item.id))
            }
        }
        if (playlists.isEmpty()) {
            item {
                MessageBox(
                    "Añade tu primera lista M3U o cuenta Xtream para ver tus canales, películas y series.",
                    actionLabel = "Añadir lista",
                    onAction = { nav.push(Route.SettingsSection("lists")) },
                )
            }
        }
        if (continueWatching.isNotEmpty()) {
            item {
                SectionTitle("Continuar viendo")
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(continueWatching) { h ->
                        PosterCard(
                            title = h.title,
                            image = h.poster,
                            progress = h.position.toFloat() / h.duration,
                            onClick = { scope.launch { container.playback.playHistory(h).onErr { context.toast(it) } } },
                        )
                    }
                }
            }
        }
        if (favorites.isNotEmpty()) {
            item {
                SectionTitle("Tus favoritos")
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(favorites) { ch ->
                        ChannelTile(
                            channel = ch,
                            nowTitle = null,
                            modifier = Modifier.width(300.dp),
                            onClick = { scope.launch { openChannel(ch, container, nav) { context.toast(it) } } },
                            onToggleFavorite = { scope.launch { container.iptv.setFavorite(ch, !ch.favorite) } },
                        )
                    }
                }
            }
        }
        if (recentLive.isNotEmpty()) {
            item {
                SectionTitle("Canales recientes")
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(recentLive) { h ->
                        SoftButton(h.title, onClick = {
                            scope.launch { container.playback.playHistory(h).onErr { context.toast(it) } }
                        }, icon = Icons.Filled.PlayArrow)
                    }
                }
            }
        }
        if (!hasTmdb) {
            item {
                MessageBox(
                    "Añade tu clave de TMDB en Ajustes › Cuentas para ver carátulas, tendencias, sinopsis y reparto.",
                    actionLabel = "Configurar TMDB",
                    onAction = { nav.push(Route.SettingsSection("accounts")) },
                )
            }
        }
        tmdbError?.let { message -> item { MessageBox("TMDB: $message") } }
        homeRows.forEach { row ->
            val list = rows[row]
            if (!list.isNullOrEmpty()) {
                item { TmdbRowView(row.title, list) { nav.push(Route.Tmdb(it.type, it.id)) } }
            }
        }
    }
}

@Composable
private fun Hero(item: TmdbItem?, onOpen: (TmdbItem) -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(300.dp),
    ) {
        if (item != null) {
            AsyncImage(
                model = TmdbImages.backdrop(item.backdropPath),
                contentDescription = item.displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.background)),
                ),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent))),
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(24.dp)
                .widthIn(max = 560.dp),
        ) {
            if (item == null) {
                Text("CaribbeanPR", fontSize = 40.sp, fontWeight = FontWeight.Black, color = Color.White)
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .width(120.dp)
                        .height(4.dp)
                        .background(AccentBrush),
                )
                Spacer(Modifier.height(10.dp))
                Text("Tu TV, cine y series en un solo lugar.", color = Color(0xFFB8BED3))
            } else {
                Text("Tendencia de la semana", color = Color(0xFF00E5FF), style = MaterialTheme.typography.labelLarge)
                Text(item.displayTitle, fontSize = 34.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 2)
                item.overview?.let {
                    Text(it, color = Color(0xFFD5D9E6), maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                }
                Spacer(Modifier.height(14.dp))
                Row { AccentButton("Ver ficha", onClick = { onOpen(item) }, icon = Icons.Filled.Info) }
            }
        }
    }
}
