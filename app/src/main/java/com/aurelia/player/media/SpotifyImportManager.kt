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
 * and YouTube Music playlist importer (using bundled youtubedl-android).
 */
object SpotifyImportManager {
    private const val PREFS = "aurelia_connected_accounts"
    const val REDIRECT_URI = "aurelia://spotify-callback"
    private const val SCOPES = "playlist-read-private playlist-read-collaborative user-library-read"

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

    fun disconnect(c: Context) {
        prefs(c).edit()
            .remove("spotify_access_token")
            .remove("spotify_refresh_token")
            .remove("spotify_verifier")
            .remove("spotify_token_expires")
            .apply()
    }

    /** Generates a PKCE authorization URL to open in Chrome Custom Tabs / browser. */
    fun buildAuthUrl(c: Context): String? {
        val clientId = getClientId(c)
        if (clientId.isBlank()) return null
        val bytes = ByteArray(48)
        SecureRandom().nextBytes(bytes)
        val verifier = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        val challenge = Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        prefs(c).edit().putString("spotify_verifier", verifier).apply()

        return Uri.parse("https://accounts.spotify.com/authorize").buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("scope", SCOPES)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .build()
            .toString()
    }

    /** Exchanges the OAuth redirect code for a Spotify access token. */
    suspend fun exchangeCode(c: Context, code: String): Boolean = withContext(Dispatchers.IO) {
        val clientId = getClientId(c)
        val verifier = prefs(c).getString("spotify_verifier", null) ?: return@withContext false
        if (clientId.isBlank()) return@withContext false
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
                val token = json.getString("access_token")
                val refresh = json.optString("refresh_token")
                val expiresIn = json.optLong("expires_in", 3600L)
                prefs(c).edit()
                    .putString("spotify_access_token", token)
                    .putString("spotify_refresh_token", refresh)
                    .putLong("spotify_token_expires", System.currentTimeMillis() + expiresIn * 1000L)
                    .apply()
                true
            }
        }.getOrDefault(false)
    }

    /** Imports the user's real Spotify playlists with HD artwork & metadata for Home display. */
    suspend fun fetchUserPlaylists(c: Context): List<ImportedPlaylist> = withContext(Dispatchers.IO) {
        val token = getAccessToken(c) ?: return@withContext emptyList()
        runCatching {
            val req = Request.Builder()
                .url("https://api.spotify.com/v1/me/playlists?limit=25")
                .header("Authorization", "Bearer $token")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val items = JSONObject(resp.body?.string().orEmpty()).optJSONArray("items") ?: return@withContext emptyList()
                val result = ArrayList<ImportedPlaylist>()
                for (i in 0 until items.length()) {
                    val o = items.getJSONObject(i)
                    val id = o.optString("id")
                    val name = o.optString("name")
                    val art = o.optJSONArray("images")?.optJSONObject(0)?.optString("url")
                    val count = o.optJSONObject("tracks")?.optInt("total") ?: 0
                    result.add(ImportedPlaylist("sp_$id", "spotify", name, art, count, emptyList()))
                }
                result
            }
        }.getOrDefault(emptyList())
    }

    /** Loads all tracks inside a specific Spotify playlist so Aurelia can play or download them. */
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
 * Imports any YouTube / YouTube Music playlist URL using Aurelia's already-bundled youtubedl-android.
 * Zero API keys required.
 */
object YouTubePlaylistImporter {
    suspend fun importPlaylist(url: String, displayName: String = "YouTube Music Playlist"): ImportedPlaylist? =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = YoutubeDLRequest(url.trim()).apply {
                    addOption("--flat-playlist")
                    addOption("--dump-single-json")
                    addOption("--no-warnings")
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
                if (tracks.isEmpty()) return@withContext null
                ImportedPlaylist(
                    id = "yt_${url.hashCode()}",
                    source = "youtube",
                    name = title,
                    artworkUrl = tracks.firstOrNull()?.artworkUrl,
                    trackCount = tracks.size,
                    tracks = tracks
                )
            }.getOrNull()
        }
}
