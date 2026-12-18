package com.caribbeanpr.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caribbeanpr.app.ui.screens.CatalogScreen
import com.caribbeanpr.app.ui.screens.CloudScreen
import com.caribbeanpr.app.ui.screens.FavoritesScreen
import com.caribbeanpr.app.ui.screens.HistoryScreen
import com.caribbeanpr.app.ui.screens.HomeScreen
import com.caribbeanpr.app.ui.screens.LiveScreen
import com.caribbeanpr.app.ui.screens.SearchScreen
import com.caribbeanpr.app.ui.screens.TmdbDetailScreen
import com.caribbeanpr.app.ui.screens.XtreamSeriesScreen
import com.caribbeanpr.app.ui.settings.SettingsScreen
import com.caribbeanpr.app.ui.settings.SettingsSectionScreen
import com.caribbeanpr.core.data.ContentKind

/** Destinos de navegación. */
sealed interface Route {
    data object Home : Route
    data object Search : Route
    data object Live : Route
    data object Movies : Route
    data object Series : Route
    data object Favorites : Route
    data object History : Route
    data object Cloud : Route
    data object Addons : Route
    data class Streams(
        val type: String,
        val tmdbId: Long,
        val title: String,
        val poster: String?,
        val season: Int? = null,
        val episode: Int? = null,
    ) : Route
    data class Catalog(val catalog: com.caribbeanpr.tmdb.TmdbCatalog) : Route
    data object Settings : Route
    data class Tmdb(val type: String, val id: Long) : Route
    data class XtreamSeries(val playlistId: Long, val seriesId: String, val title: String, val poster: String?) : Route
    data class SettingsSection(val section: String) : Route
}

class Navigator(private val stack: SnapshotStateList<Route>) {
    fun push(route: Route) {
        stack.add(route)
    }

    fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    fun root(route: Route) {
        stack.clear()
        stack.add(route)
    }
}

val LocalNavigator = staticCompositionLocalOf<Navigator> { error("Navegador no disponible") }

private data class NavItem(val route: Route, val label: String, val icon: ImageVector)

private val navItems = listOf(
    NavItem(Route.Home, "Inicio", Icons.Filled.Home),
    NavItem(Route.Search, "Buscar", Icons.Filled.Search),
    NavItem(Route.Live, "TV en directo", Icons.Filled.PlayArrow),
    NavItem(Route.Movies, "Películas", Icons.Filled.Star),
    NavItem(Route.Series, "Series", Icons.AutoMirrored.Filled.List),
    NavItem(Route.Favorites, "Favoritos", Icons.Filled.Favorite),
    NavItem(Route.History, "Historial", Icons.Filled.DateRange),
    NavItem(Route.Addons, "Addons", Icons.Filled.Build),
    NavItem(Route.Cloud, "Nube", Icons.Filled.AccountCircle),
    NavItem(Route.Settings, "Ajustes", Icons.Filled.Settings),
)

@Composable
fun AppRoot(start: Route) {
    val stack = remember { mutableStateListOf(start) }
    val navigator = remember { Navigator(stack) }
    val current = stack.last()
    val section = stack.first()

    BackHandler(enabled = stack.size > 1) { navigator.back() }

    CompositionLocalProvider(LocalNavigator provides navigator) {
        Row(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .safeDrawingPadding(),
        ) {
            Sidebar(selected = section, onSelect = { navigator.root(it) })
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                when (val route = current) {
                    Route.Home -> HomeScreen()
                    Route.Search -> SearchScreen()
                    Route.Live -> LiveScreen()
                    Route.Movies -> CatalogScreen(ContentKind.MOVIE)
                    Route.Series -> CatalogScreen(ContentKind.SERIES)
                    Route.Favorites -> FavoritesScreen()
                    Route.History -> HistoryScreen()
                    Route.Cloud -> CloudScreen()
                    Route.Addons -> com.caribbeanpr.app.ui.screens.AddonsScreen()
                    is Route.Streams -> com.caribbeanpr.app.ui.screens.StreamsScreen(route)
                    is Route.Catalog -> com.caribbeanpr.app.ui.screens.CatalogGridScreen(route.catalog)
                    Route.Settings -> SettingsScreen()
                    is Route.Tmdb -> TmdbDetailScreen(route.type, route.id)
                    is Route.XtreamSeries -> XtreamSeriesScreen(route)
                    is Route.SettingsSection -> SettingsSectionScreen(route.section)
                }
            }
        }
    }
}

@Composable
private fun Sidebar(selected: Route, onSelect: (Route) -> Unit) {
    val wide = LocalConfiguration.current.screenWidthDp >= 840
    Column(
        Modifier
            .fillMaxHeight()
            .width(if (wide) 210.dp else 84.dp)
            .background(Color(0xFF05060C))
            .verticalScroll(rememberScrollState())
            .padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally,
    ) {
        Text(
            if (wide) "CaribbeanPR" else "CPR",
            fontWeight = FontWeight.Black,
            fontSize = if (wide) 22.sp else 18.sp,
            color = ElectricBlue,
            modifier = Modifier.padding(start = if (wide) 12.dp else 0.dp, bottom = 18.dp),
        )
        navItems.forEach { item ->
            SidebarItem(item, item.route == selected, wide) { onSelect(item.route) }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun SidebarItem(item: NavItem, selected: Boolean, wide: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val background = if (selected) AccentBrush else SolidColor(Color.Transparent)
    if (wide) {
        Row(
            Modifier
                .fillMaxWidth()
                .focusGlow(shape)
                .clip(shape)
                .background(background, shape)
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(item.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
            Text(item.label, color = Color.White, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
        }
    } else {
        Column(
            Modifier
                .fillMaxWidth()
                .focusGlow(shape)
                .clip(shape)
                .background(background, shape)
                .clickable(onClick = onClick)
                .padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(item.icon, contentDescription = item.label, tint = Color.White, modifier = Modifier.size(22.dp))
            Text(
                item.label,
                color = Color(0xFFB8BED3),
                fontSize = 10.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}
