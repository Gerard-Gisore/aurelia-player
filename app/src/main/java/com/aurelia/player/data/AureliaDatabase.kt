package com.aurelia.player.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackStatsDao {
    @Query("SELECT * FROM track_stats")
    fun observeAll(): Flow<List<TrackStatsEntity>>

    @Query("SELECT * FROM track_stats WHERE trackId = :id")
    suspend fun get(id: Long): TrackStatsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TrackStatsEntity)
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<PlaylistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(playlist: PlaylistEntity): Long

    @Delete
    suspend fun delete(playlist: PlaylistEntity)
}

@Database(
    entities = [TrackStatsEntity::class, PlaylistEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AureliaDatabase : RoomDatabase() {
    abstract fun trackStatsDao(): TrackStatsDao
    abstract fun playlistDao(): PlaylistDao
}
