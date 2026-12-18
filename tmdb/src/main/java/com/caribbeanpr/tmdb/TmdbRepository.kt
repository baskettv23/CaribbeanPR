package com.caribbeanpr.tmdb

import com.caribbeanpr.core.Network
import com.caribbeanpr.core.Outcome
import com.caribbeanpr.core.UserFacingException
import com.caribbeanpr.core.outcome
import com.caribbeanpr.core.security.SecureStore
import com.caribbeanpr.core.settings.SettingsRepository
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap

enum class TmdbRow(val title: String, val type: String) {
    TRENDING("Tendencias de la semana", "all"),
    POPULAR_MOVIES("Películas populares", "movie"),
    TOP_MOVIES("Películas mejor valoradas", "movie"),
    NOW_PLAYING("En cines ahora", "movie"),
    POPULAR_TV("Series populares", "tv"),
    TOP_TV("Series mejor valoradas", "tv"),
    ON_AIR("Series en emisión", "tv"),
}

/**
 * Metadatos de TMDB (carátulas, sinopsis, reparto...). TMDB solo aporta información:
 * no da derechos de reproducción. La clave la introduce el usuario y se guarda cifrada.
 */
class TmdbRepository(
    private val secure: SecureStore,
    private val settings: SettingsRepository,
    baseClient: OkHttpClient,
) {
    private val client = baseClient.newBuilder()
        .addInterceptor { chain ->
            val key = secure.get(SecureStore.Keys.TMDB).orEmpty()
            val request = chain.request()
            val authed = if (isBearer(key)) {
                request.newBuilder().header("Authorization", "Bearer $key").build()
            } else {
                request.newBuilder().url(request.url.newBuilder().addQueryParameter("api_key", key).build()).build()
            }
            chain.proceed(authed)
        }
        .build()

    private val api = Network.retrofit("https://api.themoviedb.org/3/", client).create(TmdbApi::class.java)
    private val cache = ConcurrentHashMap<String, Pair<Long, Any>>()

    fun hasKey(): Boolean = !secure.get(SecureStore.Keys.TMDB).isNullOrBlank()

    fun saveKey(key: String?) {
        secure.put(SecureStore.Keys.TMDB, key?.trim())
        cache.clear()
    }

    fun clearCache() = cache.clear()

    suspend fun validate(): Outcome<Unit> = outcome("tmdb.validate") {
        requireKey()
        if (!api.authentication().success) throw UserFacingException("Clave TMDB no válida")
    }

    suspend fun row(row: TmdbRow): Outcome<List<TmdbItem>> = outcome("tmdb.row") {
        requireKey()
        val lang = language()
        cached("row:${row.name}:$lang") {
            val page = when (row) {
                TmdbRow.TRENDING -> api.trending("all", lang)
                TmdbRow.POPULAR_MOVIES -> api.movieList("popular", lang)
                TmdbRow.TOP_MOVIES -> api.movieList("top_rated", lang)
                TmdbRow.NOW_PLAYING -> api.movieList("now_playing", lang)
                TmdbRow.POPULAR_TV -> api.tvList("popular", lang)
                TmdbRow.TOP_TV -> api.tvList("top_rated", lang)
                TmdbRow.ON_AIR -> api.tvList("on_the_air", lang)
            }
            page.results
                .filter { it.mediaType != "person" }
                .map { if (it.mediaType == null && row.type != "all") it.copy(mediaType = row.type) else it }
        }
    }

    suspend fun search(query: String): Outcome<List<TmdbItem>> = outcome("tmdb.search") {
        requireKey()
        if (query.isBlank()) emptyList() else api.search(query.trim(), language()).results.filter { it.mediaType == "movie" || it.mediaType == "tv" }
    }

    suspend fun detail(type: String, id: Long): Outcome<TmdbDetail> = outcome("tmdb.detail") {
        requireKey()
        val lang = language()
        cached("detail:$type:$id:$lang") { if (type == "tv") api.tv(id, lang) else api.movie(id, lang) }
    }

    suspend fun season(tvId: Long, season: Int): Outcome<TmdbSeason> = outcome("tmdb.season") {
        requireKey()
        val lang = language()
        cached("season:$tvId:$season:$lang") { api.season(tvId, season, lang) }
    }

    // ---------- Todos los catálogos ----------

    /** Catálogos base + uno por cada género oficial de TMDB. */
    suspend fun catalogs(type: String): Outcome<List<TmdbCatalog>> = outcome("tmdb.catalogs") {
        requireKey()
        val lang = language()
        val genres = cached("genres:$type:$lang") { api.genres(type, lang).genres }
        TmdbCatalogs.base(type) + genres.map { TmdbCatalogs.genre(type, it) }
    }

    suspend fun page(catalog: TmdbCatalog, page: Int = 1): Outcome<TmdbPage> = outcome("tmdb.page") {
        requireKey()
        val lang = language()
        cached("page:${catalog.key}:$page:$lang") {
            val result = when (catalog.source) {
                TmdbCatalog.Source.TRENDING_DAY -> api.trendingWindow(catalog.type, "day", lang, page)
                TmdbCatalog.Source.TRENDING_WEEK -> api.trendingWindow(catalog.type, "week", lang, page)
                TmdbCatalog.Source.LIST ->
                    if (catalog.type == "tv") api.tvList(catalog.path, lang, page) else api.movieList(catalog.path, lang, page)
                TmdbCatalog.Source.DISCOVER -> api.discover(catalog.type, resolveParams(catalog.params), lang, page)
            }
            result.copy(results = result.results.filter { it.mediaType != "person" }.map { if (it.mediaType == null) it.copy(mediaType = catalog.type) else it })
        }
    }

    /** IMDb id necesario para los addons. */
    suspend fun imdbId(type: String, id: Long): Outcome<String> = outcome("tmdb.imdb") {
        requireKey()
        val fromDetail = (detail(type, id) as? Outcome.Ok)?.value?.imdb
        fromDetail ?: cached("imdb:$type:$id") { api.externalIds(type, id).imdbId.orEmpty() }.takeIf { it.startsWith("tt") }
            ?: throw UserFacingException("TMDB no tiene el código IMDb de este título")
    }

    private fun resolveParams(params: Map<String, String>): Map<String, String> = params.mapValues { (_, v) ->
        if (v == "__LAST_90_DAYS__") {
            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(System.currentTimeMillis() - 90L * 24 * 3600 * 1000))
        } else {
            v
        }
    }

    private fun requireKey() {
        if (!hasKey()) throw UserFacingException("Configura tu clave TMDB en Ajustes › Cuentas")
    }

    private suspend fun language() = settings.current().contentLanguage

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : Any> cached(key: String, block: suspend () -> T): T {
        val now = System.currentTimeMillis()
        cache[key]?.let { (time, value) -> if (now - time < CACHE_MS) return value as T }
        val value = block()
        cache[key] = now to value
        return value
    }

    private fun isBearer(key: String) = key.length > 60 && key.count { it == '.' } == 2

    private companion object {
        const val CACHE_MS = 30 * 60 * 1000L
    }
}
