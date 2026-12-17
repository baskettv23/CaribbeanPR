package com.caribbeanpr.iptv

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.caribbeanpr.core.Core
import com.caribbeanpr.core.ErrorLog
import com.caribbeanpr.core.Network
import com.caribbeanpr.core.Outcome
import com.caribbeanpr.core.UserFacingException
import com.caribbeanpr.core.data.AppDatabase
import com.caribbeanpr.core.data.ChannelEntity
import com.caribbeanpr.core.data.ContentKind
import com.caribbeanpr.core.data.EpgProgramEntity
import com.caribbeanpr.core.data.PlaylistEntity
import com.caribbeanpr.core.data.PlaylistType
import com.caribbeanpr.core.friendlyMessage
import com.caribbeanpr.core.outcome
import com.caribbeanpr.core.security.SecureStore
import com.caribbeanpr.core.settings.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.InputStream

/** Gestión de listas IPTV: alta, edición, actualización, EPG y resolución de URLs de reproducción. */
class IptvRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val http: OkHttpClient,
    private val secure: SecureStore,
    private val settings: SettingsRepository,
) {
    private val xtream = XtreamClient(http)

    val playlists: Flow<List<PlaylistEntity>> = db.playlistDao().observeAll()

    fun nowPlaying(): Flow<Map<String, String>> =
        db.epgDao().observeNow(System.currentTimeMillis()).map { list -> list.associate { it.channelKey to it.title } }

    suspend fun nowNext(tvgId: String?): List<EpgProgramEntity> =
        if (tvgId.isNullOrBlank()) emptyList() else db.epgDao().nowNext(tvgId.lowercase(), System.currentTimeMillis())

    suspend fun setFavorite(channel: ChannelEntity, favorite: Boolean) =
        db.channelDao().setFavorite(channel.id, favorite)

    // ---------- Alta y edición ----------

    suspend fun addM3u(name: String, url: String, epgUrl: String?): Outcome<Int> = outcome("iptv.addM3u") {
        val clean = url.trim()
        if (!isValidSource(clean)) throw UserFacingException("La URL debe empezar con http:// o https://")
        val id = db.playlistDao().insert(
            PlaylistEntity(
                name = name.trim().ifEmpty { "Lista M3U" },
                type = PlaylistType.M3U,
                url = clean,
                epgUrl = epgUrl?.trim()?.ifEmpty { null },
            )
        )
        when (val r = refresh(id)) {
            is Outcome.Ok -> r.value
            is Outcome.Err -> throw UserFacingException("Lista guardada, pero no se pudo cargar: ${r.message}")
        }
    }

    suspend fun addXtream(name: String, server: String, user: String, pass: String, epgUrl: String?): Outcome<Int> =
        outcome("iptv.addXtream") {
            if (server.isBlank() || user.isBlank() || pass.isBlank()) throw UserFacingException("Completa servidor, usuario y contraseña")
            xtream.login(server, user.trim(), pass)
            val id = db.playlistDao().insert(
                PlaylistEntity(
                    name = name.trim().ifEmpty { "Xtream" },
                    type = PlaylistType.XTREAM,
                    url = XtreamClient.normalize(server),
                    username = user.trim(),
                    epgUrl = epgUrl?.trim()?.ifEmpty { null },
                )
            )
            secure.put(SecureStore.Keys.xtream(id), pass)
            when (val r = refresh(id)) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> throw UserFacingException("Cuenta guardada, pero no se pudo cargar: ${r.message}")
            }
        }

    suspend fun update(playlist: PlaylistEntity, newPassword: String?): Outcome<Unit> = outcome("iptv.update") {
        if (playlist.type == PlaylistType.M3U && !isValidSource(playlist.url)) throw UserFacingException("URL no válida")
        val fixed = if (playlist.type == PlaylistType.XTREAM) playlist.copy(url = XtreamClient.normalize(playlist.url)) else playlist
        if (!newPassword.isNullOrBlank()) secure.put(SecureStore.Keys.xtream(playlist.id), newPassword)
        db.playlistDao().update(fixed)
    }

    suspend fun delete(id: Long): Outcome<Unit> = outcome("iptv.delete") {
        db.withTransaction {
            db.channelDao().deleteForPlaylist(id)
            db.playlistDao().delete(id)
        }
        secure.put(SecureStore.Keys.xtream(id), null)
    }

    // ---------- Actualización ----------

    suspend fun refreshAll(onlyAuto: Boolean = false): List<Pair<String, Outcome<Int>>> =
        db.playlistDao().getAll().filter { !onlyAuto || it.autoUpdate }.map { it.name to refresh(it.id) }

    suspend fun refresh(id: Long): Outcome<Int> = outcome("iptv.refresh") {
        val p = db.playlistDao().get(id) ?: throw UserFacingException("Lista no encontrada")
        try {
            val (items, headerEpg) = withContext(Dispatchers.IO) {
                if (p.type == PlaylistType.XTREAM) loadXtream(p) else loadM3u(p)
            }
            val favorites = db.channelDao().favoriteUrls(id).toHashSet()
            val entities = items.map { if (it.streamUrl in favorites) it.copy(favorite = true) else it }
            db.withTransaction {
                db.channelDao().deleteForPlaylist(id)
                entities.chunked(500).forEach { db.channelDao().insertAll(it) }
            }
            db.playlistDao().update(
                p.copy(
                    lastUpdated = System.currentTimeMillis(),
                    channelCount = entities.size,
                    lastError = null,
                    epgUrl = p.epgUrl ?: headerEpg,
                )
            )
            entities.size
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            db.playlistDao().update(p.copy(lastError = friendlyMessage(e)))
            throw e
        }
    }

    private suspend fun loadM3u(p: PlaylistEntity): Pair<List<ChannelEntity>, String?> {
        var headerEpg: String? = null
        val list = ArrayList<ChannelEntity>()
        openStream(p.url).bufferedReader().use { reader ->
            M3uParser.parse(reader.lineSequence()) { h -> if (headerEpg == null) headerEpg = h.epgUrl }
                .forEachIndexed { i, e ->
                    list += ChannelEntity(
                        playlistId = p.id,
                        name = e.name,
                        logo = e.logo,
                        groupTitle = e.group,
                        streamUrl = e.url,
                        kind = M3uParser.inferKind(e.group, e.url),
                        tvgId = e.tvgId,
                        sortIndex = i,
                    )
                }
        }
        if (list.isEmpty()) throw UserFacingException("La lista está vacía o no es un M3U válido")
        return list to headerEpg
    }

    private suspend fun loadXtream(p: PlaylistEntity): Pair<List<ChannelEntity>, String?> {
        val user = p.username ?: throw UserFacingException("Falta el usuario de Xtream")
        val pass = secure.get(SecureStore.Keys.xtream(p.id)) ?: throw UserFacingException("Falta la contraseña de Xtream. Edita la lista.")
        val server = p.url
        val list = ArrayList<ChannelEntity>()
        var index = 0

        val liveCats = xtream.categories(server, user, pass, "get_live_categories")
        xtream.streams(server, user, pass, "get_live_streams").forEach { o ->
            val id = o.str("stream_id") ?: return@forEach
            list += ChannelEntity(
                playlistId = p.id,
                name = o.str("name") ?: "Canal $id",
                logo = o.str("stream_icon"),
                groupTitle = liveCats[o.str("category_id")] ?: M3uParser.DEFAULT_GROUP,
                streamUrl = "xtream:live:$id:ts",
                kind = ContentKind.LIVE,
                tvgId = o.str("epg_channel_id"),
                sortIndex = index++,
            )
        }
        val vodCats = xtream.categories(server, user, pass, "get_vod_categories")
        xtream.streams(server, user, pass, "get_vod_streams").forEach { o ->
            val id = o.str("stream_id") ?: return@forEach
            list += ChannelEntity(
                playlistId = p.id,
                name = o.str("name") ?: "Película $id",
                logo = o.str("stream_icon"),
                groupTitle = vodCats[o.str("category_id")] ?: M3uParser.DEFAULT_GROUP,
                streamUrl = "xtream:movie:$id:${o.str("container_extension") ?: "mp4"}",
                kind = ContentKind.MOVIE,
                tvgId = null,
                sortIndex = index++,
            )
        }
        val seriesCats = xtream.categories(server, user, pass, "get_series_categories")
        xtream.streams(server, user, pass, "get_series").forEach { o ->
            val id = o.str("series_id") ?: return@forEach
            list += ChannelEntity(
                playlistId = p.id,
                name = o.str("name") ?: "Serie $id",
                logo = o.str("cover"),
                groupTitle = seriesCats[o.str("category_id")] ?: M3uParser.DEFAULT_GROUP,
                streamUrl = "xtream:series:$id",
                kind = ContentKind.SERIES,
                tvgId = null,
                sortIndex = index++,
            )
        }
        if (list.isEmpty()) throw UserFacingException("La cuenta Xtream no tiene contenido")
        return list to null
    }

    // ---------- EPG ----------

    suspend fun refreshEpg(): Outcome<Int> = outcome("iptv.epg") {
        val keys = db.channelDao().tvgIds().toHashSet()
        if (keys.isEmpty()) throw UserFacingException("Tus listas no tienen identificadores de guía (tvg-id)")
        val sources = db.playlistDao().getAll().mapNotNull { p ->
            p.epgUrl?.takeIf { it.isNotBlank() } ?: if (p.type == PlaylistType.XTREAM) xtreamEpg(p) else null
        }.distinct()
        if (sources.isEmpty()) throw UserFacingException("No hay ninguna guía EPG configurada")
        val now = System.currentTimeMillis()
        val from = now - 6 * HOUR
        val to = now + 48 * HOUR
        val programs = ArrayList<EpgProgramEntity>()
        var failures = 0
        withContext(Dispatchers.IO) {
            sources.forEach { src ->
                try {
                    openStream(src).use { input -> XmltvParser.parse(input, keys, from, to) { programs += it } }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    failures++
                    ErrorLog.record("iptv.epg.source", e)
                }
            }
        }
        if (programs.isEmpty() && failures > 0) throw UserFacingException("No se pudo descargar la guía EPG")
        db.withTransaction {
            db.epgDao().clear()
            programs.chunked(1000).forEach { db.epgDao().insertAll(it) }
        }
        programs.size
    }

    private fun xtreamEpg(p: PlaylistEntity): String? {
        val user = p.username ?: return null
        val pass = secure.get(SecureStore.Keys.xtream(p.id)) ?: return null
        return XtreamClient.epgUrl(p.url, user, pass)
    }

    // ---------- Reproducción ----------

    /** Convierte una referencia guardada en una URL reproducible. */
    suspend fun resolve(playlistId: Long?, ref: String): String {
        if (!ref.startsWith("xtream:")) return ref
        val p = playlistId?.let { db.playlistDao().get(it) } ?: throw UserFacingException("La lista de este contenido ya no existe")
        val user = p.username ?: throw UserFacingException("Falta el usuario de Xtream")
        val pass = secure.get(SecureStore.Keys.xtream(p.id)) ?: throw UserFacingException("Falta la contraseña de Xtream")
        val parts = ref.split(":")
        val base = XtreamClient.normalize(p.url)
        val u = Uri.encode(user)
        val pw = Uri.encode(pass)
        return when (parts.getOrNull(1)) {
            "live" -> "$base/live/$u/$pw/${parts[2]}.${parts.getOrElse(3) { "ts" }}"
            "movie" -> "$base/movie/$u/$pw/${parts[2]}.${parts.getOrElse(3) { "mp4" }}"
            "episode" -> "$base/series/$u/$pw/${parts[2]}.${parts.getOrElse(3) { "mp4" }}"
            "series" -> throw UserFacingException("Es una serie: abre la ficha para elegir episodio")
            else -> throw UserFacingException("Referencia de contenido desconocida")
        }
    }

    suspend fun episodes(playlistId: Long, seriesId: String): Outcome<List<XtreamClient.Episode>> = outcome("iptv.episodes") {
        val p = db.playlistDao().get(playlistId) ?: throw UserFacingException("La lista ya no existe")
        val user = p.username ?: throw UserFacingException("Falta el usuario de Xtream")
        val pass = secure.get(SecureStore.Keys.xtream(p.id)) ?: throw UserFacingException("Falta la contraseña de Xtream")
        xtream.seriesInfo(p.url, user, pass, seriesId).ifEmpty { throw UserFacingException("Esta serie no tiene episodios") }
    }

    fun episodeRef(e: XtreamClient.Episode) = "xtream:episode:${e.id}:${e.extension}"

    /** Comprobación rápida para el diagnóstico de conexiones. */
    suspend fun check(p: PlaylistEntity): Outcome<String> = outcome("iptv.check") {
        if (p.type == PlaylistType.XTREAM) {
            val pass = secure.get(SecureStore.Keys.xtream(p.id)) ?: throw UserFacingException("Falta la contraseña")
            val acc = xtream.login(p.url, p.username.orEmpty(), pass)
            "Cuenta ${acc.status ?: "activa"}" + (acc.maxConnections?.let { " · $it conexiones" } ?: "")
        } else {
            withContext(Dispatchers.IO) { openStream(p.url).close() }
            "Accesible"
        }
    }

    private suspend fun openStream(url: String): InputStream {
        if (url.startsWith("content://") || url.startsWith("file://")) {
            val input = context.contentResolver.openInputStream(Uri.parse(url))
                ?: throw UserFacingException("No se pudo abrir el archivo")
            return Network.maybeGunzip(input)
        }
        val userAgent = settings.current().userAgent
        val response = http.newCall(Request.Builder().url(url).header("User-Agent", userAgent).build()).execute()
        if (!response.isSuccessful) {
            response.close()
            throw UserFacingException("El servidor respondió ${response.code}")
        }
        val body = response.body ?: throw UserFacingException("Respuesta vacía")
        return Network.maybeGunzip(body.byteStream())
    }

    private fun isValidSource(url: String) =
        url.startsWith("http://") || url.startsWith("https://") || url.startsWith("content://") || url.startsWith("file://")

    companion object {
        private const val HOUR = 3_600_000L

        fun fromCore(context: Context) =
            IptvRepository(context.applicationContext, Core.db, Core.http, Core.secure, Core.settings)
    }
}
