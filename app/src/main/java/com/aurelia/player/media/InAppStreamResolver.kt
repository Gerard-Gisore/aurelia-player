package com.aurelia.player.media

import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves direct playable audio & video stream URLs using Aurelia's bundled youtubedl-android
 * so online tracks and music videos play natively inside Aurelia (ExoPlayer / in-app player)
 * without leaving the app.
 */
object InAppStreamResolver {
    private data class CachedStream(val url: String, val expiresAtMs: Long)

    private const val CACHE_TTL_MS = 45L * 60L * 1000L // 45 minutes
    private val audioCache = ConcurrentHashMap<String, CachedStream>()
    private val videoCache = ConcurrentHashMap<String, CachedStream>()

    suspend fun resolveAudioStream(artist: String, title: String, videoIdOrUrl: String = ""): String? =
        resolve(artist, title, videoIdOrUrl, video = false)

    suspend fun resolveVideoStream(artist: String, title: String, videoIdOrUrl: String = ""): String? =
        resolve(artist, title, videoIdOrUrl, video = true)

    private suspend fun resolve(
        artist: String,
        title: String,
        videoIdOrUrl: String,
        video: Boolean
    ): String? = withContext(Dispatchers.IO) {
        val target = when {
            videoIdOrUrl.startsWith("http") -> videoIdOrUrl
            videoIdOrUrl.startsWith("yt_") -> "https://www.youtube.com/watch?v=${videoIdOrUrl.removePrefix("yt_")}"
            videoIdOrUrl.length == 11 -> "https://www.youtube.com/watch?v=$videoIdOrUrl"
            else -> "ytsearch1:$artist - $title"
        }
        val key = "${if (video) "v" else "a"}:$target"
        val map = if (video) videoCache else audioCache
        map[key]?.takeIf { it.expiresAtMs > System.currentTimeMillis() }?.let { return@withContext it.url }

        runCatching {
            val request = YoutubeDLRequest(target).apply {
                addOption("-f", if (video) "best[ext=mp4]/best" else "bestaudio[ext=m4a]/bestaudio")
                addOption("-g")
                addOption("--no-playlist")
                addOption("--no-warnings")
            }
            val url = YoutubeDL.getInstance().execute(request).out
                .lineSequence()
                .map { it.trim() }
                .firstOrNull { it.startsWith("http") }
                ?: return@withContext null
            map[key] = CachedStream(url, System.currentTimeMillis() + CACHE_TTL_MS)
            url
        }.getOrNull()
    }
}
