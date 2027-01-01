package com.aurelia.player.media

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/** Searches plain YouTube (no YouTube Music needed) and remembers the pick, so preview and download agree. */
object TrackResolver {
    private val cache = ConcurrentHashMap<String, TrackMatcher.Match>()

    private fun key(artist: String, title: String) =
        "$artist $title".lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    fun cached(artist: String, title: String): TrackMatcher.Match? = cache[key(artist, title)]

    suspend fun find(context: Context, artist: String, title: String, expectedSec: Int = 0): TrackMatcher.Match? =
        withContext(Dispatchers.IO) {
            cached(artist, title) ?: runCatching {
                YoutubeDL.getInstance().init(context.applicationContext)
                val request = YoutubeDLRequest("ytsearch8:${"$artist $title".trim()} audio")
                    .addOption("--flat-playlist").addOption("-J").addOption("--force-ipv4")
                    .addOption("--socket-timeout", "15")
                val entries = JSONObject(YoutubeDL.getInstance().execute(request, null, null).out).getJSONArray("entries")
                val hits = (0 until entries.length()).map { i ->
                    val e = entries.getJSONObject(i)
                    TrackMatcher.Candidate(
                        e.optString("id"), e.optString("title"),
                        e.optString("channel").ifBlank { e.optString("uploader") },
                        e.optDouble("duration", 0.0).toInt(), e.optLong("view_count", 0)
                    )
                }.filter { it.id.length == 11 }
                TrackMatcher.rank(artist, title, hits, expectedSec)?.also { cache[key(artist, title)] = it }
            }.getOrNull()
        }
}
