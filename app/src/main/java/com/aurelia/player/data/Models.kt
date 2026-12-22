package com.aurelia.player.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "track_stats")
data class TrackStatsEntity(
    @PrimaryKey val trackId: Long,
    val isFavorite: Boolean = false,
    val playCount: Int = 0,
    val lastPlayedAt: Long = 0L,
    val cachedLyrics: String? = null
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val category: String = "user",
    val trackIdsCsv: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

data class Track(
    val id: Long,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val genre: String,
    val year: Int,
    val durationMs: Long,
    val folder: String,
    val mimeType: String,
    val dateAdded: Long,
    val sizeBytes: Long,
    val isFavorite: Boolean = false,
    val playCount: Int = 0,
    val lastPlayedAt: Long = 0L
)

enum class GlassProfile(val label: String, val refractionStrength: Float, val blurRadius: Float) {
    MAXIMUM("Maximum", 1.0f, 26f),
    BALANCED("Balanced", 0.55f, 16f),
    PERFORMANCE("Performance", 0.0f, 0f)
}

enum class SortOrder(val label: String) {
    RECENT("Recently Added"),
    TITLE("Title A–Z"),
    ARTIST("Artist"),
    ALBUM("Album"),
    DURATION("Duration"),
    PLAYS("Most Played")
}

data class EqSettings(
    val enabled: Boolean = true,
    val presetName: String = "Flat",
    val bandsMb: List<Int> = List(5) { 0 },
    val bassBoostStrength: Int = 0,
    val virtualizerStrength: Int = 0,
    val preampMb: Int = 0,
    val reverbPreset: Int = 0
)

data class AiMessage(
    val id: Long = System.nanoTime(),
    val isUser: Boolean,
    val text: String,
    val recommendedIds: List<Long> = emptyList(),
    val suggestedPlaylistName: String? = null
)
