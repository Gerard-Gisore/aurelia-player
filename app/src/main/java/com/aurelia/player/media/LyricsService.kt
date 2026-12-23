package com.aurelia.player.media

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.aurelia.player.data.Track
import dagger.hilt.android.qualifiers.ApplicationContext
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

data class LyricsResult(
    val raw: String,
    val source: String,
    val isSynced: Boolean
)

data class LyricsCandidate(
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Int,
    val syncedLyrics: String?,
    val plainLyrics: String?,
    val source: String = "LRCLIB"
)

@Singleton
class LyricsService @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val sourcePrefs by lazy { context.getSharedPreferences("aurelia_lyrics_src_v1", Context.MODE_PRIVATE) }

    fun saveLyricsSource(trackId: Long, source: String) {
        sourcePrefs.edit().putString("s_$trackId", source).apply()
    }

    fun getLyricsSource(trackId: Long): String? = sourcePrefs.getString("s_$trackId", null)

    fun clearAboutCache() {
        context.getSharedPreferences("aurelia_about_v2", 0).edit().clear().apply()
        context.getSharedPreferences("aurelia_about", 0).edit().clear().apply()
    }

    fun parseLrc(raw: String): List<LyricLine> {
        val regex = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?](.*)""")
        return raw.lines().mapNotNull { line ->
            val m = regex.find(line) ?: return@mapNotNull null
            val min = m.groupValues[1].toLongOrNull() ?: return@mapNotNull null
            val sec = m.groupValues[2].toLongOrNull() ?: return@mapNotNull null
            val fracStr = m.groupValues[3].padEnd(3, '0').take(3)
            val ms = min * 60000L + sec * 1000L + (fracStr.toLongOrNull() ?: 0L)
            val text = m.groupValues[4].trim()
            if (text.isEmpty()) null else LyricLine(ms, text)
        }.sortedBy { it.timeMs }
    }

    suspend fun fetchLyrics(track: Track): String? = fetchLyricsDetailed(track)?.raw

    suspend fun fetchLyricsDetailed(track: Track): LyricsResult? = withContext(Dispatchers.IO) {
        embedded(track)?.let {
            return@withContext LyricsResult(raw = it, source = "Embedded Tag", isSynced = parseLrc(it).isNotEmpty())
        }
        findLocalLrc(track)?.let {
            return@withContext LyricsResult(raw = it, source = "Local .lrc File", isSynced = parseLrc(it).isNotEmpty())
        }
        fetchLrclibDetailed(track)?.let { return@withContext it }
        fetchOvh(track)?.let {
            return@withContext LyricsResult(raw = it, source = "Lyrics.ovh", isSynced = false)
        }
        null
    }

    fun hasEmbeddedLyrics(track: Track): Boolean = !embedded(track).isNullOrBlank()

    private fun findLocalLrc(track: Track): String? = runCatching {
        val uri = Uri.parse(track.uri)
        val audioPath = queryDataPath(uri) ?: return@runCatching null
        val audioFile = File(audioPath)
        val parent = audioFile.parentFile ?: return@runCatching null
        val base = audioFile.nameWithoutExtension
        val candidates = listOf(
            File(parent, "$base.lrc"),
            File(parent, "${track.artist} - ${track.title}.lrc"),
            File(parent, "${track.title}.lrc")
        )
        for (file in candidates) {
            if (file.exists() && file.canRead() && file.length() in 10..262_144) {
                val text = file.readText(Charsets.UTF_8).trim()
                if (text.isNotBlank()) return@runCatching text
            }
        }
        null
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun queryDataPath(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun embedded(track: Track): String? = runCatching {
        val groups = androidx.media3.exoplayer.MetadataRetriever.retrieveMetadata(
            context, androidx.media3.common.MediaItem.fromUri(track.uri)
        ).get(6, TimeUnit.SECONDS)
        for (i in 0 until groups.length) {
            val meta = groups[i].getFormat(0).metadata ?: continue
            for (j in 0 until meta.length()) {
                val e = meta.get(j)
                if (e is androidx.media3.extractor.metadata.id3.BinaryFrame && e.id == "USLT") {
                    val d = e.data
                    if (d.size < 5) continue
                    val enc = d[0].toInt()
                    val cs = when (enc) {
                        1 -> Charsets.UTF_16
                        2 -> Charsets.UTF_16BE
                        3 -> Charsets.UTF_8
                        else -> Charsets.ISO_8859_1
                    }
                    val text = String(d, 4, d.size - 4, cs)
                        .substringAfter('\u0000')
                        .trim('\u0000', '\uFEFF', ' ', '\n')
                    if (text.isNotBlank()) return@runCatching text
                }
                val s = e.toString()
                for (p in listOf("VC: LYRICS=", "VC: SYNCEDLYRICS=", "VC: UNSYNCEDLYRICS=", "LYRICS=", "UNSYNCEDLYRICS=")) {
                    if (s.startsWith(p, ignoreCase = true)) {
                        val t = s.substring(p.length).trim()
                        if (t.isNotBlank()) return@runCatching t
                    }
                }
            }
        }
        null
    }.getOrNull()

    private fun fetchOvh(track: Track): String? = runCatching {
        fun enc(v: String) = URLEncoder.encode(v, "UTF-8").replace("+", "%20")
        val req = Request.Builder()
            .url("https://api.lyrics.ovh/v1/${enc(track.artist)}/${enc(track.title)}")
            .build()
        client.newCall(req).execute().use { r ->
            if (r.isSuccessful) JSONObject(r.body?.string().orEmpty()).optString("lyrics").ifBlank { null } else null
        }
    }.getOrNull()

    suspend fun searchCandidates(artist: String, title: String): List<LyricsCandidate> = withContext(Dispatchers.IO) {
        val query = listOf(artist.trim(), title.trim()).filter { it.isNotBlank() }.joinToString(" ")
        if (query.isBlank()) return@withContext emptyList()
        runCatching {
            val q = URLEncoder.encode(query, "UTF-8")
            val req = Request.Builder()
                .url("https://lrclib.net/api/search?q=$q")
                .header("User-Agent", "AureliaPlayer/3.4 (Android)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val arr = JSONArray(resp.body?.string().orEmpty())
                val out = mutableListOf<LyricsCandidate>()
                for (i in 0 until minOf(arr.length(), 10)) {
                    val o = arr.getJSONObject(i)
                    val synced = o.optString("syncedLyrics").ifBlank { null }
                    val plain = o.optString("plainLyrics").ifBlank { null }
                    if (synced != null || plain != null) {
                        out.add(
                            LyricsCandidate(
                                title = o.optString("trackName", title),
                                artist = o.optString("artistName", artist),
                                album = o.optString("albumName", ""),
                                durationSec = o.optDouble("duration", 0.0).toInt(),
                                syncedLyrics = synced,
                                plainLyrics = plain
                            )
                        )
                    }
                }
                out
            }
        }.getOrDefault(emptyList())
    }

    private fun normalize(s: String): String =
        s.lowercase()
            .replace(Regex("""\([^)]*\)|\[[^\]]*]"""), " ")
            .replace(Regex("""[^a-z0-9\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun fetchLrclibDetailed(track: Track): LyricsResult? {
        val cleanTitle = track.title.substringBefore("(").substringBefore("[").trim().ifBlank { track.title }
        val titleEnc = URLEncoder.encode(track.title, "UTF-8")
        val artistEnc = URLEncoder.encode(track.artist, "UTF-8")
        val durSec = (track.durationMs / 1000L).coerceAtLeast(0L)
        val exactUrl = "https://lrclib.net/api/get?track_name=$titleEnc&artist_name=$artistEnc&duration=$durSec"

        runCatching {
            val req = Request.Builder().url(exactUrl).header("User-Agent", "AureliaPlayer/3.4 (Android)").build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val obj = JSONObject(resp.body?.string().orEmpty())
                    val synced = obj.optString("syncedLyrics")
                    if (synced.isNotBlank()) return LyricsResult(synced, "LRCLIB (Exact Synced)", true)
                    val plain = obj.optString("plainLyrics")
                    if (plain.isNotBlank()) return LyricsResult(plain, "LRCLIB (Exact)", false)
                }
            }
        }

        runCatching {
            val q = URLEncoder.encode("${track.artist} $cleanTitle", "UTF-8")
            val req = Request.Builder()
                .url("https://lrclib.net/api/search?q=$q")
                .header("User-Agent", "AureliaPlayer/3.4 (Android)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val arr = JSONArray(resp.body?.string().orEmpty())
                    val targetTitle = normalize(cleanTitle)
                    val targetArtist = normalize(track.artist)
                    val verified = mutableListOf<JSONObject>()
                    for (i in 0 until arr.length()) {
                        val item = arr.getJSONObject(i)
                        val candTitle = normalize(item.optString("trackName"))
                        val candArtist = normalize(item.optString("artistName"))
                        val titleOk = candTitle == targetTitle || candTitle.contains(targetTitle) || targetTitle.contains(candTitle)
                        val artistOk = targetArtist.isBlank() || candArtist.contains(targetArtist) || targetArtist.contains(candArtist)
                        val candDur = item.optDouble("duration", 0.0).toLong()
                        val durOk = durSec == 0L || candDur == 0L || kotlin.math.abs(candDur - durSec) <= 8L
                        if (titleOk && artistOk && durOk) verified.add(item)
                    }
                    verified.firstOrNull { it.optString("syncedLyrics").isNotBlank() }?.let {
                        return LyricsResult(it.optString("syncedLyrics"), "LRCLIB (Synced)", true)
                    }
                    verified.firstOrNull { it.optString("plainLyrics").isNotBlank() }?.let {
                        return LyricsResult(it.optString("plainLyrics"), "LRCLIB", false)
                    }
                }
            }
        }
        return null
    }

    /**
     * Strict Wikipedia biography / album description lookup (v2 cache).
     * Prevents:
     * - Movies showing for albums (e.g. Romeo Must Die 2000 film vs Ruger album)
     * - Wrong people showing for artists (e.g. Taylor Hanson vs Natalie Taylor)
     * - Albums showing for bands (e.g. Blue Neighbourhood vs The Neighbourhood)
     */
    suspend fun about(query: String): String = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences("aurelia_about_v2", 0)
        prefs.getString(query, null)?.let { return@withContext it }

        val isAlbum = query.endsWith(" album")
        val rawCore = query.removeSuffix(" album").removeSuffix(" musician").trim()
        val shortCore = rawCore.substringBefore("(").substringBefore("[").substringBefore(":").trim()
        val coreNorm = normalize(shortCore)

        // Attempt to split album & artist hint if query has format "<album> | <artist> album"
        val albumHint: String
        val artistHint: String
        if (isAlbum && rawCore.contains(" | ")) {
            albumHint = normalize(rawCore.substringBefore(" | ").substringBefore("(").substringBefore("["))
            artistHint = normalize(rawCore.substringAfter(" | "))
        } else {
            albumHint = coreNorm
            artistHint = ""
        }

        val searchQueries = if (isAlbum && artistHint.isNotBlank()) {
            val albClean = rawCore.substringBefore(" | ").substringBefore("(").trim()
            val artClean = rawCore.substringAfter(" | ").trim()
            listOf(
                "$albClean $artClean album",
                "$albClean (album)",
                "$albClean album"
            )
        } else if (isAlbum) {
            listOf("$shortCore (album)", "$shortCore album")
        } else {
            listOf("$shortCore (band)", "$shortCore (singer)", "$shortCore (musician)", shortCore)
        }

        val filmOrNonMusicReject = Regex(
            """\b(action film|american film|british film|comedy film|drama film|horror film|thriller film|directed by|screenplay by|starring|television series|tv series|sitcom|novel by|video game|comic book|physician|doctor|surgeon|politician|footballer|basketball player|baseball player|cricketer|boxer|lawyer|attorney|professor|actor and director)\b""",
            RegexOption.IGNORE_CASE
        )

        var failure: String? = null
        for (q in searchQueries.distinct()) {
            try {
                val url = "https://en.wikipedia.org/w/api.php?action=query&format=json&prop=extracts&exintro=1&explaintext=1&generator=search&gsrlimit=8&gsrsearch=" +
                    URLEncoder.encode(q, "UTF-8")
                client.newCall(Request.Builder().url(url).header("User-Agent", "AureliaPlayer/3.4 (Android)").build()).execute().use { r ->
                    if (!r.isSuccessful) {
                        failure = "Wikipedia returned HTTP ${r.code}."
                    } else {
                        val pages = JSONObject(r.body?.string().orEmpty()).optJSONObject("query")?.optJSONObject("pages") ?: return@use
                        val candidates = pages.keys().asSequence()
                            .map { pages.getJSONObject(it) }
                            .sortedBy { it.optInt("index") }
                            .toList()

                        val hit = candidates.firstOrNull { page ->
                            val title = page.optString("title")
                            val titleBaseNorm = normalize(title.substringBefore("("))
                            val extract = page.optString("extract").trim()
                            val extractLow = extract.lowercase()
                            val firstSentence = extractLow.substringBefore(".").take(260)

                            if (extract.length < 50) return@firstOrNull false

                            if (isAlbum) {
                                // Reject movies, TV, books, games (unless it explicitly says soundtrack album)
                                val isMovie = filmOrNonMusicReject.containsMatchIn(firstSentence) && !firstSentence.contains("soundtrack album")
                                if (isMovie) return@firstOrNull false
                                val isAlbumArticle = title.contains("album", true) ||
                                    firstSentence.contains("studio album") ||
                                    firstSentence.contains("debut album") ||
                                    firstSentence.contains("compilation album") ||
                                    firstSentence.contains("extended play") ||
                                    firstSentence.contains(" is an ep ") ||
                                    firstSentence.contains("mixtape") ||
                                    firstSentence.contains("soundtrack album") ||
                                    firstSentence.contains("album by")
                                if (!isAlbumArticle) return@firstOrNull false

                                val titleMatches = titleBaseNorm == albumHint || titleBaseNorm.contains(albumHint)
                                if (!titleMatches) return@firstOrNull false

                                // Require artist match if provided so two different albums with the same name never collide
                                if (artistHint.isNotBlank()) {
                                    val artistTokens = artistHint.split(" ").filter { it.length >= 3 }
                                    val artistMatches = artistTokens.isEmpty() || artistTokens.all { extractLow.contains(it) }
                                    if (!artistMatches) return@firstOrNull false
                                }
                                true
                            } else {
                                // Artist: require exact normalized title (ignoring parentheticals like "(band)" or "(singer)")
                                if (titleBaseNorm != coreNorm) return@firstOrNull false

                                // Reject albums that happen to share a word with the band name
                                if (firstSentence.contains("is the debut studio album") ||
                                    firstSentence.contains("is a studio album") ||
                                    firstSentence.contains("is an album by") ||
                                    firstSentence.contains("is a song by")
                                ) return@firstOrNull false

                                // Reject non-music professions unless also explicitly a musician
                                val looksMusicArtist = Regex(
                                    """\b(singer|songwriter|musician|rapper|band|rock band|duo|vocalist|record producer|disc jockey|dj|composer|recording artist|afrobeats|pop group|hip hop)\b""",
                                    RegexOption.IGNORE_CASE
                                ).containsMatchIn(firstSentence)
                                if (!looksMusicArtist) return@firstOrNull false
                                if (filmOrNonMusicReject.containsMatchIn(firstSentence)) return@firstOrNull false
                                true
                            }
                        }

                        if (hit != null) {
                            val extract = hit.optString("extract").trim()
                            val pageTitle = hit.getString("title")
                            val text = "$pageTitle\n\n$extract\n\nSource: Wikipedia"
                            prefs.edit().putString(query, text).apply()
                            return@withContext text
                        }
                    }
                }
            } catch (e: java.io.IOException) {
                failure = "Could not reach Wikipedia: ${e.message}"
            }
        }
        val label = if (isAlbum) rawCore.substringBefore(" | ") else shortCore
        failure ?: "No verified Wikipedia summary found for \"$label\"."
    }
}
