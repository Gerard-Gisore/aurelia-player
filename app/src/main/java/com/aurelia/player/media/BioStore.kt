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
        // Lesser-known names: try TheAudioDB (public test key), then French Wikipedia.
        val more = audioDb(name, artist, album) ?: french(name, artist, album) ?: return NONE
        prefs.edit().putString(query, more).apply()
        return more
    }

    private fun audioDb(name: String, artist: String, album: Boolean): String? = runCatching {
        fun enc(v: String) = URLEncoder.encode(v, "UTF-8")
        val base = "https://www.theaudiodb.com/api/v1/json/123/"
        val url = if (!album) base + "search.php?s=" + enc(name) else base + "searchalbum.php?s=" + enc(artist) + "&a=" + enc(name)
        if (album && artist.isBlank()) return null
        val row = JSONObject(getText(url)).getJSONArray(if (album) "album" else "artists").getJSONObject(0)
        if (norm(row.getString(if (album) "strAlbum" else "strArtist")) != norm(name)) return null
        val field = listOf(if (album) "strDescriptionEN" else "strBiographyEN", if (album) "strDescription" else "strBiography")
            .firstOrNull { !row.isNull(it) && row.optString(it).length > 40 } ?: return null
        name + "\n\n" + row.getString(field).trim() + "\n\nSource: TheAudioDB"
    }.getOrNull()

    private fun french(name: String, artist: String, album: Boolean): String? = runCatching {
        val pages = JSONObject(getText(
            "https://fr.wikipedia.org/w/api.php?action=query&format=json&prop=extracts&exintro=1&explaintext=1" +
                "&generator=search&gsrlimit=6&gsrsearch=" + URLEncoder.encode("$name $artist".trim(), "UTF-8")
        )).getJSONObject("query").getJSONObject("pages")
        val words = Regex(if (album) "(?i)\\b(album|mixtape)\\b" else "(?i)\\b(chanteu|rappeu|musicien|auteur-compositeur|groupe)")
        pages.keys().asSequence().map { pages.getJSONObject(it) }.sortedBy { it.optInt("index") }
            .firstOrNull {
                norm(it.optString("title").substringBefore(" (")) == norm(name) &&
                    words.containsMatchIn(it.optString("extract").take(400)) &&
                    (!album || artist.isBlank() || norm(it.optString("extract")).contains(norm(artist)))
            }?.let { it.getString("title") + "\n\n" + it.getString("extract").trim() + "\n\nSource: Wikipédia (FR)" }
    }.getOrNull()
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
    private val tried = java.util.Collections.synchronizedSet(HashSet<String>())

    /** Blank results from earlier runs are tried again once per app start. */
    fun known(artist: String) = norm(main(artist)).let { !codes[it].isNullOrBlank() || it in tried }

    private fun audioDbCountry(name: String): String? = runCatching {
        val row = JSONObject(getText("https://www.theaudiodb.com/api/v1/json/123/search.php?s=" +
            URLEncoder.encode(name, "UTF-8"))).getJSONArray("artists").getJSONObject(0)
        if (norm(row.getString("strArtist")) != norm(name)) return null
        row.optString("strCountryCode").uppercase().takeIf { it in Locale.getISOCountries() }
    }.getOrNull()

    private val DEMONYMS = ("Rwandan:RW Burundian:BI Ugandan:UG Kenyan:KE Tanzanian:TZ Congolese:CD Nigerian:NG Ghanaian:GH " +
        "South-African:ZA Ivorian:CI Senegalese:SN Cameroonian:CM Malian:ML Ethiopian:ET Zambian:ZM Zimbabwean:ZW Angolan:AO " +
        "Egyptian:EG Moroccan:MA American:US British:GB English:GB Scottish:GB Irish:IE Canadian:CA Jamaican:JM Trinidadian:TT " +
        "Barbadian:BB French:FR Belgian:BE German:DE Dutch:NL Swedish:SE Norwegian:NO Danish:DK Italian:IT Spanish:ES " +
        "Portuguese:PT Australian:AU Brazilian:BR Colombian:CO Mexican:MX Argentine:AR Cuban:CU Japanese:JP Korean:KR Indian:IN")
        .split(" ").associate { it.substringBefore(":").replace("-", " ") to it.substringAfter(":") }

    /** The first nationality named in the biography's opening lines. */
    private fun bioCountry(c: Context, name: String): String? {
        val head = BioStore.about(c, "$name musician", false).takeIf { it != BioStore.NONE }?.substringAfter("\n\n")?.take(250) ?: return null
        return DEMONYMS.entries.mapNotNull { (word, code) -> head.indexOf(word).takeIf { it >= 0 }?.let { it to code } }
            .minByOrNull { it.first }?.second
    }

    /** One request; MusicBrainz allows about one per second. Blocking. */
    fun lookUp(c: Context, artist: String) {
        runCatching {
            val wanted = main(artist)
            val found = JSONObject(getText("https://musicbrainz.org/ws/2/artist?fmt=json&limit=3&query=" +
                URLEncoder.encode("artist:\"$wanted\"", "UTF-8"))).getJSONArray("artists")
            val match = (0 until found.length()).map { found.getJSONObject(it) }
                .firstOrNull { norm(it.optString("name")) == norm(wanted) && it.optInt("score") >= 90 }
            val code = match?.optString("country").orEmpty().takeIf { it.length == 2 && it != "XW" && it != "XE" }
                ?: audioDbCountry(wanted) ?: bioCountry(c, wanted) ?: ""
            tried.add(norm(wanted))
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
