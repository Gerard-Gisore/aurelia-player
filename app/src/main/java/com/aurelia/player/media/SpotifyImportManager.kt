package com.aurelia.player.media

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

data class ImportedPlaylist(
    val id: String,
    val source: String, // "spotify" or "youtube"
    val name: String,
    val artworkUrl: String?,
    val trackCount: Int,
    val tracks: List<OnlineTrackItem>
)

/**
 * Official Spotify Web API (PKCE OAuth - no client secret embedded in APK)
 * and persistent YouTube Music playlist importer (RSS feed + youtubedl-android fallback).
 */
object SpotifyImportManager {
    private const val PREFS = "aurelia_connected_accounts"
    const val REDIRECT_URI = "aurelia://spotify-callback"
    private const val SCOPES = "playlist-read-private user-library-read user-top-read user-read-recently-played playlist-read-collaborative user-library-read"

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun saveClientId(c: Context, clientId: String) {
        prefs(c).edit().putString("spotify_client_id", clientId.trim()).apply()
    }

    fun getClientId(c: Context): String = prefs(c).getString("spotify_client_id", "").orEmpty()
    fun getAccessToken(c: Context): String? = prefs(c).getString("spotify_access_token", null)
    fun isConnected(c: Context): Boolean = !getAccessToken(c).isNullOrBlank()

    private fun parseSpotifyTrackObj(o: org.json.JSONObject): OnlineTrackItem? {
        val title = o.optString("name").trim()
        val id = o.optString("id").trim()
        val artistsArr = o.optJSONArray("artists")
        val artist = if (artistsArr != null && artistsArr.length() > 0) {
            (0 until artistsArr.length()).mapNotNull { artistsArr.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() } }.joinToString(", ")
        } else ""
        val art = o.optJSONObject("album")?.optJSONArray("images")?.optJSONObject(0)?.optString("url")?.ifBlank { null }
        return if (title.isBlank() || artist.isBlank()) null else OnlineTrackItem("sp_${id.ifBlank { title.hashCode().toString() }}", title, artist, artworkUrl = art)
    }

    private fun getSpotifyJson(token: String, url: String): org.json.JSONObject? = runCatching {
        val req = okhttp3.Request.Builder().url(url).header("Authorization", "Bearer $token").build()
        okhttp3.OkHttpClient().newCall(req).execute().use { r ->
            if (!r.isSuccessful) null else org.json.JSONObject(r.body?.string().orEmpty())
        }
    }.getOrNull()

    suspend fun fetchLikedTracks(c: Context): List<OnlineTrackItem> = withContext(Dispatchers.IO) {
        val token = getAccessToken(c) ?: return@withContext emptyList()
        val items = getSpotifyJson(token, "https://api.spotify.com/v1/me/tracks?limit=25")?.optJSONArray("items") ?: return@withContext emptyList()
        (0 until items.length()).mapNotNull { items.optJSONObject(it)?.optJSONObject("track")?.let(::parseSpotifyTrackObj) }
    }

    suspend fun fetchTopTracks(c: Context): List<OnlineTrackItem> = withContext(Dispatchers.IO) {
        val token = getAccessToken(c) ?: return@withContext emptyList()
        val items = getSpotifyJson(token, "https://api.spotify.com/v1/me/top/tracks?limit=20")?.optJSONArray("items") ?: return@withContext emptyList()
        (0 until items.length()).mapNotNull { items.optJSONObject(it)?.let(::parseSpotifyTrackObj) }
    }

    suspend fun fetchRecentlyPlayed(c: Context): List<OnlineTrackItem> = withContext(Dispatchers.IO) {
        val token = getAccessToken(c) ?: return@withContext emptyList()
        val items = getSpotifyJson(token, "https://api.spotify.com/v1/me/player/recently-played?limit=20")?.optJSONArray("items") ?: return@withContext emptyList()
        (0 until items.length()).mapNotNull { items.optJSONObject(it)?.optJSONObject("track")?.let(::parseSpotifyTrackObj) }
    }


    fun disconnect(c: Context) {
        prefs(c).edit()
            .remove("spotify_access_token")
            .remove("spotify_refresh_token")
            .remove("spotify_code_verifier")
            .apply()
    }

    /** Persists imported YouTube Music playlists so they remain on Home after restarts. */
    fun saveImportedPlaylists(c: Context, list: List<ImportedPlaylist>) {
        val arr = JSONArray()
        list.filter { it.source == "youtube" }.forEach { pl ->
            val obj = JSONObject()
                .put("id", pl.id)
                .put("source", pl.source)
                .put("name", pl.name)
                .put("artworkUrl", pl.artworkUrl.orEmpty())
                .put("trackCount", pl.trackCount)
            val tArr = JSONArray()
            pl.tracks.forEach { t ->
                tArr.put(
                    JSONObject()
                        .put("id", t.id)
                        .put("title", t.title)
                        .put("artist", t.artist)
                        .put("artworkUrl", t.artworkUrl.orEmpty())
                )
            }
            obj.put("tracks", tArr)
            arr.put(obj)
        }
        prefs(c).edit().putString("saved_yt_playlists_v1", arr.toString()).apply()
    }

    fun loadImportedPlaylists(c: Context): List<ImportedPlaylist> {
        val raw = prefs(c).getString("saved_yt_playlists_v1", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val out = ArrayList<ImportedPlaylist>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val tArr = o.optJSONArray("tracks") ?: JSONArray()
                val tracks = ArrayList<OnlineTrackItem>()
                for (j in 0 until tArr.length()) {
                    val to = tArr.optJSONObject(j) ?: continue
                    tracks.add(
                        OnlineTrackItem(
                            id = to.optString("id"),
                            title = to.optString("title"),
                            artist = to.optString("artist"),
                            artworkUrl = to.optString("artworkUrl").ifBlank { null }
                        )
                    )
                }
                out.add(
                    ImportedPlaylist(
                        id = o.optString("id"),
                        source = o.optString("source", "youtube"),
                        name = o.optString("name", "YouTube Music Playlist"),
                        artworkUrl = o.optString("artworkUrl").ifBlank { null },
                        trackCount = o.optInt("trackCount", tracks.size),
                        tracks = tracks
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    fun buildAuthUrl(c: Context): String? {
        val clientId = getClientId(c)
        if (clientId.isBlank()) return null
        val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val verifier = Base64.encodeToString(raw, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        val challenge = Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        prefs(c).edit().putString("spotify_code_verifier", verifier).apply()
        return Uri.parse("https://accounts.spotify.com/authorize").buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("scope", SCOPES)
            .build().toString()
    }

    suspend fun exchangeCode(c: Context, code: String): Boolean = withContext(Dispatchers.IO) {
        val clientId = getClientId(c)
        val verifier = prefs(c).getString("spotify_code_verifier", "").orEmpty()
        if (clientId.isBlank() || verifier.isBlank()) return@withContext false
        runCatching {
            val body = FormBody.Builder()
                .add("client_id", clientId)
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("redirect_uri", REDIRECT_URI)
                .add("code_verifier", verifier)
                .build()
            val req = Request.Builder()
                .url("https://accounts.spotify.com/api/token")
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext false
                val json = JSONObject(resp.body?.string().orEmpty())
                val token = json.optString("access_token")
                if (token.isBlank()) return@withContext false
                prefs(c).edit()
                    .putString("spotify_access_token", token)
                    .putString("spotify_refresh_token", json.optString("refresh_token"))
                    .apply()
                true
            }
        }.getOrDefault(false)
    }

    suspend fun fetchUserPlaylists(c: Context): List<ImportedPlaylist> = withContext(Dispatchers.IO) {
        val token = getAccessToken(c) ?: return@withContext emptyList()
        runCatching {
            val req = Request.Builder()
                .url("https://api.spotify.com/v1/me/playlists?limit=30")
                .header("Authorization", "Bearer $token")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val items = JSONObject(resp.body?.string().orEmpty()).optJSONArray("items") ?: return@withContext emptyList()
                val result = ArrayList<ImportedPlaylist>()
                for (i in 0 until items.length()) {
                    val o = items.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    val name = o.optString("name")
                    val count = o.optJSONObject("tracks")?.optInt("total") ?: 0
                    val art = o.optJSONArray("images")?.optJSONObject(0)?.optString("url")
                    if (id.isNotBlank() && name.isNotBlank()) {
                        result.add(ImportedPlaylist("sp_$id", "spotify", name, art, count, emptyList()))
                    }
                }
                result
            }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchPlaylistTracks(c: Context, playlistId: String): List<OnlineTrackItem> = withContext(Dispatchers.IO) {
        val token = getAccessToken(c) ?: return@withContext emptyList()
        val rawId = playlistId.removePrefix("sp_")
        runCatching {
            val req = Request.Builder()
                .url("https://api.spotify.com/v1/playlists/$rawId/tracks?limit=50")
                .header("Authorization", "Bearer $token")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val items = JSONObject(resp.body?.string().orEmpty()).optJSONArray("items") ?: return@withContext emptyList()
                val out = ArrayList<OnlineTrackItem>()
                for (i in 0 until items.length()) {
                    val t = items.optJSONObject(i)?.optJSONObject("track") ?: continue
                    val id = t.optString("id")
                    val title = t.optString("name")
                    if (id.isBlank() || title.isBlank()) continue
                    val artists = t.optJSONArray("artists")
                    val artist = if (artists != null && artists.length() > 0) {
                        (0 until artists.length()).joinToString(", ") { artists.getJSONObject(it).optString("name") }
                    } else "Unknown Artist"
                    val art = t.optJSONObject("album")?.optJSONArray("images")?.optJSONObject(0)?.optString("url")
                    out.add(OnlineTrackItem("sp_$id", title, artist, artworkUrl = art))
                }
                out
            }
        }.getOrDefault(emptyList())
    }
}

/**
 * Imports any public YouTube / YouTube Music playlist URL.
 * Strategy 1 (fast, reliable, zero binary needed): YouTube public XML/RSS playlist feed.
 * Strategy 2 (fallback): bundled youtubedl-android with --flat-playlist --yes-playlist.
 */
object YouTubePlaylistImporter {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private fun extractPlaylistId(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return null
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull()
        val fromQuery = uri?.getQueryParameter("list")
        if (!fromQuery.isNullOrBlank()) return fromQuery
        val match = Regex("[?&]list=([A-Za-z0-9_-]+)").find(trimmed)
        if (match != null) return match.groupValues[1]
        if (Regex("^(PL|OLAK|UU|FL|RD)[A-Za-z0-9_-]{8,}$").matches(trimmed)) return trimmed
        return null
    }

    private fun fetchViaRss(playlistId: String, fallbackName: String): ImportedPlaylist? {
        val req = Request.Builder()
            .url("https://www.youtube.com/feeds/videos.xml?playlist_id=$playlistId")
            .header("User-Agent", "Mozilla/5.0 AureliaPlayer/3.55")
            .build()
        val xml = client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string().orEmpty()
        }
        if (xml.isBlank()) return null

        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(StringReader(xml))
        var event = parser.eventType
        var inEntry = false
        var feedTitle = ""
        var currentTag = ""
        var entryId = ""
        var entryTitle = ""
        var entryAuthor = ""
        val tracks = ArrayList<OnlineTrackItem>()

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    currentTag = parser.name.orEmpty()
                    if (currentTag == "entry") {
                        inEntry = true
                        entryId = ""
                        entryTitle = ""
                        entryAuthor = ""
                    }
                }
                XmlPullParser.TEXT -> {
                    val txt = parser.text?.trim().orEmpty()
                    if (txt.isNotEmpty()) {
                        if (!inEntry && currentTag == "title" && feedTitle.isEmpty()) {
                            feedTitle = txt
                        } else if (inEntry) {
                            when (currentTag) {
                                "videoId" -> entryId = txt
                                "title" -> if (entryTitle.isEmpty()) entryTitle = txt
                                "name" -> if (entryAuthor.isEmpty()) entryAuthor = txt
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "entry" && inEntry) {
                        inEntry = false
                        if (entryId.isNotBlank() && entryTitle.isNotBlank()) {
                            tracks.add(
                                OnlineTrackItem(
                                    id = "yt_$entryId",
                                    title = entryTitle,
                                    artist = entryAuthor.ifBlank { "YouTube Music" },
                                    artworkUrl = "https://i.ytimg.com/vi/$entryId/hqdefault.jpg"
                                )
                            )
                        }
                    }
                    currentTag = ""
                }
            }
            event = parser.next()
        }

        if (tracks.isEmpty()) return null
        return ImportedPlaylist(
            id = "yt_$playlistId",
            source = "youtube",
            name = feedTitle.ifBlank { fallbackName },
            artworkUrl = tracks.firstOrNull()?.artworkUrl,
            trackCount = tracks.size,
            tracks = tracks
        )
    }

    suspend fun importPlaylistWithReason(
        context: Context,
        url: String,
        displayName: String = "YouTube Music Playlist"
    ): Pair<ImportedPlaylist?, String?> = withContext(Dispatchers.IO) {
        val listId = extractPlaylistId(url)
        val normalizedUrl = if (listId != null) {
            "https://www.youtube.com/playlist?list=$listId"
        } else {
            url.trim()
        }

        var lastError: String? = null

        // Strategy 1: Fast RSS/XML feed for any public playlist ID
        if (listId != null) {
            val rssResult = runCatching { fetchViaRss(listId, displayName) }
            rssResult.getOrNull()?.let { return@withContext it to null }
            rssResult.exceptionOrNull()?.let { lastError = it.message }
        }

        // Strategy 2: Fallback to bundled youtubedl-android
        val ytDlpResult = runCatching {
            runCatching { YoutubeDL.getInstance().init(context.applicationContext) }
            val request = YoutubeDLRequest(normalizedUrl).apply {
                addOption("--yes-playlist")
                addOption("--flat-playlist")
                addOption("--dump-single-json")
                addOption("--no-warnings")
                addOption("--playlist-end", "80")
            }
            val response = YoutubeDL.getInstance().execute(request)
            val json = JSONObject(response.out)
            val title = json.optString("title").ifBlank { displayName }
            val entries = json.optJSONArray("entries") ?: JSONArray()
            val tracks = ArrayList<OnlineTrackItem>()
            for (i in 0 until entries.length()) {
                val e = entries.optJSONObject(i) ?: continue
                val id = e.optString("id")
                val tTitle = e.optString("title")
                if (id.isBlank() || tTitle.isBlank()) continue
                val uploader = e.optString("uploader").ifBlank {
                    e.optString("channel").ifBlank { "YouTube Music" }
                }
                val thumb = e.optJSONArray("thumbnails")?.optJSONObject(0)?.optString("url")
                    ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"
                tracks.add(OnlineTrackItem("yt_$id", tTitle, uploader, artworkUrl = thumb))
            }
            if (tracks.isEmpty()) null
            else ImportedPlaylist(
                id = "yt_${listId ?: url.hashCode()}",
                source = "youtube",
                name = title,
                artworkUrl = tracks.firstOrNull()?.artworkUrl,
                trackCount = tracks.size,
                tracks = tracks
            )
        }
        ytDlpResult.getOrNull()?.let { return@withContext it to null }
        val err = ytDlpResult.exceptionOrNull()?.message ?: lastError ?: "Playlist is private or empty."
        null to err
    }

    suspend fun importPlaylist(
        url: String,
        displayName: String = "YouTube Music Playlist"
    ): ImportedPlaylist? = withContext(Dispatchers.IO) {
        val listId = extractPlaylistId(url) ?: return@withContext null
        runCatching { fetchViaRss(listId, displayName) }.getOrNull()
    }


}
