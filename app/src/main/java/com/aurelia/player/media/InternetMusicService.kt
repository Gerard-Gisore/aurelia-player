package com.aurelia.player.media

import kotlinx.coroutines.async
import kotlinx.coroutines.isActive
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import java.io.File
import android.widget.Toast
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class OnlineTrackItem(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val artworkUrl: String? = null,
    val durationSec: Int = 0
)

data class OnlinePlaylistItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val artworkUrl: String? = null,
    val trackCount: Int = 0
)

data class ExternalArtistProfile(
    val name: String,
    val pictureUrl: String? = null,
    val topSongs: List<OnlineTrackItem> = emptyList()
)

@Singleton
class InternetMusicService @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val internetPrefs by lazy { context.getSharedPreferences("aurelia_internet_v1", Context.MODE_PRIVATE) }
    private val translatePrefs by lazy { context.getSharedPreferences("aurelia_translate_v1", Context.MODE_PRIVATE) }
    private val artistPrefs by lazy { context.getSharedPreferences("aurelia_ext_artist_v1", Context.MODE_PRIVATE) }
    private val similarPrefs by lazy { context.getSharedPreferences("aurelia_similar_v1", Context.MODE_PRIVATE) }

    private val cacheTtlMs = 20L * 60L * 1000L // 20 min auto-refresh TTL

    fun isOnline(): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return@runCatching false
        val nw = cm.activeNetwork ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(nw) ?: return@runCatching false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(false)

    private fun isCacheFresh(tsKey: String): Boolean {
        val last = internetPrefs.getLong(tsKey, 0L)
        return last > 0L && (System.currentTimeMillis() - last) < cacheTtlMs
    }

    /** Downloads and persists an image locally for reliable offline reuse. */
    suspend fun cacheImageLocally(url: String?, fileKey: String): String? = withContext(Dispatchers.IO) {
        if (url.isNullOrBlank()) return@withContext null
        val dir = File(context.filesDir, "aurelia_art_cache").apply { mkdirs() }
        val safeKey = fileKey.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(80)
        val outFile = File(dir, "$safeKey.jpg")
        if (outFile.exists() && outFile.length() > 1024L) return@withContext outFile.absolutePath
        if (!isOnline()) return@withContext null
        runCatching {
            val req = Request.Builder().url(url).header("User-Agent", "AureliaPlayer/3.6 (Android)").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val bytes = resp.body?.bytes() ?: return@runCatching null
                if (bytes.size > 1024) {
                    outFile.writeBytes(bytes)
                    outFile.absolutePath
                } else null
            }
        }.getOrNull()
    }

    private suspend fun youTubeChart(playlist: String, cacheKey: String, force: Boolean): List<OnlineTrackItem> {
        val cached = decodeTracks(internetPrefs.getString(cacheKey, "[]").orEmpty())
        if (!isOnline() || (!force && cached.isNotEmpty() && isCacheFresh("${cacheKey}_ts"))) return cached
        val fresh = YtDlpDownloadManager.chart(context, playlist)
        if (fresh.isEmpty()) return cached
        internetPrefs.edit().putString(cacheKey, encodeTracks(fresh)).putLong("${cacheKey}_ts", System.currentTimeMillis()).apply()
        return fresh
    }

    suspend fun fetchTrendingSongs(forceRefresh: Boolean = false): List<OnlineTrackItem> = withContext(Dispatchers.IO) {
        youTubeChart("PL4fGSI1pDJn69On1f-8NAvX_CYlx7QyZc", "yt_videos", forceRefresh).let { if (it.isNotEmpty()) return@withContext it }
        if (!forceRefresh && (!isOnline() || isCacheFresh("trending_ts"))) {
            internetPrefs.getString("trending_songs", null)?.let { cached ->
                val list = decodeTracks(cached)
                if (list.isNotEmpty()) return@withContext list
            }
        }
        val fetched = runCatching {
            val req = Request.Builder()
                .url("https://rss.applemarketingtools.com/api/v2/us/music/most-played/25/songs.json")
                .header("User-Agent", "AureliaPlayer/3.5 (Android)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val arr = JSONObject(resp.body?.string().orEmpty())
                    .optJSONObject("feed")
                    ?.optJSONArray("results") ?: return@runCatching emptyList()
                List(arr.length()) { i ->
                    val o = arr.getJSONObject(i)
                    OnlineTrackItem(
                        id = "am_${o.optString("id", "$i")}",
                        title = o.optString("name"),
                        artist = o.optString("artistName"),
                        artworkUrl = o.optString("artworkUrl100").replace("100x100bb", "500x500bb").takeIf { it.isNotBlank() }
                    )
                }.filter { it.title.isNotBlank() }
            }
        }.getOrDefault(emptyList())

        val result = if (fetched.isNotEmpty()) fetched else fetchChartTracks(forceRefresh = true)
        if (result.isNotEmpty()) {
            internetPrefs.edit().putString("trending_songs", encodeTracks(result)).putLong("trending_ts", System.currentTimeMillis()).apply()
        }
        result.ifEmpty { decodeTracks(internetPrefs.getString("trending_songs", "[]").orEmpty()) }
    }

    suspend fun fetchChartTracks(forceRefresh: Boolean = false): List<OnlineTrackItem> = withContext(Dispatchers.IO) {
        youTubeChart("PL4fGSI1pDJn6O1LS0XSdF3RyO0Rq_LDeI", "yt_songs", forceRefresh).let { if (it.isNotEmpty()) return@withContext it }
        if (!forceRefresh && (!isOnline() || isCacheFresh("charts_ts"))) {
            internetPrefs.getString("chart_tracks", null)?.let { cached ->
                val list = decodeTracks(cached)
                if (list.isNotEmpty()) return@withContext list
            }
        }
        val fetched = runCatching {
            val req = Request.Builder()
                .url("https://api.deezer.com/chart/0/tracks?limit=25")
                .header("User-Agent", "AureliaPlayer/3.5 (Android)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("data") ?: return@runCatching emptyList()
                parseDeezerTracks(arr)
            }
        }.getOrDefault(emptyList())

        if (fetched.isNotEmpty()) {
            internetPrefs.edit().putString("chart_tracks", encodeTracks(fetched)).putLong("charts_ts", System.currentTimeMillis()).apply()
        }
        fetched.ifEmpty { decodeTracks(internetPrefs.getString("chart_tracks", "[]").orEmpty()) }
    }

    suspend fun fetchChartPlaylists(forceRefresh: Boolean = false): List<OnlinePlaylistItem> = withContext(Dispatchers.IO) {
        if (!forceRefresh && (!isOnline() || isCacheFresh("playlists_ts"))) {
            internetPrefs.getString("chart_playlists", null)?.let { cached ->
                val list = decodePlaylists(cached)
                if (list.isNotEmpty()) return@withContext list
            }
        }
        val fetched = runCatching {
            val req = Request.Builder()
                .url("https://api.deezer.com/chart/0/playlists?limit=12")
                .header("User-Agent", "AureliaPlayer/3.5 (Android)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("data") ?: return@runCatching emptyList()
                List(arr.length()) { i ->
                    val o = arr.getJSONObject(i)
                    val user = o.optJSONObject("user")?.optString("name").orEmpty()
                    OnlinePlaylistItem(
                        id = o.optLong("id").toString(),
                        title = o.optString("title"),
                        subtitle = if (user.isNotBlank()) "By $user" else "Global Chart",
                        artworkUrl = o.optString("picture_big").ifBlank { o.optString("picture_medium") }.takeIf { it.isNotBlank() },
                        trackCount = o.optInt("nb_tracks", 0)
                    )
                }.filter { it.title.isNotBlank() }
            }
        }.getOrDefault(emptyList())

        if (fetched.isNotEmpty()) {
            internetPrefs.edit().putString("chart_playlists", encodePlaylists(fetched)).putLong("playlists_ts", System.currentTimeMillis()).apply()
        }
        fetched.ifEmpty { decodePlaylists(internetPrefs.getString("chart_playlists", "[]").orEmpty()) }
    }

    suspend fun fetchPlaylistTracks(playlistId: String): List<OnlineTrackItem> = withContext(Dispatchers.IO) {
        val cacheKey = "pl_$playlistId"
        val fetched = runCatching {
            val req = Request.Builder()
                .url("https://api.deezer.com/playlist/$playlistId/tracks?limit=30")
                .header("User-Agent", "AureliaPlayer/3.5 (Android)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("data") ?: return@runCatching emptyList()
                parseDeezerTracks(arr)
            }
        }.getOrDefault(emptyList())

        if (fetched.isNotEmpty()) {
            internetPrefs.edit().putString(cacheKey, encodeTracks(fetched)).apply()
            return@withContext fetched
        }
        decodeTracks(internetPrefs.getString(cacheKey, "[]").orEmpty())
    }

    suspend fun fetchExternalArtistProfile(artistName: String): ExternalArtistProfile = withContext(Dispatchers.IO) {
        val key = artistName.trim().lowercase()
        artistPrefs.getString(key, null)?.let { raw ->
            runCatching {
                val o = JSONObject(raw)
                return@withContext ExternalArtistProfile(
                    name = o.optString("name", artistName),
                    pictureUrl = o.optString("pic").takeIf { it.isNotBlank() },
                    topSongs = decodeTracks(o.optString("songs", "[]"))
                )
            }
        }
        val q = URLEncoder.encode(artistName, "UTF-8")
        val profile = runCatching {
            val sReq = Request.Builder()
                .url("https://api.deezer.com/search/artist?q=$q&limit=5")
                .header("User-Agent", "AureliaPlayer/3.5 (Android)")
                .build()
            val (artistId, picUrl, resolvedName) = client.newCall(sReq).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching ExternalArtistProfile(artistName)
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("data") ?: return@runCatching ExternalArtistProfile(artistName)
                val hit = (0 until arr.length()).map { arr.getJSONObject(it) }
                    .firstOrNull { it.optString("name").equals(artistName, true) }
                    ?: arr.optJSONObject(0)
                    ?: return@runCatching ExternalArtistProfile(artistName)
                Triple(
                    hit.optLong("id", 0L),
                    hit.optString("picture_big").ifBlank { hit.optString("picture_medium") }.takeIf { it.isNotBlank() },
                    hit.optString("name", artistName)
                )
            }
            val topSongs = if (artistId > 0L) {
                val tReq = Request.Builder()
                    .url("https://api.deezer.com/artist/$artistId/top?limit=15")
                    .header("User-Agent", "AureliaPlayer/3.5 (Android)")
                    .build()
                client.newCall(tReq).execute().use { resp ->
                    if (!resp.isSuccessful) emptyList()
                    else parseDeezerTracks(JSONObject(resp.body?.string().orEmpty()).optJSONArray("data") ?: JSONArray())
                }
            } else emptyList()

            ExternalArtistProfile(name = resolvedName, pictureUrl = picUrl, topSongs = topSongs)
        }.getOrDefault(ExternalArtistProfile(artistName))

        if (profile.topSongs.isNotEmpty() || !profile.pictureUrl.isNullOrBlank()) {
            val o = JSONObject()
                .put("name", profile.name)
                .put("pic", profile.pictureUrl.orEmpty())
                .put("songs", encodeTracks(profile.topSongs))
            artistPrefs.edit().putString(key, o.toString()).apply()
        }
        profile
    }

    suspend fun fetchSimilarSongs(artist: String, title: String): List<OnlineTrackItem> = withContext(Dispatchers.IO) {
        val key = "${artist.trim().lowercase()}::${title.trim().lowercase()}"
        similarPrefs.getString(key, null)?.let { raw ->
            val list = decodeTracks(raw)
            if (list.isNotEmpty()) return@withContext list
        }
        val cleanArtist = artist.substringBefore(",").substringBefore("feat").trim()
        val q = URLEncoder.encode(cleanArtist, "UTF-8")
        val list = runCatching {
            val sReq = Request.Builder()
                .url("https://api.deezer.com/search/artist?q=$q&limit=3")
                .header("User-Agent", "AureliaPlayer/3.5 (Android)")
                .build()
            val artistId = client.newCall(sReq).execute().use { resp ->
                if (!resp.isSuccessful) 0L
                else JSONObject(resp.body?.string().orEmpty()).optJSONArray("data")?.optJSONObject(0)?.optLong("id", 0L) ?: 0L
            }
            if (artistId <= 0L) return@runCatching emptyList()

            val relReq = Request.Builder()
                .url("https://api.deezer.com/artist/$artistId/related?limit=4")
                .header("User-Agent", "AureliaPlayer/3.5 (Android)")
                .build()
            val relIds = client.newCall(relReq).execute().use { resp ->
                if (!resp.isSuccessful) emptyList()
                else {
                    val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("data") ?: JSONArray()
                    List(arr.length()) { arr.getJSONObject(it).optLong("id", 0L) }.filter { it > 0L }
                }
            }
            val collected = mutableListOf<OnlineTrackItem>()
            for (rid in relIds.take(3)) {
                val topReq = Request.Builder()
                    .url("https://api.deezer.com/artist/$rid/top?limit=3")
                    .header("User-Agent", "AureliaPlayer/3.5 (Android)")
                    .build()
                runCatching {
                    client.newCall(topReq).execute().use { resp ->
                        if (resp.isSuccessful) {
                            collected += parseDeezerTracks(JSONObject(resp.body?.string().orEmpty()).optJSONArray("data") ?: JSONArray())
                        }
                    }
                }
            }
            collected.filterNot { it.title.equals(title, true) && it.artist.equals(artist, true) }.distinctBy { it.title.lowercase() }.take(10)
        }.getOrDefault(emptyList())

        if (list.isNotEmpty()) {
            similarPrefs.edit().putString(key, encodeTracks(list)).apply()
        }
        list
    }

    /** Lines are matched one to one; progress is saved as it goes so nothing is lost if the connection drops. */
    suspend fun translateLyrics(trackId: Long, lines: List<String>, targetLang: String): List<String> = withContext(Dispatchers.IO) {
        if (lines.isEmpty() || targetLang.isBlank() || targetLang == "off") return@withContext emptyList()
        val key = "tr_${trackId}_$targetLang"
        val out = MutableList(lines.size) { "" }
        translatePrefs.getString(key, null)?.let { raw ->
            val a = runCatching { JSONArray(raw) }.getOrNull()
            if (a != null && a.length() == lines.size) for (i in lines.indices) out[i] = a.optString(i)
        }
        fun missing() = lines.indices.filter { lines[it].isNotBlank() && out[it].isBlank() }
        fun request(text: String): String? = runCatching {
            val body = okhttp3.FormBody.Builder().add("q", text).build()
            val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$targetLang&dt=t"
            client.newCall(Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Android)").post(body).build())
                .execute().use { r ->
                    if (!r.isSuccessful) return@use null
                    val chunks = JSONArray(r.body?.string().orEmpty()).getJSONArray(0)
                    (0 until chunks.length()).joinToString("") { chunks.getJSONArray(it).optString(0) }
                }
        }.getOrNull()
        val stillMissing = missing()
        if (stillMissing.isEmpty()) return@withContext out
        if (isOnline()) {
            // Fast indexed batches sent in parallel with a collision-free separator.
            val sep = " ||| "
            kotlinx.coroutines.coroutineScope {
                stillMissing.chunked(30).map { group ->
                    async {
                        if (!isActive) return@async
                        val joined = group.joinToString(sep) { lines[it] }
                        val raw = request(joined)
                        val parts = raw?.split(Regex("\\s*\\|\\|\\|\\s*"))
                        if (parts != null && parts.size == group.size) {
                            group.forEachIndexed { n, i -> out[i] = parts[n].trim() }
                        } else {
                            // Fall back in small parallel sub-batches instead of 25 slow serial hits
                            group.chunked(5).map { sub ->
                                async {
                                    if (!isActive) return@async
                                    val subParts = request(sub.joinToString("\n") { lines[it] })?.trimEnd()?.split("\n")
                                    if (subParts != null && subParts.size == sub.size) {
                                        sub.forEachIndexed { n, i -> out[i] = subParts[n].trim() }
                                    } else {
                                        sub.map { i -> async { if (isActive) request(lines[i])?.let { out[i] = it.trim() } } }
                                            .forEach { it.await() }
                                    }
                                }
                            }.forEach { it.await() }
                        }
                        if (isActive) {
                            synchronized(out) { translatePrefs.edit().putString(key, JSONArray(out).toString()).apply() }
                        }
                    }
                }.forEach { it.await() }
            }
        }
        if (out.any { it.isNotBlank() }) out else emptyList()
    }

    private fun parseDeezerTracks(arr: JSONArray): List<OnlineTrackItem> =
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val artObj = o.optJSONObject("artist")
            val albObj = o.optJSONObject("album")
            OnlineTrackItem(
                id = "dz_${o.optLong("id", i.toLong())}",
                title = o.optString("title"),
                artist = artObj?.optString("name").orEmpty(),
                album = albObj?.optString("title").orEmpty(),
                artworkUrl = albObj?.optString("cover_big")?.ifBlank { albObj.optString("cover_medium") }?.takeIf { it.isNotBlank() },
                durationSec = o.optInt("duration", 0)
            )
        }.filter { it.title.isNotBlank() }

    private fun encodeTracks(list: List<OnlineTrackItem>): String {
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("artist", t.artist)
                    .put("album", t.album)
                    .put("art", t.artworkUrl.orEmpty())
                    .put("dur", t.durationSec)
            )
        }
        return arr.toString()
    }

    private fun decodeTracks(raw: String): List<OnlineTrackItem> = runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            OnlineTrackItem(
                id = o.optString("id"),
                title = o.optString("title"),
                artist = o.optString("artist"),
                album = o.optString("album"),
                artworkUrl = o.optString("art").takeIf { it.isNotBlank() },
                durationSec = o.optInt("dur", 0)
            )
        }
    }.getOrDefault(emptyList())

    private fun encodePlaylists(list: List<OnlinePlaylistItem>): String {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("title", p.title)
                    .put("sub", p.subtitle)
                    .put("art", p.artworkUrl.orEmpty())
                    .put("n", p.trackCount)
            )
        }
        return arr.toString()
    }

    private fun decodePlaylists(raw: String): List<OnlinePlaylistItem> = runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            OnlinePlaylistItem(
                id = o.optString("id"),
                title = o.optString("title"),
                subtitle = o.optString("sub"),
                artworkUrl = o.optString("art").takeIf { it.isNotBlank() },
                trackCount = o.optInt("n", 0)
            )
        }
    }.getOrDefault(emptyList())

    companion object {
        /** Redirects a missing song to YouTube Music inside YTDLnis / Seal / NewPipe / Termux for original studio audio. */
        fun openInYtDlp(context: Context, artist: String, title: String) {
            if (!DownloadPrefs(context).external) {
                YtDlpDownloadManager.downloadSong(context, artist, title)
                com.aurelia.player.ui.AureliaToast.show("Downloading \"$title\": see Library > Downloads")
                return
            }
            val query = "$artist - $title".trim().removePrefix("- ").trim()
            val encoded = URLEncoder.encode(query, "UTF-8")
            val ytUrl = "https://music.youtube.com/search?q=$encoded"
            val pm = context.packageManager
            val preferredPkgs = listOf(
                "com.deniscerri.ytdl",      // YTDLnis
                "com.junkfood.seal",        // Seal
                "org.schabi.newpipe",       // NewPipe
                "com.termux"                // Termux yt-dlp
            )
            for (pkg in preferredPkgs) {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "$query\n$ytUrl")
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (intent.resolveActivity(pm) != null) {
                    runCatching {
                        context.startActivity(intent)
                        return
                    }
                }
            }
            // Fallback: Android share sheet with title + YouTube link ready for any yt-dlp app
            runCatching {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, query)
                    putExtra(Intent.EXTRA_TEXT, "$query\n$ytUrl")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val chooser = Intent.createChooser(share, "Download \"$title\" with yt-dlp").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            }.onFailure {
                com.aurelia.player.ui.AureliaToast.show("Search yt-dlp for: $query")
            }
        }

        /** Opens a hit song music video directly in YouTube. */
        fun openVideoOnYouTube(context: Context, artist: String, title: String, id: String = "") {
            if (id.startsWith("yt_")) {
                val watch = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=${id.removePrefix("yt_")}"))
                runCatching { context.startActivity(watch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                return
            }
            val query = "$artist $title official music video".trim()
            val encoded = URLEncoder.encode(query, "UTF-8")
            val ytIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(ytIntent)
            }.onFailure {
                com.aurelia.player.ui.AureliaToast.show("Could not open YouTube")
            }
        }
    }
}
