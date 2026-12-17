package com.caribbeanpr.core.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object ContentKind {
    const val LIVE = "LIVE"
    const val MOVIE = "MOVIE"
    const val SERIES = "SERIES"

    fun label(kind: String) = when (kind) {
        LIVE -> "TV en directo"
        MOVIE -> "Película"
        SERIES -> "Serie"
        else -> kind
    }
}

object PlaylistType {
    const val M3U = "M3U"
    const val XTREAM = "XTREAM"
}

/** Fuente IPTV del usuario. La contraseña de Xtream vive cifrada en SecureStore, nunca aquí. */
@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: String,
    val url: String,
    val username: String? = null,
    val epgUrl: String? = null,
    val autoUpdate: Boolean = true,
    val lastUpdated: Long = 0,
    val channelCount: Int = 0,
    val lastError: String? = null,
)

/**
 * Canal, película o serie de una lista. Para Xtream, [streamUrl] es una referencia
 * (xtream:live:ID:ext) que se convierte en URL real solo al reproducir.
 */
@Entity(
    tableName = "channels",
    indices = [Index("playlistId"), Index("groupTitle"), Index("kind"), Index("tvgId")],
)
data class ChannelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val name: String,
    val logo: String?,
    val groupTitle: String,
    val streamUrl: String,
    val kind: String,
    val tvgId: String?,
    val favorite: Boolean = false,
    val sortIndex: Int = 0,
)

@Entity(tableName = "epg", indices = [Index(value = ["channelKey", "start"])])
data class EpgProgramEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val channelKey: String,
    val start: Long,
    val stop: Long,
    val title: String,
    val description: String?,
)

/** Historial y "continuar viendo". [ref] se resuelve de nuevo al reproducir (los enlaces caducan). */
@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey val key: String,
    val title: String,
    val poster: String?,
    val playlistId: Long?,
    val ref: String,
    val kind: String,
    val position: Long = 0,
    val duration: Long = 0,
    val lastPlayed: Long = System.currentTimeMillis(),
)
