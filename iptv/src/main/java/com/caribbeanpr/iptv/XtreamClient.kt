package com.caribbeanpr.iptv

import com.caribbeanpr.core.Network
import com.caribbeanpr.core.UserFacingException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** Cliente de la API Xtream Codes (player_api.php). */
class XtreamClient(private val http: OkHttpClient) {

    data class Account(val status: String?, val expiresAt: Long?, val maxConnections: String?)

    data class Episode(
        val id: String,
        val title: String,
        val season: Int,
        val number: Int,
        val extension: String,
        val plot: String?,
        val image: String?,
    )

    suspend fun login(server: String, user: String, pass: String): Account {
        val root = get(server, user, pass, emptyMap()) as? JsonObject
            ?: throw UserFacingException("Respuesta Xtream no válida")
        val info = root["user_info"] as? JsonObject ?: throw UserFacingException("Respuesta Xtream no válida")
        if (info.str("auth") == "0") throw UserFacingException("Usuario o contraseña Xtream incorrectos")
        return Account(
            status = info.str("status"),
            expiresAt = info.str("exp_date")?.toLongOrNull()?.times(1000),
            maxConnections = info.str("max_connections"),
        )
    }

    suspend fun categories(server: String, user: String, pass: String, action: String): Map<String, String> =
        get(server, user, pass, mapOf("action" to action)).asArray()
            .mapNotNull { it as? JsonObject }
            .associate { (it.str("category_id") ?: "") to (it.str("category_name") ?: M3uParser.DEFAULT_GROUP) }

    suspend fun streams(server: String, user: String, pass: String, action: String): List<JsonObject> =
        get(server, user, pass, mapOf("action" to action)).asArray().mapNotNull { it as? JsonObject }

    suspend fun seriesInfo(server: String, user: String, pass: String, seriesId: String): List<Episode> {
        val root = get(server, user, pass, mapOf("action" to "get_series_info", "series_id" to seriesId)) as? JsonObject
            ?: return emptyList()
        val out = mutableListOf<Episode>()
        when (val episodes = root["episodes"]) {
            is JsonObject -> episodes.forEach { (seasonKey, list) ->
                (list as? JsonArray)?.forEach { e -> (e as? JsonObject)?.let { out += episode(it, seasonKey.toIntOrNull() ?: 0) } }
            }
            is JsonArray -> episodes.forEach { list ->
                (list as? JsonArray)?.forEach { e -> (e as? JsonObject)?.let { out += episode(it, 0) } }
            }
            else -> Unit
        }
        return out.sortedWith(compareBy({ it.season }, { it.number }))
    }

    private fun episode(o: JsonObject, seasonFallback: Int): Episode {
        val number = o.str("episode_num")?.toIntOrNull() ?: 0
        val info = o["info"] as? JsonObject
        return Episode(
            id = o.str("id") ?: "",
            title = o.str("title") ?: "Episodio $number",
            season = o.str("season")?.toIntOrNull() ?: seasonFallback,
            number = number,
            extension = o.str("container_extension") ?: "mp4",
            plot = info?.str("plot"),
            image = info?.str("movie_image"),
        )
    }

    private suspend fun get(server: String, user: String, pass: String, params: Map<String, String>): JsonElement =
        withContext(Dispatchers.IO) {
            val base = normalize(server).toHttpUrlOrNull() ?: throw UserFacingException("URL del servidor no válida")
            val url = base.newBuilder()
                .addPathSegment("player_api.php")
                .addQueryParameter("username", user)
                .addQueryParameter("password", pass)
                .apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }
                .build()
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) throw UserFacingException("El servidor Xtream respondió ${r.code}")
                val text = r.body?.string().orEmpty()
                if (text.isBlank()) JsonArray(emptyList()) else Network.json.parseToJsonElement(text)
            }
        }

    companion object {
        /** Limpia la URL del servidor: añade http:// y quita rutas copiadas por error. */
        fun normalize(server: String): String {
            var s = server.trim()
            if (!s.startsWith("http://") && !s.startsWith("https://")) s = "http://$s"
            s = s.substringBefore("/player_api.php").substringBefore("/get.php").substringBefore("/xmltv.php")
            return s.trimEnd('/')
        }

        fun epgUrl(server: String, user: String, pass: String): String? =
            normalize(server).toHttpUrlOrNull()?.newBuilder()
                ?.addPathSegment("xmltv.php")
                ?.addQueryParameter("username", user)
                ?.addQueryParameter("password", pass)
                ?.build()?.toString()
    }
}

internal fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }

private fun JsonElement.asArray(): JsonArray = this as? JsonArray ?: JsonArray(emptyList())
