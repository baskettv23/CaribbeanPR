package com.caribbeanpr.core.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY name")
    fun observeAll(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists ORDER BY name")
    suspend fun getAll(): List<PlaylistEntity>

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun get(id: Long): PlaylistEntity?

    @Insert
    suspend fun insert(playlist: PlaylistEntity): Long

    @Update
    suspend fun update(playlist: PlaylistEntity)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COUNT(*) FROM playlists")
    suspend fun count(): Int
}

@Dao
interface ChannelDao {
    @Insert
    suspend fun insertAll(items: List<ChannelEntity>)

    @Query("DELETE FROM channels WHERE playlistId = :playlistId")
    suspend fun deleteForPlaylist(playlistId: Long)

    @Query("SELECT streamUrl FROM channels WHERE playlistId = :playlistId AND favorite = 1")
    suspend fun favoriteUrls(playlistId: Long): List<String>

    @Query("SELECT DISTINCT groupTitle FROM channels WHERE kind = :kind ORDER BY groupTitle")
    fun groups(kind: String): Flow<List<String>>

    @Query("SELECT * FROM channels WHERE kind = :kind AND groupTitle = :group ORDER BY sortIndex LIMIT 5000")
    fun byGroup(kind: String, group: String): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE name LIKE '%' || :query || '%' ORDER BY kind, name LIMIT 300")
    fun search(query: String): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE kind = :kind AND name LIKE '%' || :query || '%' ORDER BY name LIMIT 50")
    suspend fun findByName(kind: String, query: String): List<ChannelEntity>

    @Query("SELECT * FROM channels WHERE favorite = 1 ORDER BY kind, name")
    fun favorites(): Flow<List<ChannelEntity>>

    @Query("UPDATE channels SET favorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("SELECT * FROM channels WHERE id = :id")
    suspend fun get(id: Long): ChannelEntity?

    @Query("SELECT COUNT(*) FROM channels")
    suspend fun count(): Int

    @Query("SELECT DISTINCT LOWER(tvgId) FROM channels WHERE tvgId IS NOT NULL AND tvgId != ''")
    suspend fun tvgIds(): List<String>
}

@Dao
interface EpgDao {
    @Insert
    suspend fun insertAll(items: List<EpgProgramEntity>)

    @Query("DELETE FROM epg")
    suspend fun clear()

    @Query("SELECT * FROM epg WHERE channelKey = :key AND stop > :now ORDER BY start LIMIT 2")
    suspend fun nowNext(key: String, now: Long): List<EpgProgramEntity>

    @Query("SELECT * FROM epg WHERE start <= :now AND stop > :now")
    fun observeNow(now: Long): Flow<List<EpgProgramEntity>>

    @Query("SELECT COUNT(*) FROM epg")
    suspend fun count(): Int
}

@Dao
interface HistoryDao {
    @Upsert
    suspend fun upsert(item: HistoryEntity)

    @Query("SELECT * FROM history ORDER BY lastPlayed DESC LIMIT 100")
    fun observeRecent(): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE `key` = :key")
    suspend fun get(key: String): HistoryEntity?

    @Query("UPDATE history SET position = :position, duration = :duration, lastPlayed = :now WHERE `key` = :key")
    suspend fun updateProgress(key: String, position: Long, duration: Long, now: Long)

    @Query("DELETE FROM history WHERE `key` = :key")
    suspend fun delete(key: String)

    @Query("DELETE FROM history")
    suspend fun clear()

    @Query("SELECT COUNT(*) FROM history")
    suspend fun count(): Int
}
