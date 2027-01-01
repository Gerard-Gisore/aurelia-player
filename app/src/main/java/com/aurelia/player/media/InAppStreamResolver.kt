package com.aurelia.player.media

import kotlinx.coroutines.withTimeoutOrNull
import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves direct playable audio & video stream URLs using Aurelia's bundled youtubedl-android
 * so online tracks and music videos play natively inside Aurelia (ExoPlayer / PlayerView)
 * without leaving the app.
 */
object InAppStreamResolver {
    private data class CachedStream(val url: String, val expiresAtMs: Long)

    private const val CACHE_TTL_MS = 45L * 60L * 1000L // 45 minutes
    private val audioCache = ConcurrentHashMap<String, CachedStream>()
    private val videoCache = ConcurrentHashMap<String, CachedStream>()

    @Volatile
    private var ytDlInitialized = false

    private fun ensureInit(context: Context?) {
        if (ytDlInitialized || context == null) return
        synchronized(this) {
            if (!ytDlInitialized) {
                runCatching {
                    YoutubeDL.getInstance().init(context.applicationContext)
                    ytDlInitialized = true
                }
            }
        }
    }

    private fun buildTarget(artist: String, title: String, videoIdOrUrl: String): String {
        val raw = videoIdOrUrl.trim().takeIf { isValidYtId(it) || (it.startsWith("http") && !it.contains("dz_")) }.orEmpty()
        if (raw.startsWith("http://") || raw.startsWith("https://")) return raw
        if (raw.startsWith("yt_")) {
            val id = raw.removePrefix("yt_")
            if (Regex("^[A-Za-z0-9_-]{11}$").matches(id)) {
                return "https://www.youtube.com/watch?v=$id"
            }
        }
        if (Regex("^[A-Za-z0-9_-]{11}$").matches(raw)) {
            return "https://www.youtube.com/watch?v=$raw"
        }
        val query = listOf(artist.trim(), title.trim()).filter { it.isNotBlank() }.joinToString(" - ")
        return "ytsearch1:$query"
    }

    suspend fun resolveAudioStreamWithReason(
        context: Context,
        artist: String,
        title: String,
        videoIdOrUrl: String = ""
    ): Pair<String?, String?> = resolveWithReason(context, artist, title, videoIdOrUrl, video = false)

    suspend fun resolveVideoStreamWithReason(
        context: Context,
        artist: String,
        title: String,
        videoIdOrUrl: String = ""
    ): Pair<String?, String?> = resolveWithReason(context, artist, title, videoIdOrUrl, video = true)

    suspend fun resolveAudioStream(artist: String, title: String, videoIdOrUrl: String = ""): String? =
        resolveWithReason(null, artist, title, videoIdOrUrl, video = false).first

    suspend fun resolveVideoStream(artist: String, title: String, videoIdOrUrl: String = ""): String? =
        resolveWithReason(null, artist, title, videoIdOrUrl, video = true).first

    private val urlCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun isValidYtId(raw: String): Boolean {
        val v = raw.trim()
        if (v.startsWith("dz_") || v.startsWith("it_") || v.startsWith("sp_") || v.startsWith("mb_")) return false
        return Regex("^[A-Za-z0-9_-]{11}$").matches(v)
    }

    private suspend fun resolveWithReason(
        context: Context?,
        artist: String,
        title: String,
        videoIdOrUrl: String,
        video: Boolean
    ): Pair<String?, String?> = withContext(Dispatchers.IO) {
        val key = "${if (video) "v" else "a"}|${artist.lowercase().trim()}|${title.lowercase().trim()}|${videoIdOrUrl.trim().takeIf { isValidYtId(it) || (it.startsWith("http") && !it.contains("dz_")) }.orEmpty()}"
        val cache = if (video) videoCache else audioCache
        val now = System.currentTimeMillis()
        cache[key]?.let { if (it.expiresAtMs > now) return@withContext it.url to null }

        ensureInit(context)
        var target = buildTarget(artist, title, videoIdOrUrl)
        // Preview the same recording that "Save" will download.
        if (!video && context != null && target.startsWith("ytsearch")) {
            target = TrackResolver.find(context, artist, title)?.url ?: target
        }
        val safeIdOrUrl = videoIdOrUrl.takeIf { isValidYtId(it) || (it.contains("youtube.com") && !it.contains("dz_")) || (it.contains("youtu.be/") && !it.contains("dz_")) }.orEmpty()
        val formatSpec = if (video) {
            "best[ext=mp4][vcodec!=none][acodec!=none]/best"
        } else {
            "bestaudio/best/best"
        }

        val res = runCatching {
            val request = YoutubeDLRequest(target).apply {
                addOption("--get-url")
                addOption("--no-playlist")
                addOption("--no-warnings")
                addOption("--force-ipv4")
                addOption("--socket-timeout", "15")
                addOption("--retries", "2")
                addOption("-f", formatSpec)
            }
            val response = YoutubeDL.getInstance().execute(request)
            response.out.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.startsWith("http://") || it.startsWith("https://") }
        }

        val url = res.getOrNull()
        if (!url.isNullOrBlank()) {
            cache[key] = CachedStream(url, now + CACHE_TTL_MS)
            url to null
        } else {
            val err = res.exceptionOrNull()?.message?.take(120)
                ?: "No playable stream URL returned."
            null to err
        }
    }
}
