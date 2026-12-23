package com.aurelia.player.media

import android.content.Context
import com.aurelia.player.data.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class EnrichedTrackMeta(
    val trackId: Long,
    val genre: String? = null,
    val releaseYear: Int = 0,
    val releaseDate: String? = null,
    val artworkUrl: String? = null,
    val artistName: String? = null,
    val albumName: String? = null,
    val localArtPath: String? = null,
    val source: String = "iTunes"
)

data class RelatedArtistItem(
    val name: String,
    val pictureUrl: String? = null,
    val inLibrary: Boolean = false,
    val localPicPath: String? = null
)

@Singleton
class MetadataEnricher @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val metaPrefs by lazy { context.getSharedPreferences("aurelia_meta_v1", Context.MODE_PRIVATE) }
    private val relatedPrefs by lazy { context.getSharedPreferences("aurelia_related_v1", Context.MODE_PRIVATE) }

    companion object {
        private val GENERIC_GENRES = setOf(
            "music", "unknown", "<unknown>", "other", "audio", "song", "general", "misc", "none", ""
        )

        fun isGenericGenre(g: String?): Boolean {
            if (g.isNullOrBlank()) return true
            val low = g.trim().lowercase()
            return low in GENERIC_GENRES || low.startsWith("(") && low.endsWith(")")
        }

        fun normalize(s: String): String =
            s.lowercase()
                .replace(Regex("""\([^)]*\)|\[[^\]]*]"""), " ")
                .replace(Regex("""\b(feat|ft|featuring)\.?\b.*"""), " ")
                .replace(Regex("""[^a-z0-9\s]"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
    }


    private fun downloadArtFile(url: String?, fileKey: String): String? {
        if (url.isNullOrBlank()) return null
        val dir = File(context.filesDir, "aurelia_art_cache").apply { mkdirs() }
        val safe = fileKey.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(80)
        val file = File(dir, "$safe.jpg")
        if (file.exists() && file.length() > 1024L) return file.absolutePath
        return runCatching {
            val req = Request.Builder().url(url).header("User-Agent", "AureliaPlayer/3.6 (Android)").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val bytes = resp.body?.bytes() ?: return@runCatching null
                if (bytes.size > 1024) {
                    file.writeBytes(bytes)
                    file.absolutePath
                } else null
            }
        }.getOrNull()
    }

    fun getCachedMeta(trackId: Long): EnrichedTrackMeta? {
        val raw = metaPrefs.getString("t_$trackId", null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            EnrichedTrackMeta(
                trackId = trackId,
                genre = o.optString("genre").ifBlank { null },
                releaseYear = o.optInt("year", 0),
                releaseDate = o.optString("date").ifBlank { null },
                artworkUrl = o.optString("art").ifBlank { null },
                artistName = o.optString("artist").ifBlank { null },
                albumName = o.optString("album").ifBlank { null },
                localArtPath = o.optString("localArt").takeIf { it.isNotBlank() && File(it).exists() },
                source = o.optString("source", "iTunes")
            )
        }.getOrNull()
    }

    fun loadAllCached(): Map<Long, EnrichedTrackMeta> {
        val out = mutableMapOf<Long, EnrichedTrackMeta>()
        metaPrefs.all.forEach { (k, _) ->
            if (k.startsWith("t_")) {
                val id = k.removePrefix("t_").toLongOrNull() ?: return@forEach
                getCachedMeta(id)?.let { out[id] = it }
            }
        }
        return out
    }

    fun clearCaches() {
        metaPrefs.edit().clear().apply()
        relatedPrefs.edit().clear().apply()
    }

    /**
     * Fetches verified genre, release year, release date & artwork via free iTunes Search API.
     * Never overwrites non-generic embedded metadata unless missing.
     */
    suspend fun enrichTrack(track: Track, force: Boolean = false): EnrichedTrackMeta? = withContext(Dispatchers.IO) {
        if (!force) {
            getCachedMeta(track.id)?.let { cached ->
                if (!isGenericGenre(cached.genre) && cached.releaseYear > 0) return@withContext cached
            }
        }

        val cleanTitle = track.title.substringBefore("(").substringBefore("[").trim().ifBlank { track.title }
        val cleanArtist = track.artist.substringBefore(",").substringBefore("feat").substringBefore("ft.").trim().ifBlank { track.artist }
        val query = URLEncoder.encode("$cleanArtist $cleanTitle", "UTF-8")
        val url = "https://itunes.apple.com/search?term=$query&entity=song&limit=6"

        val result = runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "AureliaPlayer/3.4 (Android)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("results") ?: return@runCatching null
                val targetTitle = normalize(cleanTitle)
                val targetArtist = normalize(cleanArtist)

                var best: JSONObject? = null
                var bestScore = 0
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val candTitle = normalize(o.optString("trackName"))
                    val candArtist = normalize(o.optString("artistName"))
                    var score = 0
                    if (candTitle == targetTitle) score += 6
                    else if (candTitle.contains(targetTitle) || targetTitle.contains(candTitle)) score += 3
                    if (candArtist == targetArtist) score += 6
                    else if (candArtist.contains(targetArtist) || targetArtist.contains(candArtist)) score += 3
                    if (o.optString("primaryGenreName").isNotBlank() && !isGenericGenre(o.optString("primaryGenreName"))) score += 1
                    if (o.optString("releaseDate").length >= 4) score += 1
                    if (score > bestScore) {
                        bestScore = score
                        best = o
                    }
                }
                if (best != null && bestScore >= 6) {
                    val rawDate = best.optString("releaseDate").take(10).ifBlank { null }
                    val year = rawDate?.take(4)?.toIntOrNull() ?: 0
                    val genre = best.optString("primaryGenreName").takeIf { !isGenericGenre(it) }
                    val art = best.optString("artworkUrl100").replace("100x100", "600x600").ifBlank { null }
                    EnrichedTrackMeta(
                        trackId = track.id,
                        genre = genre,
                        releaseYear = year,
                        releaseDate = rawDate,
                        artworkUrl = art,
                        artistName = best.optString("artistName").ifBlank { null },
                        albumName = best.optString("collectionName").ifBlank { null },
                        source = "iTunes"
                    )
                } else null
            }
        }.getOrNull()

        var savedResult = result
        if (result != null) {
            val localPath = downloadArtFile(result.artworkUrl, "track_${track.id}")
            savedResult = result.copy(localArtPath = localPath)
            val json = JSONObject()
                .put("genre", result.genre.orEmpty())
                .put("year", result.releaseYear)
                .put("date", result.releaseDate.orEmpty())
                .put("art", result.artworkUrl.orEmpty())
                .put("localArt", localPath.orEmpty())
                .put("artist", result.artistName.orEmpty())
                .put("album", result.albumName.orEmpty())
                .put("source", result.source)
            metaPrefs.edit().putString("t_${track.id}", json.toString()).apply()
        }
        savedResult
    }

    /**
     * Fetches genuine related artists via Deezer's free public API (no key needed).
     * Never returns random unrelated library artists like MJ/Asake for everyone.
     */
    suspend fun fetchRelatedArtists(artistName: String, libraryArtistNames: Set<String>): List<RelatedArtistItem> =
        withContext(Dispatchers.IO) {
            val clean = artistName.substringBefore(",").substringBefore("feat").substringBefore("ft.").trim()
            if (clean.isBlank() || clean.equals("Unknown Artist", true)) return@withContext emptyList()
            val cacheKey = "rel_${normalize(clean)}"
            relatedPrefs.getString(cacheKey, null)?.let { cached ->
                val arr = runCatching { org.json.JSONArray(cached) }.getOrNull()
                if (arr != null && arr.length() > 0) {
                    val libLow = libraryArtistNames.map { normalize(it) }.toSet()
                    return@withContext List(arr.length()) { i ->
                        val o = arr.getJSONObject(i)
                        val name = o.optString("name")
                        val lp = o.optString("localPic").takeIf { it.isNotBlank() && File(it).exists() }
                        RelatedArtistItem(
                            name = name,
                            pictureUrl = o.optString("pic").ifBlank { null },
                            inLibrary = normalize(name) in libLow,
                            localPicPath = lp
                        )
                    }
                }
            }

            val items = runCatching {
                val q = URLEncoder.encode(clean, "UTF-8")
                val searchReq = Request.Builder()
                    .url("https://api.deezer.com/search/artist?q=$q&limit=5")
                    .header("User-Agent", "AureliaPlayer/3.4 (Android)")
                    .build()
                val targetNorm = normalize(clean)
                val artistId = client.newCall(searchReq).execute().use { r ->
                    if (!r.isSuccessful) return@use null
                    val data = JSONObject(r.body?.string().orEmpty()).optJSONArray("data") ?: return@use null
                    var foundId: Long? = null
                    for (i in 0 until data.length()) {
                        val o = data.getJSONObject(i)
                        val nm = normalize(o.optString("name"))
                        if (nm == targetNorm) { foundId = o.optLong("id"); break }
                        if (foundId == null && (nm.contains(targetNorm) || targetNorm.contains(nm))) {
                            foundId = o.optLong("id")
                        }
                    }
                    foundId
                } ?: return@runCatching emptyList()

                val relReq = Request.Builder()
                    .url("https://api.deezer.com/artist/$artistId/related?limit=12")
                    .header("User-Agent", "AureliaPlayer/3.4 (Android)")
                    .build()
                client.newCall(relReq).execute().use { r ->
                    if (!r.isSuccessful) return@use emptyList()
                    val data = JSONObject(r.body?.string().orEmpty()).optJSONArray("data") ?: return@use emptyList()
                    val out = mutableListOf<RelatedArtistItem>()
                    val cacheArr = org.json.JSONArray()
                    val libLow = libraryArtistNames.map { normalize(it) }.toSet()
                    for (i in 0 until data.length()) {
                        val o = data.getJSONObject(i)
                        val nm = o.optString("name").trim()
                        val pic = o.optString("picture_medium").ifBlank { null }
                        if (nm.isNotBlank() && normalize(nm) != targetNorm) {
                            val localPic = downloadArtFile(pic, "artist_${normalize(nm)}")
                            out.add(RelatedArtistItem(nm, pic, normalize(nm) in libLow, localPic))
                            cacheArr.put(JSONObject().put("name", nm).put("pic", pic.orEmpty()).put("localPic", localPic.orEmpty()))
                        }
                    }
                    if (cacheArr.length() > 0) {
                        relatedPrefs.edit().putString(cacheKey, cacheArr.toString()).apply()
                    }
                    out
                }
            }.getOrDefault(emptyList())

            items
        }
}
