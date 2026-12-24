package com.aurelia.player.audio

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import org.json.JSONArray
import org.json.JSONObject

/** Saves the queue, position and equalizer so they survive the process being killed. */
object PlaybackMemory {
    private fun prefs(c: Context) = c.getSharedPreferences("aurelia_session", Context.MODE_PRIVATE)

    fun saveQueue(c: Context, p: Player) {
        if (p.mediaItemCount == 0) return
        val arr = JSONArray()
        for (i in 0 until p.mediaItemCount) {
            val m = p.getMediaItemAt(i)
            arr.put(JSONObject().put("id", m.mediaId).put("uri", m.localConfiguration?.uri?.toString() ?: return)
                .put("title", m.mediaMetadata.title?.toString().orEmpty())
                .put("artist", m.mediaMetadata.artist?.toString().orEmpty())
                .put("album", m.mediaMetadata.albumTitle?.toString().orEmpty()))
        }
        prefs(c).edit().putString("queue", arr.toString()).apply()
        savePosition(c, p)
    }

    fun savePosition(c: Context, p: Player) {
        if (p.mediaItemCount == 0) return
        prefs(c).edit().putInt("index", p.currentMediaItemIndex).putLong("pos", p.currentPosition)
            .putBoolean("shuffle", p.shuffleModeEnabled).putInt("repeat", p.repeatMode).apply()
    }

    fun restore(c: Context, p: Player) {
        runCatching {
            val arr = JSONArray(prefs(c).getString("queue", null) ?: return)
            val items = List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                MediaItem.Builder().setMediaId(o.getString("id")).setUri(Uri.parse(o.getString("uri")))
                    .setMediaMetadata(MediaMetadata.Builder().setTitle(o.getString("title"))
                        .setArtist(o.getString("artist")).setAlbumTitle(o.getString("album")).build())
                    .build()
            }
            val s = prefs(c)
            p.setMediaItems(items, s.getInt("index", 0).coerceIn(0, items.lastIndex), s.getLong("pos", 0))
            p.shuffleModeEnabled = s.getBoolean("shuffle", false)
            p.repeatMode = s.getInt("repeat", Player.REPEAT_MODE_ALL)
            p.prepare()
        }
    }

    fun saveEq(c: Context, dsp: AudioDspController) {
        val e = dsp.eqSettings.value
        if (e.bandsMb.isEmpty()) return
        prefs(c).edit().putString("eq", JSONObject().put("on", e.enabled).put("preset", e.presetName)
            .put("bands", JSONArray(e.bandsMb)).put("bass", e.bassBoostStrength)
            .put("virt", e.virtualizerStrength).put("pre", e.preampMb).toString()).apply()
    }

    fun restoreEq(c: Context, dsp: AudioDspController) {
        runCatching {
            val o = JSONObject(prefs(c).getString("eq", null) ?: return)
            val bands = o.getJSONArray("bands")
            dsp.applyEq(dsp.eqSettings.value.copy(
                enabled = o.getBoolean("on"), presetName = o.getString("preset"),
                bandsMb = List(bands.length()) { bands.getInt(it) },
                bassBoostStrength = o.getInt("bass"), virtualizerStrength = o.getInt("virt"), preampMb = o.getInt("pre")
            ))
        }
    }
}
