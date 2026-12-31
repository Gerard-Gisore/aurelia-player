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
    con.setRequestProperty("User-Agent", "AureliaPlayer/3.50 (Android)")
    return con.getInputStream().bufferedReader().use { it.readText() }
}

private fun norm(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
    .lowercase().filter { it.isLetterOrDigit() }

/**
 * Wikipedia text that is only accepted when the page really matches this artist, album, or genre.
 * - Bumped cache store to aurelia_about_v4 to clear previous mismatched entries (e.g. "Rage (music genre)").
 * - Added explicit alias mapping for composite/slash genres like "Rap/Hip Hop" -> "Hip-hop music".
 */
object BioStore {
    private val MUSIC = Regex("(?i)\\b(singer|rapper|songwriter|musician|band|record producer|dj|duo|vocalist|girl group|boy band|musical group)\\b")
    private val ALBUM = Regex("(?i)\\b(album|mixtape|extended play|EP|soundtrack)\\b")
    private val GENRE = Regex("(?i)\\b(music genre|musical genre|genre of|style of music|musical style|form of music|subgenre)\\b")
    private val AFRICAN = Regex("(?i)(nigeria|ghana|afro|africa|kenya|tanzania|uganda|rwanda|congo|cameroon)")
    const val NONE = "No description found for this one yet."

    private const val CACHE_PREFS = "aurelia_about_v4"

    private val GENRE_ALIASES = mapOf(
        "rap/hip hop" to "Hip-hop music",
        "hip-hop/rap" to "Hip-hop music",
        "hip hop/rap" to "Hip-hop music",
        "hip hop" to "Hip-hop music",
        "hip-hop" to "Hip-hop music",
        "rap" to "Rapping",
        "r&b" to "Rhythm and blues",
        "rnb" to "Rhythm and blues",
        "r&b/soul" to "Contemporary R&B",
        "contemporary r&b" to "Contemporary R&B",
        "afrobeats" to "Afrobeats",
        "afrobeat" to "Afrobeat",
        "afro" to "Afrobeats",
        "amapiano" to "Amapiano",
        "drill" to "Drill music",
        "trap" to "Trap music",
        "pop" to "Pop music",
        "rock" to "Rock music",
        "alt rock" to "Alternative rock",
        "alternative" to "Alternative rock",
        "indie" to "Indie rock",
        "jazz" to "Jazz",
        "reggae" to "Reggae",
        "dancehall" to "Dancehall",
        "gospel" to "Gospel music",
        "christian" to "Christian music",
        "soul" to "Soul music",
        "funk" to "Funk",
        "blues" to "Blues",
        "country" to "Country music",
        "latin" to "Latin music",
        "reggaeton" to "Reggaeton",
        "classical" to "Classical music",
        "electronic" to "Electronic music",
        "electro" to "Electro (music)",
        "edm" to "Electronic dance music",
        "house" to "House music",
        "techno" to "Techno",
        "dance" to "Dance music",
        "disco" to "Disco",
        "metal" to "Heavy metal music",
        "punk" to "Punk rock",
        "folk" to "Folk music",
        "k-pop" to "K-pop",
        "lo-fi" to "Lo-fi music",
        "soundtrack" to "Soundtrack"
    )

    private fun fetchExactTitle(title: String): String? = runCatching {
        val url = "https://en.wikipedia.org/w/api.php?action=query&format=json&redirects=1" +
            "&prop=extracts&exintro=1&explaintext=1&titles=" + URLEncoder.encode(title, "UTF-8")
        val pages = JSONObject(getText(url)).getJSONObject("query").getJSONObject("pages")
        val key = pages.keys().next()
        if (key == "-1") return null
        val page = pages.getJSONObject(key)
        val extract = page.optString("extract").trim()
        if (extract.length < 40) return null
        page.getString("title") + "\n\n" + extract
    }.getOrNull()

    /** Query forms: "Name musician", "Album | Artist album", "Genre genre". Blocking. */
    fun about(c: Context, query: String, afro: Boolean): String {
        val prefs = c.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
        prefs.getString(query, null)?.let { return it }

        if (query.endsWith(" genre")) {
            val rawGenre = query.removeSuffix(" genre").trim()
            val lower = rawGenre.lowercase(Locale.ENGLISH)
            val alias = GENRE_ALIASES[lower]
                ?: GENRE_ALIASES.entries.firstOrNull { lower == it.key || lower.contains("/") && lower.split("/").any { part -> part.trim() == it.key } }?.value

            val exact = alias?.let { fetchExactTitle(it) }
            if (exact != null) {
                prefs.edit().putString(query, exact).apply()
                return exact
            }

            // Fallback: verify candidate title & extract genuinely match the requested genre tokens
            val tokens = rawGenre.split("/", "&", ",", "-", " ")
                .map { norm(it) }
                .filter { it.length >= 3 && it != "music" && it != "genre" }
            val text = runCatching {
                val pages = JSONObject(getText(
                    "https://en.wikipedia.org/w/api.php?action=query&format=json&prop=extracts&exintro=1&explaintext=1" +
                        "&generator=search&gsrlimit=6&gsrsearch=" + URLEncoder.encode("$rawGenre music genre", "UTF-8")
                )).getJSONObject("query").getJSONObject("pages")
                pages.keys().asSequence()
                    .map { pages.getJSONObject(it) }
                    .sortedBy { it.optInt("index") }
                    .firstOrNull { page ->
                        val titleNorm = norm(page.optString("title").substringBefore(" ("))
                        val extract = page.optString("extract")
                        val matchesTitle = tokens.isEmpty() || tokens.any { titleNorm.contains(it) }
                        matchesTitle && extract.length >= 40 && GENRE.containsMatchIn(extract.take(450))
                    }?.let { it.getString("title") + "\n\n" + it.getString("extract").trim() }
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
    private val AFRICA = setOf("DZ","AO","BJ","BW","BF","BI","CV","CM","CF","TD","KM","CG","CD","CI","DJ","EG","GQ","ER","SZ","ET","GA","GM","GH","GN","GW","KE","LS","LR","LY","MG","MW","ML","MR","MU","MA","MZ","NA","NE","NG","RW","ST","SN","SC","SL","SO","ZA","SS","SD","TZ","TG","TN","UG","ZM","ZW")
    private val EUROPE = setOf("AL","AD","AT","BY","BE","BA","BG","HR","CY","CZ","DK","EE","FI","FR","DE","GR","HU","IS","IE","IT","LV","LI","LT","LU","MT","MD","MC","ME","NL","MK","NO","PL","PT","RO","RU","SM","RS","SK","SI","ES","SE","CH","UA","GB","VA","XK")
    private val AMERICAS = setOf("AG","AR","BS","BB","BZ","BO","BR","CA","CL","CO","CR","CU","DM","DO","EC","SV","GD","GT","GY","HT","HN","JM","MX","NI","PA","PY","PE","KN","LC","VC","SR","TT","US","UY","VE")
    private val OCEANIA = setOf("AU","FJ","KI","MH","FM","NR","NZ","PW","PG","WS","SB","TO","TV","VU")
    fun regionOf(code: String): String = when (code.uppercase()) {
        in AFRICA -> "Africa"; in EUROPE -> "Europe"; in AMERICAS -> "Americas"; in OCEANIA -> "Oceania"; else -> "Asia"
    }
    fun allWorldCodes(): List<String> = Locale.getISOCountries().filter { it.length == 2 && name(it).isNotBlank() && name(it) != it }.sortedBy { name(it) }
    fun flag(code: String): String =
        if (code.length != 2) "🏳" else code.uppercase().map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
    private val tried = java.util.Collections.synchronizedSet(HashSet<String>())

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

    private fun bioCountry(c: Context, name: String): String? {
        val head = BioStore.about(c, "$name musician", false).takeIf { it != BioStore.NONE }?.substringAfter("\n\n")?.take(250) ?: return null
        return DEMONYMS.entries.mapNotNull { (word, code) -> head.indexOf(word).takeIf { it >= 0 }?.let { it to code } }
            .minByOrNull { it.first }?.second
    }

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
        val cache = c.getSharedPreferences("aurelia_about_v4", Context.MODE_PRIVATE)
        cache.getString("country_$code", null)?.let { return it }
        val countryName = name(code)
        return runCatching {
            val pages = JSONObject(getText(
                "https://en.wikipedia.org/w/api.php?action=query&format=json&prop=extracts&exintro=1&explaintext=1" +
                    "&generator=search&gsrlimit=4&gsrsearch=" + URLEncoder.encode("Music of $countryName", "UTF-8")
            )).getJSONObject("query").getJSONObject("pages")
            val text = pages.keys().asSequence().map { pages.getJSONObject(it) }
                .sortedBy { it.optInt("index") }
                .firstOrNull { norm(it.optString("title")).contains(norm(countryName)) }
                ?.optString("extract")?.trim()
                ?.takeIf { it.length >= 40 }
                ?: return "No music story found for $countryName yet."
            cache.edit().putString("country_$code", text).apply()
            text
        }.getOrDefault("Connect to the internet to load this country's music story.")
    }
}

/** Charts from Deezer, refreshed twice daily (every 12h) so suggestions stay fresh, kept for offline use. */
object Charts {
    val GENRES = listOf("All" to 0, "Pop" to 132, "Hip-Hop" to 116, "R&B" to 165, "African" to 2, "Rock" to 152,
        "Dance" to 113, "Latin" to 197, "Reggae" to 144, "Jazz" to 129, "Classical" to 98, "Electro" to 106)

    private fun tracks(d: JSONArray) = (0 until d.length()).map { i ->
        val o = d.getJSONObject(i)
        OnlineTrackItem("dz_${o.getLong("id")}", o.getString("title"), o.getJSONObject("artist").getString("name"),
            artworkUrl = o.optJSONObject("album")?.optString("cover_big"))
    }

    private fun cached(c: Context, key: String, force: Boolean = false, fetch: () -> List<OnlineTrackItem>): List<OnlineTrackItem> {
        val prefs = c.getSharedPreferences("aurelia_charts", Context.MODE_PRIVATE)
        val saved = MixCodec.decode(prefs.getString(key, "[]").orEmpty()).firstOrNull()?.tracks.orEmpty()
        val halfDay = System.currentTimeMillis() / 43_200_000L
        if (!force && saved.isNotEmpty() && prefs.getLong("halfday_$key", 0) == halfDay) return saved
        val fresh = runCatching(fetch).getOrDefault(emptyList())
        if (fresh.isEmpty()) return saved
        prefs.edit().putString(key, MixCodec.encode(listOf(OnlineMix(key, fresh))))
            .putLong("halfday_$key", halfDay)
            .apply()
        return fresh
    }

    fun genre(c: Context, id: Int, force: Boolean = false) = cached(c, "g$id", force) {
        tracks(JSONObject(getText("https://api.deezer.com/chart/$id/tracks?limit=40")).getJSONArray("data"))
    }

    private fun normKey(a: String, t: String) = "${a.lowercase().trim()}ert{}${t.lowercase().trim()}"
    private fun appleRssCountry(code: String): List<OnlineTrackItem> = runCatching {
        val cc = code.lowercase()
        val arr = JSONObject(getText("https://rss.applemarketingtools.com/api/v2/$cc/music/most-played/30/songs.json")).optJSONObject("feed")?.optJSONArray("results") ?: return emptyList()
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val t = o.optString("name").trim(); val a = o.optString("artistName").trim()
            if (t.isBlank() || a.isBlank()) null else OnlineTrackItem("am_${o.optString("id").ifBlank { "${cc}_$i" }}", t, a, artworkUrl = o.optString("artworkUrl100").replace("100x100bb", "600x600bb").ifBlank { null })
        }
    }.getOrDefault(emptyList())
    private fun deezerCountryPlaylists(n: String): List<OnlineTrackItem> {
        for (q in listOf("Top $n", "Top 50 $n", "$n Hits", "$n Music")) {
            val found = runCatching {
                val ls = JSONObject(getText("https://api.deezer.com/search/playlist?limit=3&q=" + URLEncoder.encode(q, "UTF-8"))).optJSONArray("data") ?: return@runCatching emptyList()
                for (i in 0 until ls.length()) {
                    val pid = ls.optJSONObject(i)?.optLong("id") ?: continue
                    val items = tracks(JSONObject(getText("https://api.deezer.com/playlist/$pid/tracks?limit=40")).optJSONArray("data") ?: continue)
                    if (items.size >= 5) return@runCatching items
                }; emptyList()
            }.getOrDefault(emptyList())
            if (found.isNotEmpty()) return found
        }; return emptyList()
    }
    private fun itunesFallbackCountry(code: String, n: String): List<OnlineTrackItem> = runCatching {
        val arr = JSONObject(getText("https://itunes.apple.com/search?term=" + URLEncoder.encode(n, "UTF-8") + "&country=${code.uppercase()}&media=music&entity=song&limit=25")).optJSONArray("results") ?: return emptyList()
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val t = o.optString("trackName").trim(); val a = o.optString("artistName").trim()
            if (t.isBlank() || a.isBlank()) null else OnlineTrackItem("it_${o.optLong("trackId")}", t, a, artworkUrl = o.optString("artworkUrl100").replace("100x100bb", "600x600bb").ifBlank { null })
        }
    }.getOrDefault(emptyList())
    private fun musicBrainzLocalTracks(code: String): List<OnlineTrackItem> = runCatching {
        val cc = code.uppercase()
        val url = "https://musicbrainz.org/ws/2/artist/?query=country:$cc&fmt=json&limit=20"
        val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        conn.connectTimeout = 8000; conn.readTimeout = 8000
        conn.setRequestProperty("User-Agent", "AureliaPlayer/3.70 (https://github.com/Gerard-Gisore/aurelia-player)")
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val artists = JSONObject(body).optJSONArray("artists") ?: return emptyList()
        val names = (0 until artists.length()).mapNotNull { i ->
            val o = artists.optJSONObject(i) ?: return@mapNotNull null
            if (!o.optString("country").equals(cc, ignoreCase = true)) return@mapNotNull null
            o.optString("name").trim().takeIf { it.length >= 2 }
        }.distinct().take(12)
        val out = ArrayList<OnlineTrackItem>()
        for (artist in names) {
            val found = runCatching {
                val q = URLEncoder.encode("artist:\"$artist\"", "UTF-8")
                tracks(JSONObject(getText("https://api.deezer.com/search/track?limit=3&q=$q")).optJSONArray("data") ?: return@runCatching emptyList())
            }.getOrDefault(emptyList())
            out.addAll(found.take(3))
            if (out.size >= 36) break
        }
        out
    }.getOrDefault(emptyList())

    fun country(c: Context, code: String, force: Boolean = false): List<OnlineTrackItem> {
        val cc = code.uppercase(); val prefs = c.getSharedPreferences("aurelia_charts", Context.MODE_PRIVATE); val key = "c_local_$cc"
        val saved = MixCodec.decode(prefs.getString(key, "[]").orEmpty()).firstOrNull()?.tracks.orEmpty()
        val twoH = System.currentTimeMillis() / 7_200_000L
        if (!force && saved.isNotEmpty() && prefs.getLong("t2_$key", 0L) == twoH) return saved
        val n = Countries.name(cc).ifBlank { cc }; val m = LinkedHashMap<String, OnlineTrackItem>()
        musicBrainzLocalTracks(cc).forEach { m.putIfAbsent(normKey(it.artist, it.title), it) }
        if (m.size < 10) appleRssCountry(cc).forEach { m.putIfAbsent(normKey(it.artist, it.title), it) }
        if (m.size < 25) deezerCountryPlaylists(n).forEach { m.putIfAbsent(normKey(it.artist, it.title), it); if (m.size >= 40) return@forEach }
        if (m.size < 12) itunesFallbackCountry(cc, n).forEach { m.putIfAbsent(normKey(it.artist, it.title), it); if (m.size >= 40) return@forEach }
        val fresh = m.values.take(40).toList(); if (fresh.isEmpty()) return saved
        prefs.edit().putString(key, MixCodec.encode(listOf(OnlineMix(key, fresh)))).putLong("t2_$key", twoH).apply()
        return fresh
    }
}
