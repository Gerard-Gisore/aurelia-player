package com.aurelia.player.media

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

private fun getText(url: String): String {
    val con = URL(url).openConnection()
    con.connectTimeout = 10_000
    con.readTimeout = 15_000
    con.setRequestProperty("User-Agent", "AureliaPlayer/3.11 (Android)")
    return con.getInputStream().bufferedReader().use { it.readText() }
}

private fun norm(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
    .lowercase().filter { it.isLetterOrDigit() }

/** Wikipedia text that is only accepted when the page really is this artist or album. */
object BioStore {
    private val MUSIC = Regex("(?i)\\b(singer|rapper|songwriter|musician|band|record producer|dj|duo|vocalist|girl group|boy band|musical group)\\b")
    private val ALBUM = Regex("(?i)\\b(album|mixtape|extended play|EP|soundtrack)\\b")
    private val AFRICAN = Regex("(?i)(nigeria|ghana|afro|africa|kenya|tanzania|uganda|rwanda|congo|cameroon)")
    const val NONE = "No description found for this one yet."

    /** Query forms: "Name musician", "Album | Artist album". Blocking. */
    fun about(c: Context, query: String, afro: Boolean): String {
        val prefs = c.getSharedPreferences("aurelia_about_v3", Context.MODE_PRIVATE)
        prefs.getString(query, null)?.let { return it }
        if (query.endsWith(" genre")) {
            val genre = query.removeSuffix(" genre")
            val text = runCatching {
                val pages = JSONObject(getText(
                    "https://en.wikipedia.org/w/api.php?action=query&format=json&prop=extracts&exintro=1&explaintext=1" +
                        "&generator=search&gsrlimit=1&gsrsearch=" + URLEncoder.encode("$genre music genre", "UTF-8")
                )).getJSONObject("query").getJSONObject("pages")
                val page = pages.getJSONObject(pages.keys().next())
                page.getString("title") + "\n\n" + page.getString("extract").trim()
            }.getOrNull() ?: return NONE
            prefs.edit().putString(query, text).apply()
            return text
        }
        val album = query.endsWith(" album")
        val core = query.removeSuffix(" album").removeSuffix(" musician").trim()
        val name = core.substringBefore(" | ").substringBefore("(").substringBefore("[").trim()
        val artist = if (core.contains(" | ")) core.substringAfter(" | ").substringBefore(",").trim() else ""
        val searches = if (album) listOf("$name $artist album", "$name (album)")
            else listOf("$name singer", "$name rapper", "$name band", name)
        for (search in searches) {
            val found = runCatching {
                val pages = JSONObject(getText(
                    "https://en.wikipedia.org/w/api.php?action=query&format=json&prop=extracts&exintro=1&explaintext=1" +
                        "&generator=search&gsrlimit=6&gsrsearch=" + URLEncoder.encode(search, "UTF-8")
                )).getJSONObject("query").getJSONObject("pages")
                pages.keys().asSequence().map { pages.getJSONObject(it) }.sortedBy { it.optInt("index") }
                    .firstOrNull { page ->
                        val title = page.optString("title")
                        val text = page.optString("extract")
                        val head = text.take(400)
                        norm(title.substringBefore(" (")) == norm(name) && if (album)
                            ALBUM.containsMatchIn(head) && (artist.isBlank() || norm(text).contains(norm(artist)))
                        else MUSIC.containsMatchIn(head) && !ALBUM.containsMatchIn(title) &&
                            (!afro || AFRICAN.containsMatchIn(text))
                    }?.let { it.getString("title") + "\n\n" + it.getString("extract").trim() }
            }.getOrNull()
            if (found != null) {
                prefs.edit().putString(query, found).apply()
                return found
            }
        }
        return NONE
    }
}

/** Where each artist is from (MusicBrainz), saved for offline use. */
object Countries {
    private var codes = emptyMap<String, String>()

    private fun prefs(c: Context) = c.getSharedPreferences("aurelia_countries", Context.MODE_PRIVATE)
    private fun main(artist: String) = artist.substringBefore(",").substringBefore(" feat").substringBefore(" ft.").trim()

    fun load(c: Context) {
        codes = prefs(c).all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()
    }

    fun code(artist: String): String = codes[norm(main(artist))].orEmpty()
    fun name(code: String): String = Locale("", code).getDisplayCountry(Locale.ENGLISH)
    fun nameOf(artist: String): String = code(artist).let { if (it.isBlank()) "" else name(it) }
    fun flag(code: String): String =
        if (code.length != 2) "🏳" else code.uppercase().map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
    fun known(artist: String) = codes.containsKey(norm(main(artist)))

    /** One request; MusicBrainz allows about one per second. Blocking. */
    fun lookUp(c: Context, artist: String) {
        runCatching {
            val wanted = main(artist)
            val found = JSONObject(getText("https://musicbrainz.org/ws/2/artist?fmt=json&limit=3&query=" +
                URLEncoder.encode("artist:\"$wanted\"", "UTF-8"))).getJSONArray("artists")
            val match = (0 until found.length()).map { found.getJSONObject(it) }
                .firstOrNull { norm(it.optString("name")) == norm(wanted) && it.optInt("score") >= 90 }
            val code = match?.optString("country").orEmpty().takeIf { it.length == 2 && it != "XW" && it != "XE" }.orEmpty()
            prefs(c).edit().putString(norm(wanted), code).apply()
            codes = codes + (norm(wanted) to code)
        }
    }

    fun history(c: Context, code: String): String {
        val cache = c.getSharedPreferences("aurelia_about_v3", Context.MODE_PRIVATE)
        cache.getString("country_$code", null)?.let { return it }
        return runCatching {
            val pages = JSONObject(getText(
                "https://en.wikipedia.org/w/api.php?action=query&format=json&prop=extracts&exintro=1&explaintext=1" +
                    "&generator=search&gsrlimit=1&gsrsearch=" + URLEncoder.encode("Music of ${name(code)}", "UTF-8")
            )).getJSONObject("query").getJSONObject("pages")
            val text = pages.getJSONObject(pages.keys().next()).getString("extract").trim()
            cache.edit().putString("country_$code", text).apply()
            text
        }.getOrDefault("Connect to the internet to load this country's music story.")
    }
}

/** Charts from Deezer, refreshed daily and kept for offline use. */
object Charts {
    val GENRES = listOf("All" to 0, "Pop" to 132, "Hip-Hop" to 116, "R&B" to 165, "African" to 2, "Rock" to 152,
        "Dance" to 113, "Latin" to 197, "Reggae" to 144, "Jazz" to 129, "Classical" to 98, "Electro" to 106)

    private fun tracks(d: JSONArray) = (0 until d.length()).map { i ->
        val o = d.getJSONObject(i)
        OnlineTrackItem("dz_${o.getLong("id")}", o.getString("title"), o.getJSONObject("artist").getString("name"),
            artworkUrl = o.optJSONObject("album")?.optString("cover_big"))
    }

    private fun cached(c: Context, key: String, fetch: () -> List<OnlineTrackItem>): List<OnlineTrackItem> {
        val prefs = c.getSharedPreferences("aurelia_charts", Context.MODE_PRIVATE)
        val saved = MixCodec.decode(prefs.getString(key, "[]").orEmpty()).firstOrNull()?.tracks.orEmpty()
        val today = System.currentTimeMillis() / 86_400_000L
        if (saved.isNotEmpty() && prefs.getLong("day_$key", 0) == today) return saved
        val fresh = runCatching(fetch).getOrDefault(emptyList())
        if (fresh.isEmpty()) return saved
        prefs.edit().putString(key, MixCodec.encode(listOf(OnlineMix(key, fresh)))).putLong("day_$key", today).apply()
        return fresh
    }

    fun genre(c: Context, id: Int) = cached(c, "g$id") {
        tracks(JSONObject(getText("https://api.deezer.com/chart/$id/tracks?limit=40")).getJSONArray("data"))
    }

    fun country(c: Context, code: String) = cached(c, "c$code") {
        val lists = JSONObject(getText("https://api.deezer.com/search/playlist?limit=1&q=" +
            URLEncoder.encode("Top ${Countries.name(code)}", "UTF-8"))).getJSONArray("data")
        tracks(JSONObject(getText("https://api.deezer.com/playlist/${lists.getJSONObject(0).getLong("id")}/tracks?limit=40"))
            .getJSONArray("data"))
    }
}
