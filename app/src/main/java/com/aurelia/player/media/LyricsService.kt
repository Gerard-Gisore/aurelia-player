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
class LyricsService @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context
) {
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
        embedded(track) ?: fetchLrclib(track) ?: fetchOvh(track)
    }

    /** Lyrics already inside the file (ID3 USLT or Vorbis LYRICS). */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun embedded(track: Track): String? = runCatching {
        val groups = androidx.media3.exoplayer.MetadataRetriever.retrieveMetadata(
            context, androidx.media3.common.MediaItem.fromUri(track.uri)
        ).get(8, TimeUnit.SECONDS)
        for (i in 0 until groups.length) {
            val meta = groups[i].getFormat(0).metadata ?: continue
            for (j in 0 until meta.length()) {
                val e = meta.get(j)
                if (e is androidx.media3.extractor.metadata.id3.BinaryFrame && e.id == "USLT") {
                    val d = e.data
                    if (d.size < 5) continue
                    val enc = d[0].toInt()
                    val cs = when (enc) { 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; 3 -> Charsets.UTF_8; else -> Charsets.ISO_8859_1 }
                    val text = String(d, 4, d.size - 4, cs).substringAfter('\u0000').trim('\u0000', '\uFEFF', ' ', '\n')
                    if (text.isNotBlank()) return@runCatching text
                }
                val s = e.toString()
                for (p in listOf("VC: LYRICS=", "VC: SYNCEDLYRICS=", "VC: UNSYNCEDLYRICS=")) {
                    if (s.startsWith(p, true)) return@runCatching s.substring(p.length)
                }
            }
        }
        null
    }.getOrNull()

    private fun fetchOvh(track: Track): String? = runCatching {
        fun enc(v: String) = URLEncoder.encode(v, "UTF-8").replace("+", "%20")
        val req = Request.Builder().url("https://api.lyrics.ovh/v1/${enc(track.artist)}/${enc(track.title)}").build()
        client.newCall(req).execute().use { r ->
            if (r.isSuccessful) JSONObject(r.body?.string().orEmpty()).optString("lyrics").ifBlank { null } else null
        }
    }.getOrNull()

    /** Wikipedia summary; tries shorter names before giving up. Only real results are cached. */
    suspend fun about(query: String): String = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences("aurelia_about", 0)
        prefs.getString(query, null)?.let { return@withContext it }
        val kind = if (query.endsWith(" album")) "album" else "musician"
        val full = query.removeSuffix(" album").removeSuffix(" musician")
        val short = full.substringBefore("(").substringBefore(":").substringBefore("[").trim()
        var failure: String? = null
        for (q in listOf(query, "$short $kind", short).distinct()) {
            try {
                val url = "https://en.wikipedia.org/w/api.php?action=query&format=json&prop=extracts&exintro=1&explaintext=1&generator=search&gsrlimit=5&gsrsearch=" + URLEncoder.encode(q, "UTF-8")
                client.newCall(Request.Builder().url(url).header("User-Agent", "AureliaPlayer/1.0 (Android)").build()).execute().use { r ->
                    if (!r.isSuccessful) failure = "Wikipedia answered HTTP ${r.code}." else {
                        val pages = JSONObject(r.body?.string().orEmpty()).optJSONObject("query")?.optJSONObject("pages")
                        val word = short.split(" ").first()
                        val hit = pages?.keys()?.asSequence()?.map { pages.getJSONObject(it) }?.sortedBy { it.optInt("index") }
                            ?.firstOrNull { it.optString("title").contains(word, true) }
                        if (hit != null) {
                            val text = "${hit.getString("title")}\n\n${hit.optString("extract")}\n\nSource: Wikipedia"
                            prefs.edit().putString(query, text).apply()
                            return@withContext text
                        }
                    }
                }
            } catch (e: java.io.IOException) {
                failure = "Could not reach Wikipedia: ${e.message}"
            }
        }
        failure ?: "Wikipedia has no matching page for this one."
    }

    private suspend fun fetchLrclib(track: Track): String? = withContext(Dispatchers.IO) {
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
