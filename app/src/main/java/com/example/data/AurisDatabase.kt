package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.model.ArtistRef
import com.example.model.SourceOrigin
import com.example.model.Track
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artistName: String,
    val artistId: String?,
    val albumId: String?,
    val albumTitle: String?,
    val artworkUrl: String?,
    val durationMs: Long,
    val source: String,
    val localUri: String?,
    val localFolder: String?,
    val isExplicit: Boolean,
) {
    fun toDomain(): Track = Track(
        id = id,
        title = title,
        artists = artistName.split(", ").filter { it.isNotBlank() }.mapIndexed { idx, name ->
            ArtistRef(id = if (idx == 0) artistId else null, name = name)
        }.ifEmpty { listOf(ArtistRef(artistId, "Unknown Artist")) },
        albumId = albumId,
        albumTitle = albumTitle,
        artworkUrl = artworkUrl,
        durationMs = durationMs,
        source = runCatching { SourceOrigin.valueOf(source) }.getOrDefault(SourceOrigin.YTMUSIC),
        localUri = localUri,
        localFolder = localFolder,
        isExplicit = isExplicit,
    )

    companion object {
        fun fromDomain(track: Track): TrackEntity = TrackEntity(
            id = track.id,
            title = track.title,
            artistName = track.artistText,
            artistId = track.primaryArtist?.id,
            albumId = track.albumId,
            albumTitle = track.albumTitle,
            artworkUrl = track.artworkUrl,
            durationMs = track.durationMs,
            source = track.source.name,
            localUri = track.localUri,
            localFolder = track.localFolder,
            isExplicit = track.isExplicit,
        )
    }
}

@Entity(tableName = "liked_tracks")
data class LikedTrackEntity(
    @PrimaryKey val trackId: String,
    val likedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val title: String,
    val note: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "position"],
    indices = [Index("playlistId"), Index("trackId")],
)
data class PlaylistTrackEntity(
    val playlistId: String,
    val trackId: String,
    val position: Int,
    val addedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "play_history", indices = [Index("playedAtMs"), Index("trackId")])
data class PlayHistoryEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0L,
    val trackId: String,
    val playedAtMs: Long = System.currentTimeMillis(),
    val listenedMs: Long = 0L,
)

@Entity(tableName = "saved_collections")
data class SavedCollectionEntity(
    @PrimaryKey val key: String, // "album:<id>", "artist:<id>", "playlist:<id>"
    val kind: String, // "ALBUM", "ARTIST", "PLAYLIST"
    val itemId: String,
    val title: String,
    val subtitle: String,
    val artworkUrl: String?,
    val savedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "recent_searches")
data class RecentSearchEntity(
    @PrimaryKey val query: String,
    val searchedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "saved_queue")
data class SavedQueueEntity(
    @PrimaryKey val position: Int,
    val trackId: String,
)

@Entity(tableName = "local_tracks")
data class LocalTrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artistName: String,
    val albumId: String?,
    val albumTitle: String?,
    val artworkUrl: String?,
    val durationMs: Long,
    val localUri: String,
    val localFolder: String?,
    val genre: String?,
    val addedAtMs: Long,
) {
    fun toDomain(): Track = Track(
        id = id,
        title = title,
        artists = listOf(ArtistRef(null, artistName.ifBlank { "Unknown Artist" })),
        albumId = albumId,
        albumTitle = albumTitle,
        artworkUrl = artworkUrl,
        durationMs = durationMs,
        source = SourceOrigin.LOCAL,
        localUri = localUri,
        localFolder = localFolder,
        genre = genre,
        addedAtMs = addedAtMs,
    )

    companion object {
        fun fromDomain(track: Track): LocalTrackEntity = LocalTrackEntity(
            id = track.id,
            title = track.title,
            artistName = track.artistText,
            albumId = track.albumId,
            albumTitle = track.albumTitle,
            artworkUrl = track.artworkUrl,
            durationMs = track.durationMs,
            localUri = track.localUri.orEmpty(),
            localFolder = track.localFolder,
            genre = track.genre,
            addedAtMs = track.addedAtMs,
        )
    }
}

@Dao
interface LocalTrackDao {
    @Query("SELECT * FROM local_tracks ORDER BY addedAtMs DESC")
    suspend fun getAll(): List<LocalTrackEntity>

    @Query("SELECT id FROM local_tracks")
    suspend fun getAllIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tracks: List<LocalTrackEntity>)

    @Query("DELETE FROM local_tracks WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM local_tracks")
    suspend fun clearAll()

    suspend fun deleteMissingIds(validIds: Set<String>) {
        if (validIds.isEmpty()) {
            clearAll()
            return
        }
        val stale = getAllIds().filterNot { it in validIds }
        if (stale.isEmpty()) return
        stale.chunked(500).forEach { chunk ->
            deleteByIds(chunk)
        }
    }
}

@Dao
interface AurisDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrack(track: TrackEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTracks(tracks: List<TrackEntity>)

    @Query("SELECT * FROM tracks WHERE id = :id LIMIT 1")
    suspend fun getTrack(id: String): TrackEntity?

    @Query("SELECT * FROM tracks")
    fun observeAllTracks(): Flow<List<TrackEntity>>

    // Likes
    @Query("""
        SELECT t.* FROM tracks t
        INNER JOIN liked_tracks l ON t.id = l.trackId
        ORDER BY l.likedAtMs DESC
    """)
    fun observeLikedTracks(): Flow<List<TrackEntity>>

    @Query("SELECT trackId FROM liked_tracks")
    fun observeLikedIds(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun likeTrack(entity: LikedTrackEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLikeIfAbsent(entity: LikedTrackEntity)

    @Query("DELETE FROM liked_tracks WHERE trackId = :trackId")
    suspend fun unlikeTrack(trackId: String)

    // Playlists
    @Query("SELECT * FROM playlists ORDER BY createdAtMs DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlist_tracks ORDER BY playlistId, position ASC")
    fun observeAllPlaylistEntries(): Flow<List<PlaylistTrackEntity>>

    @Query("""
        SELECT t.* FROM tracks t
        INNER JOIN playlist_tracks pt ON t.id = pt.trackId
        WHERE pt.playlistId = :playlistId
        ORDER BY pt.position ASC
    """)
    fun observePlaylistTracks(playlistId: String): Flow<List<TrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(playlist: PlaylistEntity)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylist(id: String)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun clearPlaylistTracks(playlistId: String)

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun maxPlaylistPosition(playlistId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistTrack(entry: PlaylistTrackEntity)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeTrackFromPlaylist(playlistId: String, trackId: String)

    // History
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entry: PlayHistoryEntity)

    @Query("SELECT COUNT(*) FROM play_history WHERE trackId = :trackId")
    suspend fun countHistoryForTrack(trackId: String): Int

    @Query("SELECT * FROM play_history ORDER BY playedAtMs DESC LIMIT 500")
    fun observeHistoryEntries(): Flow<List<PlayHistoryEntity>>

    @Query("""
        SELECT t.* FROM tracks t
        INNER JOIN (
            SELECT trackId, MAX(playedAtMs) AS lastPlayed
            FROM play_history
            GROUP BY trackId
        ) h ON t.id = h.trackId
        ORDER BY h.lastPlayed DESC
        LIMIT 40
    """)
    fun observeRecentTracks(): Flow<List<TrackEntity>>

    @Query("DELETE FROM play_history")
    suspend fun clearHistory()

    // Saved collections (albums / artists / external playlists)
    @Query("SELECT * FROM saved_collections WHERE kind = :kind ORDER BY savedAtMs DESC")
    fun observeSavedByKind(kind: String): Flow<List<SavedCollectionEntity>>

    @Query("SELECT `key` FROM saved_collections")
    fun observeSavedKeys(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSavedCollection(item: SavedCollectionEntity)

    @Query("DELETE FROM saved_collections WHERE `key` = :key")
    suspend fun deleteSavedCollection(key: String)

    // Recent searches
    @Query("SELECT * FROM recent_searches ORDER BY searchedAtMs DESC LIMIT 16")
    fun observeRecentSearches(): Flow<List<RecentSearchEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSearch(entry: RecentSearchEntity)

    @Query("DELETE FROM recent_searches WHERE `query` = :query")
    suspend fun deleteSearch(query: String)

    @Query("DELETE FROM recent_searches")
    suspend fun clearSearches()

    // Saved Queue
    @Query("""
        SELECT t.* FROM tracks t
        INNER JOIN saved_queue q ON t.id = q.trackId
        ORDER BY q.position ASC
    """)
    suspend fun loadSavedQueue(): List<TrackEntity>

    @Query("DELETE FROM saved_queue")
    suspend fun clearSavedQueue()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavedQueue(entries: List<SavedQueueEntity>)
}

@Database(
    entities = [
        TrackEntity::class,
        LikedTrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        PlayHistoryEntity::class,
        SavedCollectionEntity::class,
        RecentSearchEntity::class,
        SavedQueueEntity::class,
        LocalTrackEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class AurisDatabase : RoomDatabase() {
    abstract fun dao(): AurisDao
    abstract fun localTrackDao(): LocalTrackDao

    companion object {
        @Volatile
        private var instance: AurisDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_tracks` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artistName` TEXT NOT NULL,
                        `albumId` TEXT,
                        `albumTitle` TEXT,
                        `artworkUrl` TEXT,
                        `durationMs` INTEGER NOT NULL,
                        `localUri` TEXT NOT NULL,
                        `localFolder` TEXT,
                        `genre` TEXT,
                        `addedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
            }
        }

        fun get(context: Context): AurisDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AurisDatabase::class.java,
                    "auris_library.db",
                )
                    .addMigrations(MIGRATION_1_2)
                    // Do NOT enable destructive fallback: user playlists, likes, and history must never be wiped.
                    .build()
                    .also { instance = it }
            }
    }
}
