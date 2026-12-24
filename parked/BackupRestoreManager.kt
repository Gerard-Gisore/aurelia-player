package com.aurelia.player.data

import android.content.Context
import android.net.Uri
import com.aurelia.player.media.ArtworkRepository
import com.aurelia.player.ui.AureliaUiPrefs
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupRestoreManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val statsTracker: ListeningStatsTracker,
    private val artworkRepo: ArtworkRepository
) {
    private val schemaVersion = 1

    private val sharedPrefNames = listOf(
        "aurelia_ui_prefs_v33",
        "aurelia_meta_v1",
        "aurelia_related_v1",
        "aurelia_internet_v1",
        "aurelia_translate_v1",
        "aurelia_ext_artist_v1",
        "aurelia_similar_v1",
        "aurelia_downloads_v1"
    )

    suspend fun createBackup(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val root = JSONObject()
                .put("app", "Aurelia Music")
                .put("schemaVersion", schemaVersion)
                .put("createdAt", System.currentTimeMillis())
                .put("stats", statsTracker.exportJson())
                .put("artworkIndex", artworkRepo.exportIndexJson())

            val prefsObj = JSONObject()
            sharedPrefNames.forEach { name ->
                val p = context.getSharedPreferences(name, Context.MODE_PRIVATE)
                val inner = JSONObject()
                p.all.forEach { (k, v) ->
                    when (v) {
                        is Boolean, is Int, is Long, is Float, is Double, is String -> inner.put(k, v)
                        is Set<*> -> inner.put(k, JSONArray(v.toList()))
                    }
                }
                prefsObj.put(name, inner)
            }
            root.put("prefs", prefsObj)

            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(root.toString(2).toByteArray(Charsets.UTF_8))
            } ?: error("Could not open backup destination")

            "Backup saved (schema v$schemaVersion)"
        }
    }

    suspend fun restoreBackup(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("Could not read backup file")
            val root = JSONObject(raw)
            if (root.optString("app") != "Aurelia Music") {
                error("Selected file is not a valid Aurelia Music backup.")
            }
            val ver = root.optInt("schemaVersion", 0)
            if (ver !in 1..schemaVersion) {
                error("Unsupported backup schema version: $ver")
            }

            root.optJSONArray("stats")?.let { statsTracker.importJson(it) }
            root.optJSONObject("artworkIndex")?.let { artworkRepo.importIndexJson(it) }

            val prefsObj = root.optJSONObject("prefs")
            if (prefsObj != null) {
                sharedPrefNames.forEach { name ->
                    val inner = prefsObj.optJSONObject(name) ?: return@forEach
                    val edit = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
                    inner.keys().forEach { k ->
                        val v = inner.opt(k)
                        when (v) {
                            is Boolean -> edit.putBoolean(k, v)
                            is Int -> edit.putInt(k, v)
                            is Long -> edit.putLong(k, v)
                            is Double -> edit.putFloat(k, v.toFloat())
                            is String -> edit.putString(k, v)
                            is JSONArray -> {
                                val set = (0 until v.length()).map { v.optString(it) }.toSet()
                                edit.putStringSet(k, set)
                            }
                        }
                    }
                    edit.apply()
                }
            }
            AureliaUiPrefs.reload(context)
            "Restored Aurelia backup (schema v$ver)"
        }
    }
}
