package com.aurelia.player.ui

import androidx.lifecycle.viewModelScope
import com.aurelia.player.media.ArtStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** While online, quietly saves every library artist's photo and biography, and album descriptions. */
fun PlayerViewModel.saveForOffline() {
    viewModelScope.launch {
        kotlinx.coroutines.yield()
        combine(isOnline, allTracks) { online, tracks -> online to tracks }
            .distinctUntilChanged { a, b -> a.first == b.first && a.second.size == b.second.size }.collectLatest { (online, tracks) ->
            if (!online) return@collectLatest
            delay(30_000) // let the app settle before any background work
            val app = getApplication<android.app.Application>()
            com.aurelia.player.media.Countries.load(app)
            tracks.map { it.artist }.distinct().filterNot { com.aurelia.player.media.Countries.known(it) }.forEach {
                withContext(Dispatchers.IO) { com.aurelia.player.media.Countries.lookUp(app, it) }
                delay(2_500)
            }
            val seen = app.getSharedPreferences("aurelia_covers_checked", 0)
            tracks.filterNot { seen.contains(it.uri) }.forEach {
                val asked = withContext(Dispatchers.IO) { saveCover(app, it.uri, it.artist, it.title) }
                seen.edit().putBoolean(it.uri, true).apply()
                delay(if (asked) 3_000 else 150)
            }
            tracks.map { it.artist.substringBefore(",").trim() }.distinct().filter { it.isNotBlank() }.forEach { artist ->
                withContext(Dispatchers.IO) { ArtStore.artistPhoto(getApplication(), artist) }
                about("$artist musician")
                delay(2_500) // the free services limit how fast we may ask
            }
            tracks.distinctBy { it.album }.filter { it.album.isNotBlank() }.forEach {
                about("${it.album} | ${it.artist} album")
                delay(2_500)
            }
        }
    }
}

/** For songs with no embedded or saved cover, fetches one from the iTunes catalogue. True if it asked online. */
private fun saveCover(context: android.content.Context, uri: String, artist: String, title: String): Boolean {
    val file = ArtStore.trackArt(context, uri)
    if (file.exists()) return false
    val embedded = runCatching {
        val reader = android.media.MediaMetadataRetriever()
        try { reader.setDataSource(context, android.net.Uri.parse(uri)); reader.embeddedPicture != null }
        finally { reader.release() }
    }.getOrDefault(true)
    if (embedded) return false
    runCatching {
        val term = java.net.URLEncoder.encode("$artist $title", "UTF-8")
        val hits = org.json.JSONObject(java.net.URL("https://itunes.apple.com/search?entity=song&limit=5&term=$term").readText())
            .getJSONArray("results")
        val hit = (0 until hits.length()).map { hits.getJSONObject(it) }
            .first { it.optString("artistName").contains(artist.substringBefore(",").trim(), true) }
        val bytes = java.net.URL(hit.getString("artworkUrl100").replace("100x100", "600x600")).readBytes()
        file.writeBytes(bytes)
    }
    return true
}
