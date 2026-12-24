package com.aurelia.player.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton

data class PlayEventRecord(
    val trackId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    val listenedMs: Long,
    val timestamp: Long
)

data class ListeningStatsSummary(
    val totalListeningMs: Long = 0L,
    val todayListeningMs: Long = 0L,
    val weekListeningMs: Long = 0L,
    val monthListeningMs: Long = 0L,
    val totalPlays: Int = 0,
    val topArtists: List<Pair<String, Int>> = emptyList(),
    val topGenres: List<Pair<String, Int>> = emptyList(),
    val topSongs: List<Pair<String, Int>> = emptyList()
)

@Singleton
class ListeningStatsTracker @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val prefs by lazy { context.getSharedPreferences("aurelia_stats_v2", Context.MODE_PRIVATE) }
    private val _summary = MutableStateFlow(computeSummary(loadEvents()))
    val summary: StateFlow<ListeningStatsSummary> = _summary

    fun recordListen(track: Track, listenedMs: Long) {
        if (listenedMs < 25_000L && (track.durationMs <= 0L || listenedMs < track.durationMs / 2L)) return
        val events = loadEvents().toMutableList()
        events.add(
            PlayEventRecord(
                trackId = track.id,
                title = track.title,
                artist = track.artist,
                album = track.album,
                genre = track.genre,
                listenedMs = listenedMs.coerceAtMost(track.durationMs.coerceAtLeast(listenedMs)),
                timestamp = System.currentTimeMillis()
            )
        )
        val trimmed = events.takeLast(1500)
        saveEvents(trimmed)
        _summary.value = computeSummary(trimmed)
    }

    fun exportJson(): JSONArray = JSONArray().apply {
        loadEvents().forEach { e ->
            put(
                JSONObject()
                    .put("id", e.trackId)
                    .put("title", e.title)
                    .put("artist", e.artist)
                    .put("album", e.album)
                    .put("genre", e.genre)
                    .put("ms", e.listenedMs)
                    .put("ts", e.timestamp)
            )
        }
    }

    fun importJson(arr: JSONArray) {
        val existing = loadEvents().associateBy { "${it.trackId}_${it.timestamp}" }.toMutableMap()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val rec = PlayEventRecord(
                trackId = o.optLong("id"),
                title = o.optString("title"),
                artist = o.optString("artist"),
                album = o.optString("album"),
                genre = o.optString("genre"),
                listenedMs = o.optLong("ms"),
                timestamp = o.optLong("ts")
            )
            existing["${rec.trackId}_${rec.timestamp}"] = rec
        }
        val merged = existing.values.sortedBy { it.timestamp }.takeLast(1500)
        saveEvents(merged)
        _summary.value = computeSummary(merged)
    }

    private fun computeSummary(events: List<PlayEventRecord>): ListeningStatsSummary {
        if (events.isEmpty()) return ListeningStatsSummary()
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startOfDay = cal.timeInMillis
        val weekAgo = now - 7L * 24L * 60L * 60L * 1000L
        val monthAgo = now - 30L * 24L * 60L * 60L * 1000L

        return ListeningStatsSummary(
            totalListeningMs = events.sumOf { it.listenedMs },
            todayListeningMs = events.filter { it.timestamp >= startOfDay }.sumOf { it.listenedMs },
            weekListeningMs = events.filter { it.timestamp >= weekAgo }.sumOf { it.listenedMs },
            monthListeningMs = events.filter { it.timestamp >= monthAgo }.sumOf { it.listenedMs },
            totalPlays = events.size,
            topArtists = events.groupingBy { it.artist }.eachCount().entries.sortedByDescending { it.value }.take(6).map { it.key to it.value },
            topGenres = events.filter { it.genre.isNotBlank() && !it.genre.equals("Music", true) }
                .groupingBy { it.genre }.eachCount().entries.sortedByDescending { it.value }.take(6).map { it.key to it.value },
            topSongs = events.groupingBy { "${it.title} • ${it.artist}" }.eachCount().entries.sortedByDescending { it.value }.take(8).map { it.key to it.value }
        )
    }

    private fun saveEvents(events: List<PlayEventRecord>) {
        val arr = JSONArray()
        events.forEach { e ->
            arr.put(
                JSONObject()
                    .put("id", e.trackId)
                    .put("title", e.title)
                    .put("artist", e.artist)
                    .put("album", e.album)
                    .put("genre", e.genre)
                    .put("ms", e.listenedMs)
                    .put("ts", e.timestamp)
            )
        }
        prefs.edit().putString("events", arr.toString()).apply()
    }

    private fun loadEvents(): List<PlayEventRecord> = runCatching {
        val arr = JSONArray(prefs.getString("events", "[]").orEmpty())
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            PlayEventRecord(
                trackId = o.optLong("id"),
                title = o.optString("title"),
                artist = o.optString("artist"),
                album = o.optString("album"),
                genre = o.optString("genre"),
                listenedMs = o.optLong("ms"),
                timestamp = o.optLong("ts")
            )
        }
    }.getOrDefault(emptyList())
}
