package com.caribbeanpr.app

import android.content.Context
import android.content.Intent
import com.caribbeanpr.core.Core
import com.caribbeanpr.core.Outcome
import com.caribbeanpr.core.UserFacingException
import com.caribbeanpr.core.data.ChannelEntity
import com.caribbeanpr.core.data.ContentKind
import com.caribbeanpr.core.data.HistoryEntity
import com.caribbeanpr.core.getOrNull
import com.caribbeanpr.core.outcome
import com.caribbeanpr.core.settings.SettingsKeys
import com.caribbeanpr.iptv.XtreamClient
import com.caribbeanpr.player.PlayerActivity
import com.caribbeanpr.torbox.TbFile
import com.caribbeanpr.torbox.TbTorrent

/**
 * Lanza el reproductor. Guarda en el historial una referencia (no la URL final, que
 * puede contener credenciales o caducar) y la resuelve de nuevo cada vez.
 */
class Playback(private val context: Context, private val container: AppContainer) {

    suspend fun playChannel(channel: ChannelEntity): Outcome<Unit> = outcome("play.channel") {
        val url = container.iptv.resolve(channel.playlistId, channel.streamUrl)
        val key = "ch:${channel.playlistId}:${channel.streamUrl}"
        remember(key, channel.name, channel.logo, channel.playlistId, channel.streamUrl, channel.kind)
        if (channel.kind == ContentKind.LIVE) Core.settings.set(SettingsKeys.LAST_CHANNEL, channel.id)
        launch(url, channel.name, key, live = channel.kind == ContentKind.LIVE)
    }

    suspend fun playEpisode(playlistId: Long, episode: XtreamClient.Episode, seriesTitle: String, poster: String?): Outcome<Unit> =
        outcome("play.episode") {
            val ref = container.iptv.episodeRef(episode)
            val url = container.iptv.resolve(playlistId, ref)
            val title = "$seriesTitle · T${episode.season} E${episode.number}"
            val key = "ep:$playlistId:${episode.id}"
            remember(key, title, poster ?: episode.image, playlistId, ref, ContentKind.SERIES)
            launch(url, title, key, live = false)
        }

    suspend fun playTorBox(torrent: TbTorrent, file: TbFile): Outcome<Unit> = outcome("play.torbox") {
        val url = container.torbox.streamUrl(torrent.id, file.id).getOrNull()
            ?: throw UserFacingException("TorBox no entregó el enlace. Comprueba que la descarga terminó.")
        val ref = "torbox:${torrent.id}:${file.id}"
        remember(ref, file.displayName, null, null, ref, ContentKind.MOVIE)
        launch(url, file.displayName, ref, live = false)
    }

    suspend fun playRealDebrid(link: String, title: String?): Outcome<Unit> = outcome("play.rd") {
        val unrestricted = when (val r = container.realDebrid.unrestrict(link)) {
            is Outcome.Ok -> r.value
            is Outcome.Err -> throw UserFacingException(r.message)
        }
        val name = title ?: unrestricted.filename ?: "Real-Debrid"
        val ref = "rd:$link"
        remember(ref, name, null, null, ref, ContentKind.MOVIE)
        launch(unrestricted.download, name, ref, live = false)
    }

    suspend fun playHistory(item: HistoryEntity): Outcome<Unit> = outcome("play.history") {
        val ref = item.ref
        val url = when {
            ref.startsWith("torbox:") -> {
                val parts = ref.split(":")
                container.torbox.streamUrl(parts[1].toLong(), parts[2].toLong()).getOrNull()
                    ?: throw UserFacingException("TorBox no entregó el enlace")
            }
            ref.startsWith("rd:") -> when (val r = container.realDebrid.unrestrict(ref.removePrefix("rd:"))) {
                is Outcome.Ok -> r.value.download
                is Outcome.Err -> throw UserFacingException(r.message)
            }
            else -> container.iptv.resolve(item.playlistId, ref)
        }
        Core.db.historyDao().upsert(item.copy(lastPlayed = System.currentTimeMillis()))
        launch(url, item.title, item.key, live = item.kind == ContentKind.LIVE)
    }

    private suspend fun remember(key: String, title: String, poster: String?, playlistId: Long?, ref: String, kind: String) {
        val dao = Core.db.historyDao()
        val existing = dao.get(key)
        dao.upsert(
            HistoryEntity(
                key = key,
                title = title,
                poster = poster,
                playlistId = playlistId,
                ref = ref,
                kind = kind,
                position = existing?.position ?: 0,
                duration = existing?.duration ?: 0,
                lastPlayed = System.currentTimeMillis(),
            )
        )
    }

    private fun launch(url: String, title: String, key: String?, live: Boolean) {
        context.startActivity(PlayerActivity.intent(context, url, title, key, live).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
