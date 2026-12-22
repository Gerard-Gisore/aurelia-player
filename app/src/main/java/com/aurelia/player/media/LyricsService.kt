package com.aurelia.player.media

import com.aurelia.player.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class LyricLine(val timeMs: Long, val text: String)

@Singleton
class LyricsService @Inject constructor() {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    fun parseLrc(raw: String): List<LyricLine> {
        val regex = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?](.*)""")
        return raw.lines().mapNotNull { line ->
            val m = regex.find(line) ?: return@mapNotNull null
            val min = m.groupValues[1].toLong()
            val sec = m.groupValues[2].toLong()
            val fracStr = m.groupValues[3].padEnd(3, '0').take(3)
            val ms = min * 60000L + sec * 1000L + (fracStr.toLongOrNull() ?: 0L)
            val text = m.groupValues[4].trim()
            if (text.isEmpty()) null else LyricLine(ms, text)
        }.sortedBy { it.timeMs }
    }

    suspend fun fetchLyrics(track: Track): String? = withContext(Dispatchers.IO) {
        val title = URLEncoder.encode(track.title, "UTF-8")
        val artist = URLEncoder.encode(track.artist, "UTF-8")
        val url = "https://lrclib.net/api/get?track_name=$title&artist_name=$artist&duration=${track.durationMs / 1000}"

        runCatching {
            val req = Request.Builder().url(url).header("User-Agent", "AureliaPlayer/1.0").build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val obj = JSONObject(resp.body?.string().orEmpty())
                    val synced = obj.optString("syncedLyrics")
                    if (synced.isNotBlank()) return@withContext synced
                    val plain = obj.optString("plainLyrics")
                    if (plain.isNotBlank()) return@withContext plain
                }
            }
        }

        // Fallback search
        runCatching {
            val q = URLEncoder.encode("${track.artist} ${track.title}", "UTF-8")
            val req = Request.Builder().url("https://lrclib.net/api/search?q=$q").header("User-Agent", "AureliaPlayer/1.0").build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val arr = JSONArray(resp.body?.string().orEmpty())
                    for (i in 0 until arr.length()) {
                        val item = arr.getJSONObject(i)
                        val synced = item.optString("syncedLyrics")
                        if (synced.isNotBlank()) return@withContext synced
                    }
                    if (arr.length() > 0) {
                        val plain = arr.getJSONObject(0).optString("plainLyrics")
                        if (plain.isNotBlank()) return@withContext plain
                    }
                }
            }
        }
        null
    }
}
