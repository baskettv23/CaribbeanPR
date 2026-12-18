package com.caribbeanpr.tmdb

import com.caribbeanpr.core.Network
import com.caribbeanpr.core.Outcome
import com.caribbeanpr.core.UserFacingException
import com.caribbeanpr.core.outcome
import com.caribbeanpr.core.security.SecureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class OmdbRating(@SerialName("Source") val source: String = "", @SerialName("Value") val value: String = "")

@Serializable
data class OmdbResponse(
    @SerialName("Response") val response: String = "False",
    @SerialName("Error") val error: String? = null,
    @SerialName("imdbRating") val imdbRating: String? = null,
    @SerialName("imdbVotes") val imdbVotes: String? = null,
    @SerialName("Metascore") val metascore: String? = null,
    @SerialName("Ratings") val ratings: List<OmdbRating> = emptyList(),
)

/** Calificaciones externas: IMDb, Rotten Tomatoes (Tomatómetro) y Metacritic. */
data class ExternalRatings(val imdb: Double?, val imdbVotes: String?, val rottenTomatoes: Int?, val metacritic: Int?)

/**
 * Rotten Tomatoes, IMDb y Metacritic vía OMDb (clave gratuita del usuario) y pósters
 * con calificaciones de RatingPosterDB (RPDB). Sin clave propia se usa la clave
 * gratuita pública de RPDB.
 */
class RatingsRepository(private val secure: SecureStore, private val http: OkHttpClient) {
    private val cache = ConcurrentHashMap<String, ExternalRatings>()

    fun hasOmdb() = !secure.get(SecureStore.Keys.OMDB).isNullOrBlank()
    fun saveOmdb(key: String?) {
        secure.put(SecureStore.Keys.OMDB, key?.trim())
        cache.clear()
    }

    fun hasOwnRpdbKey() = !secure.get(SecureStore.Keys.RPDB).isNullOrBlank()
    fun saveRpdb(key: String?) = secure.put(SecureStore.Keys.RPDB, key?.trim())
    fun rpdbKey(): String = secure.get(SecureStore.Keys.RPDB)?.takeIf { it.isNotBlank() } ?: FREE_RPDB_KEY

    suspend fun ratings(imdbId: String): Outcome<ExternalRatings> = outcome("ratings.omdb") {
        val key = secure.get(SecureStore.Keys.OMDB)
        if (key.isNullOrBlank()) throw UserFacingException("Añade tu clave de OMDb en Ajustes › Cuentas para ver Rotten Tomatoes")
        cache[imdbId] ?: withContext(Dispatchers.IO) {
            val url = "https://www.omdbapi.com/".toHttpUrl().newBuilder()
                .addQueryParameter("i", imdbId)
                .addQueryParameter("apikey", key)
                .addQueryParameter("tomatoes", "true")
                .build()
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (r.code == 401) throw UserFacingException("Clave de OMDb no válida")
                if (!r.isSuccessful) throw UserFacingException("OMDb respondió ${r.code}")
                val body = Network.json.decodeFromString(OmdbResponse.serializer(), r.body?.string().orEmpty())
                if (body.response != "True") throw UserFacingException(body.error ?: "OMDb no tiene este título")
                toRatings(body).also { cache[imdbId] = it }
            }
        }
    }

    suspend fun validateOmdb(): Outcome<ExternalRatings> = ratings("tt0111161")

    companion object {
        const val FREE_RPDB_KEY = "t0-free-rpdb"

        fun toRatings(o: OmdbResponse) = ExternalRatings(
            imdb = o.imdbRating?.toDoubleOrNull(),
            imdbVotes = o.imdbVotes?.takeIf { it != "N/A" },
            rottenTomatoes = o.ratings.firstOrNull { it.source == "Rotten Tomatoes" }?.value?.removeSuffix("%")?.toIntOrNull(),
            metacritic = o.metascore?.toIntOrNull()
                ?: o.ratings.firstOrNull { it.source == "Metacritic" }?.value?.substringBefore('/')?.toIntOrNull(),
        )

        /** Póster RPDB por id de TMDB (fallback=true devuelve el póster normal si no hay versión con notas). */
        fun rpdbPoster(key: String, type: String, tmdbId: Long): String =
            "https://api.ratingposterdb.com/$key/tmdb/poster-default/${if (type == "tv") "series" else "movie"}-$tmdbId.jpg?fallback=true"
    }
}
