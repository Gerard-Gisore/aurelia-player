package com.aurelia.player.media

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Centralized offline-first artwork repository.
 * Resolves, validates, caches, and persists track/album/artist artwork consistently across every screen.
 */
@Singleton
class ArtworkRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val prefs by lazy { context.getSharedPreferences("aurelia_artwork_index_v1", Context.MODE_PRIVATE) }
    private val cacheDir by lazy { File(context.filesDir, "aurelia_art_cache").apply { mkdirs() } }

    fun getLocalFile(key: String): File? {
        val safe = safeKey(key)
        val indexed = prefs.getString(safe, null)
        if (!indexed.isNullOrBlank()) {
            val f = File(indexed)
            if (f.exists() && f.length() > 1024L) return f
        }
        val direct = File(cacheDir, "$safe.jpg")
        return if (direct.exists() && direct.length() > 1024L) direct else null
    }

    suspend fun cacheRemoteImage(key: String, url: String?): File? = withContext(Dispatchers.IO) {
        getLocalFile(key)?.let { return@withContext it }
        if (url.isNullOrBlank()) return@withContext null
        val safe = safeKey(key)
        val outFile = File(cacheDir, "$safe.jpg")
        runCatching {
            val req = Request.Builder().url(url).header("User-Agent", "AureliaPlayer/3.7 (Android)").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val bytes = resp.body?.bytes() ?: return@runCatching null
                if (bytes.size > 1024) {
                    outFile.writeBytes(bytes)
                    prefs.edit().putString(safe, outFile.absolutePath).apply()
                    outFile
                } else null
            }
        }.getOrNull()
    }

    fun exportIndexJson(): JSONObject = JSONObject().apply {
        prefs.all.forEach { (k, v) -> if (v is String) put(k, v) }
    }

    fun importIndexJson(obj: JSONObject) {
        val edit = prefs.edit()
        obj.keys().forEach { k ->
            val path = obj.optString(k)
            if (path.isNotBlank() && File(path).exists()) edit.putString(k, path)
        }
        edit.apply()
    }

    private fun safeKey(raw: String): String =
        raw.lowercase().replace(Regex("[^a-z0-9_-]"), "_").take(80)
}
