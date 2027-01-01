package com.aurelia.player.media

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class AuthenticTrackMeta(
    val title: String,
    val artist: String,
    val album: String,
    val genre: String = "",
    val year: String = "",
    val trackNumber: Int = 0,
    val artworkUrl: String = "",
    val source: String = ""
)

/**
 * YTDLnis-style authentic studio metadata & square album artwork fetcher (v3.87.0).
 * Queries iTunes Search API first (fast, reliable worldwide, 1000x1000 square covers),
 * with Deezer Search API fallback (cover_xl). Never returns YouTube video titles or 16:9 thumbnails.
 */
object AuthenticMetadataFetcher {

    private val junkParen = Regex("""\s*\([^)]*(official|music video|lyric|audio|hd|4k|visualizer|remaster|live|topic)[^)]*\)""", RegexOption.IGNORE_CASE)
    private val junkBracket = Regex("""\s*\[[^\]]*(official|music video|lyric|audio|hd|4k|visualizer|remaster|live|topic)[^\]]*\]""", RegexOption.IGNORE_CASE)

    private fun cleanQueryPart(raw: String): String =
        raw.replace(junkParen, "")
            .replace(junkBracket, "")
            .replace(Regex("""\s+topic\s+audio$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+audio$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+"""), " ")
            .trim()

    fun splitArtistTitle(rawTitle: String, fallbackArtist: String = ""): Pair<String, String> {
        val cleaned = cleanQueryPart(rawTitle)
        if (cleaned.contains(" - ")) {
            val parts = cleaned.split(" - ", limit = 2)
            val a = parts[0].trim()
            val t = parts[1].trim()
            if (a.isNotBlank() && t.isNotBlank()) return a to t
        }
        return cleanQueryPart(fallbackArtist) to cleaned
    }

    private fun httpGet(urlStr: String, timeoutMs: Int = 8000): String? = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("User-Agent", "AureliaPlayer/3.87 (Android)")
        }
        try {
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun normalize(s: String): String =
        s.lowercase().replace(Regex("[^a-z0-9]"), "")

    suspend fun fetch(rawArtist: String, rawTitle: String): AuthenticTrackMeta? = withContext(Dispatchers.IO) {
        val (artist, title) = if (rawArtist.isBlank()) splitArtistTitle(rawTitle) else cleanQueryPart(rawArtist) to cleanQueryPart(rawTitle)
        val q = listOf(artist, title).filter { it.isNotBlank() }.joinToString(" ").trim()
        if (q.isBlank()) return@withContext null

        fetchFromItunes(q, artist, title) ?: fetchFromDeezer(q, artist, title)
    }

    private fun fetchFromItunes(query: String, wantArtist: String, wantTitle: String): AuthenticTrackMeta? {
        val enc = URLEncoder.encode(query, "UTF-8")
        val body = httpGet("https://itunes.apple.com/search?term=$enc&media=music&entity=song&limit=6") ?: return null
        return runCatching {
            val results = JSONObject(body).optJSONArray("results") ?: return null
            if (results.length() == 0) return null

            val normTitle = normalize(wantTitle)
            val normArtist = normalize(wantArtist)
            var bestObj: JSONObject? = null
            var bestScore = -1

            for (i in 0 until results.length()) {
                val obj = results.optJSONObject(i) ?: continue
                val t = obj.optString("trackName")
                val a = obj.optString("artistName")
                val alb = obj.optString("collectionName")
                var score = 0
                if (normTitle.isNotBlank() && normalize(t) == normTitle) score += 6
                else if (normTitle.isNotBlank() && normalize(t).contains(normTitle)) score += 3
                if (normArtist.isNotBlank() && normalize(a).contains(normArtist)) score += 4
                if (alb.isNotBlank() && !alb.lowercase().contains("single")) score += 1
                if (score > bestScore) {
                    bestScore = score
                    bestObj = obj
                }
            }

            val hit = bestObj ?: results.optJSONObject(0) ?: return null
            val art = hit.optString("artworkUrl100")
                .replace("100x100bb", "1000x1000bb")
                .replace("100x100", "1000x1000")
            val release = hit.optString("releaseDate")
            val year = if (release.length >= 4) release.substring(0, 4) else ""

            AuthenticTrackMeta(
                title = hit.optString("trackName").ifBlank { wantTitle },
                artist = hit.optString("artistName").ifBlank { wantArtist },
                album = hit.optString("collectionName"),
                genre = hit.optString("primaryGenreName"),
                year = year,
                trackNumber = hit.optInt("trackNumber", 0),
                artworkUrl = art,
                source = "iTunes"
            )
        }.getOrNull()
    }

    private fun fetchFromDeezer(query: String, wantArtist: String, wantTitle: String): AuthenticTrackMeta? {
        val enc = URLEncoder.encode(query, "UTF-8")
        val body = httpGet("https://api.deezer.com/search?q=$enc&limit=5") ?: return null
        return runCatching {
            val data = JSONObject(body).optJSONArray("data") ?: return null
            if (data.length() == 0) return null

            val normTitle = normalize(wantTitle)
            val normArtist = normalize(wantArtist)
            var bestObj: JSONObject? = null
            var bestScore = -1

            for (i in 0 until data.length()) {
                val obj = data.optJSONObject(i) ?: continue
                val t = obj.optString("title")
                val a = obj.optJSONObject("artist")?.optString("name").orEmpty()
                var score = 0
                if (normTitle.isNotBlank() && normalize(t) == normTitle) score += 6
                else if (normTitle.isNotBlank() && normalize(t).contains(normTitle)) score += 3
                if (normArtist.isNotBlank() && normalize(a).contains(normArtist)) score += 4
                if (score > bestScore) {
                    bestScore = score
                    bestObj = obj
                }
            }

            val hit = bestObj ?: data.optJSONObject(0) ?: return null
            val albumObj = hit.optJSONObject("album")
            val cover = albumObj?.optString("cover_xl")?.takeIf { it.isNotBlank() }
                ?: albumObj?.optString("cover_big")?.takeIf { it.isNotBlank() }
                ?: albumObj?.optString("cover_medium").orEmpty()

            AuthenticTrackMeta(
                title = hit.optString("title").ifBlank { wantTitle },
                artist = hit.optJSONObject("artist")?.optString("name").orEmpty().ifBlank { wantArtist },
                album = albumObj?.optString("title").orEmpty(),
                genre = "",
                year = "",
                trackNumber = hit.optInt("track_position", 0),
                artworkUrl = cover,
                source = "Deezer"
            )
        }.getOrNull()
    }

    /** Downloads the square cover art to cacheDir so ffmpeg can embed it cleanly. */
    suspend fun downloadCoverToCache(context: Context, artworkUrl: String, key: String): File? =
        withContext(Dispatchers.IO) {
            if (artworkUrl.isBlank()) return@withContext null
            runCatching {
                val dir = File(context.cacheDir, "authentic_covers").apply { mkdirs() }
                val safeKey = key.hashCode().toUInt().toString(16)
                val out = File(dir, "cover_$safeKey.jpg")
                val conn = (URL(artworkUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 10000
                }
                try {
                    if (conn.responseCode !in 200..299) return@withContext null
                    conn.inputStream.use { inp ->
                        out.outputStream().use { outp -> inp.copyTo(outp) }
                    }
                    if (out.length() > 1024L) out else null
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
        }

    fun escapeMeta(value: String): String =
        value.replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", " ")
            .trim()
}
