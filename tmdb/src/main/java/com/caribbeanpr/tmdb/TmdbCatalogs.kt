package com.caribbeanpr.tmdb

/**
 * Un catálogo de TMDB: lista oficial (popular, en cines…), tendencia o búsqueda
 * avanzada (/discover) por género, plataforma, idioma u origen.
 */
data class TmdbCatalog(
    val key: String,
    val title: String,
    val type: String,
    val source: Source,
    val path: String = "",
    val params: Map<String, String> = emptyMap(),
) {
    enum class Source { TRENDING_DAY, TRENDING_WEEK, LIST, DISCOVER }
}

object TmdbCatalogs {
    /** Plataformas (ids de proveedor de TMDB) con disponibilidad en EE. UU./Puerto Rico. */
    private val providers = listOf(
        "Netflix" to "8",
        "Prime Video" to "9",
        "Disney+" to "337",
        "Max" to "1899",
        "Apple TV+" to "350",
        "Paramount+" to "531",
        "Hulu" to "15",
        "Peacock" to "386",
        "ViX" to "457",
        "Crunchyroll" to "283",
    )

    fun base(type: String): List<TmdbCatalog> {
        val isTv = type == "tv"
        val word = if (isTv) "Series" else "Películas"
        val dateField = if (isTv) "first_air_date" else "primary_release_date"
        val lists = if (isTv) {
            listOf("popular" to "Series populares", "top_rated" to "Series mejor valoradas", "on_the_air" to "En emisión esta semana", "airing_today" to "Se emiten hoy")
        } else {
            listOf("popular" to "Películas populares", "now_playing" to "En cines ahora", "upcoming" to "Próximos estrenos", "top_rated" to "Películas mejor valoradas")
        }
        return buildList {
            add(TmdbCatalog("$type:trend:day", "Tendencias de hoy", type, TmdbCatalog.Source.TRENDING_DAY))
            add(TmdbCatalog("$type:trend:week", "Tendencias de la semana", type, TmdbCatalog.Source.TRENDING_WEEK))
            lists.forEach { (path, title) -> add(TmdbCatalog("$type:list:$path", title, type, TmdbCatalog.Source.LIST, path = path)) }
            providers.forEach { (name, id) ->
                add(
                    TmdbCatalog(
                        "$type:prov:$id", "$word en $name", type, TmdbCatalog.Source.DISCOVER,
                        params = mapOf("with_watch_providers" to id, "watch_region" to "US", "sort_by" to "popularity.desc"),
                    )
                )
            }
            add(TmdbCatalog("$type:lang:es", "$word en español", type, TmdbCatalog.Source.DISCOVER,
                params = mapOf("with_original_language" to "es", "sort_by" to "popularity.desc")))
            add(TmdbCatalog("$type:mx", "$word de México", type, TmdbCatalog.Source.DISCOVER,
                params = mapOf("with_origin_country" to "MX", "sort_by" to "popularity.desc")))
            add(TmdbCatalog("$type:pr", "Hecho en Puerto Rico", type, TmdbCatalog.Source.DISCOVER,
                params = mapOf("with_origin_country" to "PR", "sort_by" to "popularity.desc")))
            add(TmdbCatalog("$type:kr", "$word coreanas", type, TmdbCatalog.Source.DISCOVER,
                params = mapOf("with_original_language" to "ko", "sort_by" to "popularity.desc")))
            if (isTv) {
                add(TmdbCatalog("tv:anime", "Anime", type, TmdbCatalog.Source.DISCOVER,
                    params = mapOf("with_genres" to "16", "with_original_language" to "ja", "sort_by" to "popularity.desc")))
            } else {
                add(TmdbCatalog("movie:anime", "Películas de anime", type, TmdbCatalog.Source.DISCOVER,
                    params = mapOf("with_genres" to "16", "with_original_language" to "ja", "sort_by" to "popularity.desc")))
            }
            add(TmdbCatalog("$type:acclaimed", "Aclamadas por la crítica", type, TmdbCatalog.Source.DISCOVER,
                params = mapOf("sort_by" to "vote_average.desc", "vote_count.gte" to "3000")))
            add(TmdbCatalog("$type:classic", "Clásicos", type, TmdbCatalog.Source.DISCOVER,
                params = mapOf("sort_by" to "vote_count.desc", "$dateField.lte" to "1995-12-31")))
            add(TmdbCatalog("$type:new", "Estrenos recientes", type, TmdbCatalog.Source.DISCOVER,
                params = mapOf("sort_by" to "popularity.desc", "$dateField.gte" to "__LAST_90_DAYS__", "vote_count.gte" to "20")))
        }
    }

    fun genre(type: String, genre: TmdbGenre) = TmdbCatalog(
        "$type:genre:${genre.id}", genre.name, type, TmdbCatalog.Source.DISCOVER,
        params = mapOf("with_genres" to genre.id.toString(), "sort_by" to "popularity.desc"),
    )
}
