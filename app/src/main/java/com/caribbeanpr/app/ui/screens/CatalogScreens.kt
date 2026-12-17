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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.caribbeanpr.app.ui.AccentButton
import com.caribbeanpr.app.ui.ChannelTile
import com.caribbeanpr.app.ui.ChoiceChip
import com.caribbeanpr.app.ui.Load
import com.caribbeanpr.app.ui.LoadingBox
import com.caribbeanpr.app.ui.LocalContainer
import com.caribbeanpr.app.ui.LocalNavigator
import com.caribbeanpr.app.ui.MessageBox
import com.caribbeanpr.app.ui.PosterCard
import com.caribbeanpr.app.ui.Route
import com.caribbeanpr.app.ui.ScreenHeader
import com.caribbeanpr.app.ui.SectionTitle
import com.caribbeanpr.app.ui.TmdbRowView
import com.caribbeanpr.app.ui.focusGlow
import com.caribbeanpr.app.ui.toLoad
import com.caribbeanpr.app.ui.toast
import com.caribbeanpr.core.Core
import com.caribbeanpr.core.data.ChannelEntity
import com.caribbeanpr.core.data.ContentKind
import com.caribbeanpr.core.onErr
import com.caribbeanpr.core.onOk
import com.caribbeanpr.iptv.XtreamClient
import com.caribbeanpr.tmdb.TmdbDetail
import com.caribbeanpr.tmdb.TmdbImages
import com.caribbeanpr.tmdb.TmdbItem
import com.caribbeanpr.tmdb.TmdbRow
import com.caribbeanpr.tmdb.TmdbSeason
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.util.Locale

/** Películas o Series: pestaña "Mis listas" (tus fuentes) y "Descubrir" (catálogo TMDB). */
@Composable
fun CatalogScreen(kind: String) {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = Core.db.channelDao()
    val isMovies = kind == ContentKind.MOVIE
    var tab by rememberSaveable(kind) { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(if (isMovies) "Películas" else "Series")
        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ChoiceChip("Mis listas", tab == 0, { tab = 0 })
            ChoiceChip("Descubrir (TMDB)", tab == 1, { tab = 1 })
        }
        Spacer(Modifier.height(12.dp))
        if (tab == 0) {
            val groups by remember(kind) { dao.groups(kind) }.collectAsStateWithLifecycle(emptyList())
            var selected by rememberSaveable(kind) { mutableStateOf<String?>(null) }
            LaunchedEffect(groups) {
                val current = selected
                if (current == null || current !in groups) selected = groups.firstOrNull()
            }
            val items by remember(kind, selected) {
                selected?.let { dao.byGroup(kind, it) } ?: flowOf(emptyList())
            }.collectAsStateWithLifecycle(emptyList())
            if (groups.isEmpty()) {
                MessageBox(
                    if (isMovies) "Tus listas no tienen películas todavía." else "Tus listas no tienen series todavía.",
                    actionLabel = "Gestionar listas",
                    onAction = { nav.push(Route.SettingsSection("lists")) },
                )
            } else {
                val narrow = LocalConfiguration.current.screenWidthDp < 600
                Row(Modifier.fillMaxSize()) {
                    GroupList(
                        groups = groups,
                        selected = selected,
                        onSelect = { selected = it },
                        modifier = Modifier
                            .width(if (narrow) 130.dp else 240.dp)
                            .fillMaxHeight(),
                    )
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(130.dp),
                        contentPadding = PaddingValues(start = 8.dp, end = 20.dp, bottom = 30.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        items(items, key = { it.id }) { ch ->
                            PosterCard(
                                title = ch.name,
                                image = ch.logo,
                                onClick = { scope.launch { openChannel(ch, container, nav) { context.toast(it) } } },
                            )
                        }
                    }
                }
            }
        } else {
            DiscoverTab(isMovies) { nav.push(Route.Tmdb(it.type, it.id)) }
        }
    }
}

@Composable
private fun DiscoverTab(isMovies: Boolean, onOpen: (TmdbItem) -> Unit) {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    if (!container.tmdb.hasKey()) {
        MessageBox(
            "Añade tu clave de TMDB para explorar el catálogo con carátulas y fichas.",
            actionLabel = "Configurar TMDB",
            onAction = { nav.push(Route.SettingsSection("accounts")) },
        )
        return
    }
    val rowsToShow = if (isMovies) {
        listOf(TmdbRow.POPULAR_MOVIES, TmdbRow.NOW_PLAYING, TmdbRow.TOP_MOVIES)
    } else {
        listOf(TmdbRow.POPULAR_TV, TmdbRow.ON_AIR, TmdbRow.TOP_TV)
    }
    val rows = remember(isMovies) { mutableStateMapOf<TmdbRow, List<TmdbItem>>() }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(isMovies) {
        rowsToShow.forEach { row -> container.tmdb.row(row).onOk { rows[row] = it }.onErr { error = it } }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 30.dp)) {
        error?.let { item { MessageBox(it) } }
        if (rows.isEmpty() && error == null) item { LoadingBox() }
        rowsToShow.forEach { row ->
            rows[row]?.let { list -> item { TmdbRowView(row.title, list, onOpen) } }
        }
    }
}

/** Ficha TMDB: datos, reparto, temporadas y búsqueda del título en tus listas. */
@Composable
fun TmdbDetailScreen(type: String, id: Long) {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    var state by remember(type, id) { mutableStateOf<Load<TmdbDetail>>(Load.Loading) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(type, id, attempt) {
        state = Load.Loading
        state = container.tmdb.detail(type, id).toLoad()
    }
    when (val s = state) {
        Load.Loading -> Column {
            ScreenHeader("Cargando…", onBack = { nav.back() })
            LoadingBox()
        }
        is Load.Failed -> Column {
            ScreenHeader("Ficha", onBack = { nav.back() })
            MessageBox(s.message, actionLabel = "Reintentar", onAction = { attempt++ })
        }
        is Load.Done -> DetailContent(type, s.value)
    }
}

@Composable
private fun DetailContent(type: String, d: TmdbDetail) {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var matches by remember(d.id) { mutableStateOf<List<ChannelEntity>?>(null) }
    val seasons = d.seasons.filter { it.seasonNumber > 0 }
    var seasonNumber by remember(d.id) { mutableIntStateOf(seasons.firstOrNull()?.seasonNumber ?: 1) }
    var season by remember(d.id) { mutableStateOf<Load<TmdbSeason>?>(null) }
    if (type == "tv" && seasons.isNotEmpty()) {
        LaunchedEffect(d.id, seasonNumber) {
            season = Load.Loading
            season = container.tmdb.season(d.id, seasonNumber).toLoad()
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
        item {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(260.dp),
            ) {
                AsyncImage(
                    model = TmdbImages.backdrop(d.backdropPath),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.3f), MaterialTheme.colorScheme.background))),
                )
                ScreenHeader("", onBack = { nav.back() })
            }
        }
        item {
            Row(Modifier.padding(horizontal = 20.dp)) {
                Box(
                    Modifier
                        .width(140.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    AsyncImage(
                        model = TmdbImages.poster(d.posterPath),
                        contentDescription = d.displayTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f)) {
                    Text(d.displayTitle, fontSize = 28.sp, fontWeight = FontWeight.Black)
                    val meta = listOfNotNull(
                        d.year,
                        d.minutes?.let { "$it min" },
                        d.numberOfSeasons?.let { "$it temporadas" },
                        if (d.voteAverage > 0) String.format(Locale.US, "★ %.1f", d.voteAverage) else null,
                    ).joinToString("  ·  ")
                    Text(meta, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    if (d.genres.isNotEmpty()) {
                        Text(d.genres.joinToString(", ") { it.name }, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(top = 4.dp))
                    }
                    d.tagline?.takeIf { it.isNotBlank() }?.let {
                        Text(it, fontStyle = FontStyle.Italic, modifier = Modifier.padding(top = 8.dp))
                    }
                    Text(
                        d.overview?.takeIf { it.isNotBlank() } ?: "Sin sinopsis disponible en este idioma.",
                        modifier = Modifier.padding(top = 10.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Spacer(Modifier.height(16.dp))
                    AccentButton(
                        "Buscar en mis listas",
                        icon = Icons.Filled.Search,
                        onClick = {
                            scope.launch {
                                val kind = if (type == "tv") ContentKind.SERIES else ContentKind.MOVIE
                                val dao = Core.db.channelDao()
                                val found = (dao.findByName(kind, d.displayTitle) +
                                    (d.title ?: d.name)?.let { original -> if (original != d.displayTitle) dao.findByName(kind, original) else emptyList() }.orEmpty())
                                    .distinctBy { it.id }
                                matches = found
                                if (found.isEmpty()) context.toast("No está en tus listas")
                            }
                        },
                    )
                    Text(
                        "TMDB solo aporta la información. Para ver el título debe estar en tus propias fuentes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
        matches?.takeIf { it.isNotEmpty() }?.let { found ->
            item { SectionTitle("En tus listas") }
            items(found, key = { "m${it.id}" }) { ch ->
                ChannelTile(
                    channel = ch,
                    nowTitle = null,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    onClick = { scope.launch { openChannel(ch, container, nav) { context.toast(it) } } },
                    onToggleFavorite = { scope.launch { container.iptv.setFavorite(ch, !ch.favorite) } },
                )
            }
        }
        if (type == "tv" && seasons.isNotEmpty()) {
            item {
                SectionTitle("Temporadas")
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(seasons) { s ->
                        ChoiceChip(s.name ?: "Temporada ${s.seasonNumber}", s.seasonNumber == seasonNumber, { seasonNumber = s.seasonNumber })
                    }
                }
            }
            when (val st = season) {
                Load.Loading, null -> item { LoadingBox() }
                is Load.Failed -> item { MessageBox(st.message) }
                is Load.Done -> items(st.value.episodes, key = { "e${it.id}" }) { ep ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                    ) {
                        Box(
                            Modifier
                                .width(160.dp)
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            AsyncImage(
                                model = TmdbImages.still(ep.stillPath),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${ep.episodeNumber}. ${ep.name ?: "Episodio"}", fontWeight = FontWeight.SemiBold)
                            Text(
                                ep.overview?.takeIf { it.isNotBlank() } ?: "",
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        val cast = d.credits?.cast.orEmpty().take(20)
        if (cast.isNotEmpty()) {
            item {
                SectionTitle("Reparto")
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(cast) { person ->
                        Column(Modifier.width(96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier
                                    .size(80.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                            ) {
                                AsyncImage(
                                    model = TmdbImages.profile(person.profilePath),
                                    contentDescription = person.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            Text(person.name, maxLines = 2, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            person.character?.let {
                                Text(it, maxLines = 1, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        val recommendations = d.recommendations?.results.orEmpty().filter { it.posterPath != null }
        if (recommendations.isNotEmpty()) {
            item {
                TmdbRowView("Recomendaciones", recommendations.map { if (it.mediaType == null) it.copy(mediaType = type) else it }) {
                    nav.push(Route.Tmdb(it.type, it.id))
                }
            }
        }
    }
}

/** Episodios de una serie de Xtream Codes. */
@Composable
fun XtreamSeriesScreen(route: Route.XtreamSeries) {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember(route) { mutableStateOf<Load<List<XtreamClient.Episode>>>(Load.Loading) }
    var attempt by remember { mutableIntStateOf(0) }
    var season by remember(route) { mutableStateOf<Int?>(null) }
    LaunchedEffect(route, attempt) {
        state = Load.Loading
        state = container.iptv.episodes(route.playlistId, route.seriesId).toLoad()
    }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(route.title, onBack = { nav.back() })
        when (val s = state) {
            Load.Loading -> LoadingBox()
            is Load.Failed -> MessageBox(s.message, actionLabel = "Reintentar", onAction = { attempt++ })
            is Load.Done -> {
                val seasons = s.value.map { it.season }.distinct().sorted()
                val current = season ?: seasons.firstOrNull()
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(seasons) { n -> ChoiceChip("Temporada $n", n == current, { season = n }) }
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(s.value.filter { it.season == current }) { ep ->
                        val shape = RoundedCornerShape(12.dp)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .focusGlow(shape)
                                .clip(shape)
                                .background(MaterialTheme.colorScheme.surface)
                                .clickable {
                                    scope.launch {
                                        container.playback.playEpisode(route.playlistId, ep, route.title, route.poster).onErr { context.toast(it) }
                                    }
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .width(140.dp)
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (ep.image != null) {
                                    AsyncImage(model = ep.image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                } else {
                                    androidx.compose.material3.Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                }
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text("E${ep.number} · ${ep.title}", fontWeight = FontWeight.SemiBold, maxLines = 2)
                                ep.plot?.let {
                                    Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
