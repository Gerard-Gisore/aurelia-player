package com.aurelia.player.media

import org.json.JSONArray
import org.json.JSONObject

object MixCodec {
    fun encode(mixes: List<OnlineMix>): String = JSONArray(mixes.map { m ->
        JSONObject().put("title", m.title).put("tracks", JSONArray(m.tracks.map {
            JSONObject().put("id", it.id).put("title", it.title).put("artist", it.artist).put("art", it.artworkUrl.orEmpty())
        }))
    }).toString()

    fun decode(raw: String): List<OnlineMix> = runCatching {
        val all = JSONArray(raw)
        List(all.length()) { i ->
            val m = all.getJSONObject(i)
            val t = m.getJSONArray("tracks")
            OnlineMix(m.getString("title"), List(t.length()) { k ->
                val o = t.getJSONObject(k)
                OnlineTrackItem(o.getString("id"), o.getString("title"), o.getString("artist"),
                    artworkUrl = o.optString("art").ifBlank { null })
            })
        }
    }.getOrDefault(emptyList())
}
