package com.caribbeanpr.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.caribbeanpr.app.AppContainer
import com.caribbeanpr.app.ui.AccentBrush
import com.caribbeanpr.app.ui.ChannelTile
import com.caribbeanpr.app.ui.Field
import com.caribbeanpr.app.ui.LocalContainer
import com.caribbeanpr.app.ui.LocalNavigator
import com.caribbeanpr.app.ui.MessageBox
import com.caribbeanpr.app.ui.Navigator
import com.caribbeanpr.app.ui.Route
import com.caribbeanpr.app.ui.ScreenHeader
import com.caribbeanpr.app.ui.focusGlow
import com.caribbeanpr.app.ui.toast
import com.caribbeanpr.core.Core
import com.caribbeanpr.core.data.ChannelEntity
import com.caribbeanpr.core.data.ContentKind
import com.caribbeanpr.core.onErr
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Abre un canal o, si es una serie de Xtream, su lista de episodios. */
suspend fun openChannel(channel: ChannelEntity, container: AppContainer, nav: Navigator, onError: (String) -> Unit) {
    if (channel.streamUrl.startsWith("xtream:series:")) {
        nav.push(Route.XtreamSeries(channel.playlistId, channel.streamUrl.removePrefix("xtream:series:"), channel.name, channel.logo))
    } else {
        container.playback.playChannel(channel).onErr(onError)
    }
}

@Composable
fun LiveScreen() {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = Core.db.channelDao()

    val groups by remember { dao.groups(ContentKind.LIVE) }.collectAsStateWithLifecycle(emptyList())
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(groups) {
        val current = selected
        if (current == null || current !in groups) selected = groups.firstOrNull()
    }
    val channels by remember(selected, query) {
        val q = query.trim()
        when {
            q.length >= 2 -> dao.search(q).map { list -> list.filter { it.kind == ContentKind.LIVE } }
            selected != null -> dao.byGroup(ContentKind.LIVE, selected!!)
            else -> flowOf(emptyList())
        }
    }.collectAsStateWithLifecycle(emptyList())
    val nowPlaying by remember { container.iptv.nowPlaying() }.collectAsStateWithLifecycle(emptyMap())
    var refreshing by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("TV en directo") {
            IconButton(onClick = {
                if (!refreshing) scope.launch {
                    refreshing = true
                    context.toast("Actualizando listas y guía…")
                    container.iptv.refreshAll()
                    container.iptv.refreshEpg()
                    refreshing = false
                    context.toast("Listo")
                }
            }) { Icon(Icons.Filled.Refresh, contentDescription = "Actualizar") }
        }
        if (groups.isEmpty()) {
            MessageBox(
                "Todavía no hay canales en directo. Añade una lista M3U o una cuenta Xtream.",
                actionLabel = "Añadir lista",
                onAction = { nav.push(Route.SettingsSection("lists")) },
            )
            return@Column
        }
        Field(
            value = query,
            onChange = { query = it },
            label = "Buscar canal",
            imeAction = ImeAction.Search,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        val narrow = LocalConfiguration.current.screenWidthDp < 600
        Row(
            Modifier
                .fillMaxSize()
                .padding(top = 12.dp),
        ) {
            GroupList(
                groups = groups,
                selected = selected,
                onSelect = {
                    selected = it
                    query = ""
                },
                modifier = Modifier
                    .width(if (narrow) 130.dp else 240.dp)
                    .fillMaxHeight(),
            )
            LazyVerticalGrid(
                columns = GridCells.Adaptive(280.dp),
                contentPadding = PaddingValues(start = 8.dp, end = 20.dp, bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(channels, key = { it.id }) { ch ->
                    ChannelTile(
                        channel = ch,
                        nowTitle = ch.tvgId?.lowercase()?.let { nowPlaying[it] },
                        onClick = { scope.launch { openChannel(ch, container, nav) { context.toast(it) } } },
                        onToggleFavorite = { scope.launch { container.iptv.setFavorite(ch, !ch.favorite) } },
                    )
                }
            }
        }
    }
}

@Composable
fun GroupList(groups: List<String>, selected: String?, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier,
        contentPadding = PaddingValues(start = 20.dp, end = 8.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(groups) { group ->
            val shape = RoundedCornerShape(10.dp)
            val isSelected = group == selected
            Text(
                group,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusGlow(shape)
                    .clip(shape)
                    .background(if (isSelected) AccentBrush else SolidColor(MaterialTheme.colorScheme.surface), shape)
                    .clickable { onSelect(group) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    }
}
