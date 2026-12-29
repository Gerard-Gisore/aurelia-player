package com.aurelia.player.media

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.net.URLEncoder

data class OnlineMix(val title: String, val tracks: List<OnlineTrackItem>)
data class RelatedAlbum(val id: Long, val title: String, val artist: String, val coverPath: String?)

/** Everything saved here survives offline: artwork, artist photos, related artists and albums. */
object ArtStore {
    private fun dir(c: Context) = File(c.filesDir, "aurelia_art_cache").apply { mkdirs() }
    private fun key(s: String) = s.lowercase().filter { it.isLetterOrDigit() }.take(60)
    private fun primary(name: String) =
        name.substringBefore(",").substringBefore(" feat").substringBefore(" ft.").trim()

    fun trackArt(c: Context, uri: String): File = File(dir(c), "track_${uri.substringAfterLast('/')}.jpg")
    fun artistFile(c: Context, name: String) = File(dir(c), "photo_${key(primary(name))}.jpg")

    private fun getJson(url: String): JSONObject {
        val con = URL(url).openConnection().apply { connectTimeout = 10_000; readTimeout = 15_000 }
        return JSONObject(con.getInputStream().bufferedReader().use { it.readText() })
    }

    private fun save(url: String, file: File): String? = runCatching {
        if (file.length() < 1024) {
            val tmp = File(file.path + ".tmp")
            URL(url).openStream().use { i -> tmp.outputStream().use { i.copyTo(it) } }
            tmp.renameTo(file)
        }
        file.absolutePath
    }.getOrNull()

    /** Exact name match only; a fuzzy match is how unrelated artists crept in. */
    private fun findArtist(name: String): JSONObject? {
        val wanted = key(primary(name))
        if (wanted.isEmpty()) return null
        val data = getJson("https://api.deezer.com/search/artist?limit=10&q=" +
            URLEncoder.encode(primary(name), "UTF-8")).optJSONArray("data") ?: return null
        return (0 until data.length()).map { data.getJSONObject(it) }
            .filter { key(it.optString("name")) == wanted }
            .maxByOrNull { it.optLong("nb_fan") }
    }

    /** Blocking; call on Dispatchers.IO. */
    fun artistPhoto(c: Context, name: String): File? {
        val file = artistFile(c, name)
        if (file.length() > 1024) return file
        runCatching { findArtist(name)?.optString("picture_big")?.let { save(it, file) } }
        return file.takeIf { it.length() > 1024 }
    }

    private fun prefs(c: Context) = c.getSharedPreferences("aurelia_related_v3", Context.MODE_PRIVATE)

    /** Returns related artist names; fetches and stores photos the first time. Blocking. */
    fun relatedArtists(c: Context, name: String, online: Boolean): List<String> {
        val k = "rel_" + key(primary(name))
        prefs(c).getString(k, null)?.let { raw ->
            val a = JSONArray(raw)
            return List(a.length()) { a.getString(it) }
        }
        if (!online) return emptyList()
        return runCatching {
            val id = findArtist(name)?.optLong("id") ?: return emptyList()
            val data = getJson("https://api.deezer.com/artist/$id/related?limit=8").getJSONArray("data")
            val names = (0 until data.length()).map { i ->
                val o = data.getJSONObject(i)
                save(o.optString("picture_big"), artistFile(c, o.getString("name")))
                o.getString("name")
            }
            if (names.isNotEmpty()) prefs(c).edit().putString(k, JSONArray(names).toString()).apply()
            names
        }.getOrDefault(emptyList())
    }

    fun relatedAlbums(c: Context, name: String, online: Boolean): List<RelatedAlbum> {
        val k = "alb_" + key(primary(name))
        prefs(c).getString(k, null)?.let { raw ->
            val a = JSONArray(raw)
            return List(a.length()) { i ->
                val o = a.getJSONObject(i)
                RelatedAlbum(o.getLong("id"), o.getString("title"), o.getString("artist"),
                    o.optString("cover").ifBlank { null })
            }
        }
        if (!online) return emptyList()
        val out = relatedArtists(c, name, true).take(5).flatMap { artist ->
            runCatching {
                val id = findArtist(artist)!!.getLong("id")
                val d = getJson("https://api.deezer.com/artist/$id/albums?limit=2").getJSONArray("data")
                (0 until d.length()).map { i ->
                    val o = d.getJSONObject(i)
                    val cover = save(o.optString("cover_big"), File(dir(c), "album_${o.getLong("id")}.jpg"))
                    RelatedAlbum(o.getLong("id"), o.getString("title"), artist, cover)
                }
            }.getOrDefault(emptyList())
        }
        if (out.isNotEmpty()) prefs(c).edit().putString(k, JSONArray(out.map {
            JSONObject().put("id", it.id).put("title", it.title).put("artist", it.artist).put("cover", it.coverPath.orEmpty())
        }).toString()).apply()
        return out
    }

    fun topTracks(name: String): List<OnlineTrackItem> = runCatching {
        val id = findArtist(name)!!.getLong("id")
        val d = getJson("https://api.deezer.com/artist/$id/top?limit=8").getJSONArray("data")
        (0 until d.length()).map { i ->
            val o = d.getJSONObject(i)
            OnlineTrackItem("dz_${o.getLong("id")}", o.getString("title"), o.getJSONObject("artist").getString("name"),
                artworkUrl = o.optJSONObject("album")?.optString("cover_big"))
        }
    }.getOrDefault(emptyList())

    private fun items(url: String): List<OnlineTrackItem> {
        val d = getJson(url).getJSONArray("data")
        return (0 until d.length()).map { i ->
            val o = d.getJSONObject(i)
            OnlineTrackItem("dz_${o.getLong("id")}", o.getString("title"), o.getJSONObject("artist").getString("name"),
                artworkUrl = o.optJSONObject("album")?.optString("cover_big"))
        }
    }

    /** Real title, artist, album, genre and year for a song, or empty when there is no confident match. */
    fun songTags(label: String): Map<String, String> = runCatching {
        val o = getJson("https://api.deezer.com/search?limit=1&q=" + URLEncoder.encode(label.replace(" - ", " "), "UTF-8"))
            .getJSONArray("data").getJSONObject(0)
        val title = o.getString("title")
        if (!key(label).contains(key(title.substringBefore("(")))) return@runCatching emptyMap<String, String>()
        val album = getJson("https://api.deezer.com/album/${o.getJSONObject("album").getLong("id")}")
        mapOf("title" to title, "artist" to o.getJSONObject("artist").getString("name"), "album" to album.getString("title"),
            "genre" to album.optJSONObject("genres")?.optJSONArray("data")?.optJSONObject(0)?.optString("name").orEmpty(),
            "date" to album.optString("release_date").take(4)).filterValues { it.isNotBlank() }
    }.getOrDefault(emptyMap())

    fun search(query: String): List<OnlineTrackItem> = runCatching {
        items("https://api.deezer.com/search?limit=12&q=" + URLEncoder.encode(query, "UTF-8"))
    }.getOrDefault(emptyList())

    /** Deezer's radio for this exact artist: songs in the same style. Saved for offline. */
    fun radio(c: Context, artist: String, online: Boolean): List<OnlineTrackItem> {
        val k = "radio_" + key(primary(artist))
        val saved = MixCodec.decode(prefs(c).getString(k, "[]").orEmpty()).firstOrNull()?.tracks.orEmpty()
        if (!online) return saved
        val fresh = runCatching {
            items("https://api.deezer.com/artist/${findArtist(artist)!!.getLong("id")}/radio?limit=25")
        }.getOrDefault(emptyList())
        if (fresh.isEmpty()) return saved
        prefs(c).edit().putString(k, MixCodec.encode(listOf(OnlineMix("radio", fresh)))).apply()
        return fresh
    }

    /** Coarse genre family, so "R&B/Soul" matches "R&B" but never Hip-Hop or Afrobeats. */
    fun family(g: String): String {
        val s = g.lowercase()
        return listOf("r&b" to listOf("r&b", "rnb", "soul"), "hiphop" to listOf("hip", "rap"),
            "afro" to listOf("afro", "amapiano"), "gospel" to listOf("gospel", "christian"))
            .firstOrNull { (_, keys) -> keys.any { it in s } }?.first ?: s.trim()
    }

    private fun itunes(term: String) = getJson("https://itunes.apple.com/search?entity=song&limit=8&term=" +
        java.net.URLEncoder.encode(term, "UTF-8")).getJSONArray("results")
        .let { a -> (0 until a.length()).map { a.getJSONObject(it) } }

    /** Songs by this artist and similar artists, kept only when the genre family matches. */
    fun sameGenre(c: Context, artist: String, title: String, genre: String, online: Boolean): List<OnlineTrackItem> {
        val k = "genre_" + key(primary(artist)) + "_" + key(title)
        val saved = MixCodec.decode(prefs(c).getString(k, "[]").orEmpty()).firstOrNull()?.tracks.orEmpty()
        if (!online || saved.isNotEmpty()) return saved
        val wanted = family(genre.ifBlank {
            runCatching { itunes(primary(artist) + " " + title).first().getString("primaryGenreName") }.getOrDefault("")
        })
        if (wanted.isBlank()) return emptyList()
        val artists = listOf(primary(artist)) + relatedArtists(c, artist, true).take(7)
        val found = artists.flatMap { name ->
            runCatching {
                itunes(name).filter {
                    family(it.optString("primaryGenreName")) == wanted && it.optString("artistName").contains(name, true)
                }.take(4).map {
                    OnlineTrackItem("it_" + it.getLong("trackId"), it.getString("trackName"), it.getString("artistName"),
                        it.optString("collectionName"), it.optString("artworkUrl100"))
                }
            }.getOrDefault(emptyList())
        }.distinctBy { it.title.lowercase() }.shuffled()
        if (found.isNotEmpty()) prefs(c).edit().putString(k, MixCodec.encode(listOf(OnlineMix("genre", found)))).apply()
        return found
    }

    fun albumTracks(album: RelatedAlbum): List<OnlineTrackItem> = runCatching {
        val d = getJson("https://api.deezer.com/album/${album.id}/tracks?limit=50").getJSONArray("data")
        (0 until d.length()).map { i ->
            val o = d.getJSONObject(i)
            OnlineTrackItem("dz_${o.getLong("id")}", o.getString("title"), album.artist, album.title, album.coverPath)
        }
    }.getOrDefault(emptyList())
}
