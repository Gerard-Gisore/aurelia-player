package com.aurelia.player.ai

import com.aurelia.player.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class AiReply(
    val text: String,
    val recommendedIds: List<Long> = emptyList(),
    val suggestedPlaylistName: String? = null,
    val autoCreatePlaylist: SmartPlaylistDraft? = null,
    val onlineSongs: List<com.aurelia.player.media.OnlineTrackItem> = emptyList(),
    val actions: List<org.json.JSONObject> = emptyList()
)

data class SmartPlaylistDraft(
    val name: String,
    val description: String,
    val category: String,
    val trackIds: List<Long>
)

@Singleton
class GeminiService @Inject constructor() {
    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private var cachedWorkingModel: String? = null

    private fun currentDateStr(): String =
        SimpleDateFormat("MMMM d, yyyy", Locale.US).format(Date())

    private fun currentTimeMood(): String {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (h) {
            in 5..10 -> "morning"
            in 11..16 -> "afternoon"
            in 17..20 -> "evening"
            else -> "late night"
        }
    }

    private fun discoverAvailableModels(apiKey: String, preferred: String): List<String> {
        val candidates = mutableListOf<String>()
        if (preferred.isNotBlank()) candidates.add(preferred.trim().removePrefix("models/"))
        cachedWorkingModel?.let { candidates.add(it) }

        runCatching {
            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models?key=$apiKey")
                .addHeader("x-goog-api-key", apiKey)
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val root = JSONObject(resp.body?.string().orEmpty())
                val arr = root.optJSONArray("models") ?: return@use
                val discovered = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val m = arr.getJSONObject(i)
                    val name = m.optString("name").removePrefix("models/")
                    val methods = m.optJSONArray("supportedGenerationMethods")?.toString().orEmpty()
                    if (name.contains("gemini") && methods.contains("generateContent") &&
                        !name.contains("vision") && !name.contains("embedding")
                    ) {
                        discovered.add(name)
                    }
                }
                val sorted = discovered.sortedByDescending {
                    when {
                        it.contains("2.5-flash") && !it.contains("lite") -> 100
                        it.contains("2.5-flash-lite") -> 90
                        it.contains("2.0-flash") -> 80
                        it.contains("flash") -> 60
                        else -> 10
                    }
                }
                candidates.addAll(sorted.take(5))
            }
        }

        candidates.addAll(listOf("gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-2.0-flash", "gemini-flash-lite-latest", "gemini-flash-latest"))
        return candidates.distinct()
    }

    private fun callGenerate(
        apiKey: String,
        preferredModel: String,
        systemPrompt: String,
        userPrompt: String,
        useJsonMode: Boolean = false,
        useWebSearch: Boolean = false
    ): Result<String> {
        val key = apiKey.trim()
        if (key.isEmpty()) {
            return Result.failure(Exception("No Gemini API key saved. Enter it in Settings → Gemini AI DJ."))
        }

        val models = discoverAvailableModels(key, preferredModel)
        var lastErr = "No reachable model"

        for (model in models) {
            // Try with Google Search grounding when requested; fall back cleanly if endpoint rejects tools
            val searchModes = if (useWebSearch) listOf(true, false) else listOf(false)
            for (enableSearch in searchModes) {
                val payload = JSONObject().apply {
                    put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
                    put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))))
                    val cfg = JSONObject()
                        .put("temperature", 0.72)
                        .put("maxOutputTokens", 16384)
                    if (useJsonMode && !enableSearch) {
                        cfg.put("responseMimeType", "application/json")
                    }
                    put("generationConfig", cfg)
                    if (enableSearch) {
                        put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
                    }
                }

                val req = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$key")
                    .addHeader("x-goog-api-key", key)
                    .post(payload.toString().toRequestBody(jsonType))
                    .build()

                try {
                    client.newCall(req).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (resp.isSuccessful) {
                            val root = JSONObject(body)
                            val parts = root.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                            val text = (0 until (parts?.length() ?: 0)).mapNotNull { parts?.optJSONObject(it) }
                                .filterNot { it.optBoolean("thought") }
                                .joinToString("") { it.optString("text") }
                            if (text.isNotBlank()) {
                                cachedWorkingModel = model
                                return Result.success(text)
                            }
                        } else {
                            val errMsg = runCatching { JSONObject(body).optJSONObject("error")?.optString("message") }.getOrNull()
                            lastErr = "HTTP ${resp.code} ($model): ${errMsg?.take(120) ?: "error"}"
                            // Retry once briefly on transient overload (503 / 429)
                            if (resp.code == 503 || resp.code == 429) {
                                Thread.sleep(850)
                            }
                            // If search tool caused 400/404, try next iteration without search
                            if (enableSearch && (resp.code == 400 || resp.code == 403)) return@use
                        }
                    }
                } catch (e: Throwable) {
                    lastErr = e.message ?: "Network error"
                }
            }
        }
        return Result.failure(Exception(lastErr))
    }


    /** Local smart fallback organizer used automatically if Gemini returns HTTP 503 or is unreachable. */
    fun buildLocalSmartPlaylists(tracks: List<Track>): List<SmartPlaylistDraft> {
        if (tracks.isEmpty()) return emptyList()
        val out = mutableListOf<SmartPlaylistDraft>()
        val byGenre = tracks
            .filter { it.genre.isNotBlank() && !it.genre.equals("Music", true) && !it.genre.equals("Unknown", true) }
            .groupBy { it.genre.trim() }
            .entries
            .sortedByDescending { it.value.size }
            .take(2)

        byGenre.forEach { (g, list) ->
            val ids = list.take(25).map { it.id }
            if (ids.isNotEmpty()) {
                out.add(SmartPlaylistDraft("$g Essentials", "Curated locally from your $g library.", "ai", ids))
            }
        }

        val favorites = tracks.filter { it.isFavorite || it.playCount >= 2 }.sortedByDescending { it.playCount }.take(25).map { it.id }
        if (favorites.isNotEmpty()) {
            out.add(SmartPlaylistDraft("Heavy Rotation", "Your most-played and favorite tracks.", "ai", favorites))
        }

        val moodName = when (currentTimeMood()) {
            "morning" -> "Morning Boost"
            "afternoon" -> "Afternoon Flow"
            "evening" -> "Evening Chill"
            else -> "Late Night Drift"
        }
        val recent = tracks.sortedByDescending { it.dateAdded }.take(20).map { it.id }
        if (recent.isNotEmpty()) {
            out.add(SmartPlaylistDraft(moodName, "Fresh additions ready for your ${currentTimeMood()}.", "ai", recent))
        }
        return out
    }

    suspend fun ask(
        apiKey: String,
        model: String,
        question: String,
        tracks: List<Track>,
        currentTrack: Track?
    ): AiReply = withContext(Dispatchers.IO) {
        val qLow = question.substringBefore("\n\n(App rules").lowercase()
        val wantsFreshHits = qLow.contains("hit") || qLow.contains("right now") || qLow.contains("outside") ||
            qLow.contains("trending") || qLow.contains("new music") || qLow.contains("latest") ||
            qLow.contains("current") || qLow.contains("chart") || qLow.contains("greatest") || qLow.contains("all time") || qLow.contains("all-time") || qLow.contains("best") || qLow.contains("search the web") || qLow.contains("2025") || qLow.contains("2026") || qLow.contains("christmas") || qLow.contains("holiday") || qLow.contains("new year")
        val wantsPlaylist = qLow.contains("playlist") || qLow.contains("create") || qLow.contains("build a") ||
            qLow.contains("make me a mix") || qLow.contains("make a mix")

        val catalog = tracks.take(700).joinToString("\n") {
            "${it.id}|${it.title}|${it.artist}|${it.genre}"
        }

        val systemPrompt = """
            You are Aurelia AI DJ, a live music curator and audio expert inside an Android music player.
            Today's date: ${currentDateStr()}.
            Local time mood: ${currentTimeMood()}.
            The listener's name (address them by it when natural): ${com.aurelia.player.ui.AureliaUiPrefs.userName.ifBlank { "not given" }}.
            Rules:
            - When the user asks for CURRENT / GLOBAL / TRENDING hits or songs OUTSIDE their library, use Google Search if available and recommend AT LEAST 6 fresh, current tracks that are NOT already in their local library list below. Double-check titles and artists against the user's library before answering.
            - When the user asks to CREATE, BUILD, or MAKE a playlist from their library, ALWAYS include "createPlaylist" with real numeric IDs from the provided library list.
            - When recommending songs the user already owns, put their exact numeric IDs in "recommendedIds".
            - The "reply" string must be complete on its own: when you announce songs, write every one of them inside it as a numbered "Title - Artist" list.
            - For a playlist, include EVERY library track that fits, not a sample. Also set "matchGenres" and "matchArtists" inside createPlaylist when whole genres or artists belong.
            - Songs that are NOT in the library are welcome and expected when the user asks for hits, charts, holidays or music outside their library. Put every one of them in "onlineSongs" as {"title":"","artist":""}. For such a playlist give at least 20 songs in total.
            - Answer ANY request or question fully and naturally, music or not; the JSON is only the envelope for your reply.
            - When asked to DO something, add it to "actions": {"type":"play|shuffle|queue|pause|resume|next|sleep|favorite|download","query":"artist, title, album or genre","minutes":30}. Several are allowed. Use [] when nothing is asked.
            - A playlist is not limited to the library: when it needs songs the listener does not own, still fill "createPlaylist" and put those songs in "onlineSongs". The app keeps them in the playlist as pending downloads.
            - Return strictly JSON:
            {"actions":[],"onlineSongs":[],"reply":"...","recommendedIds":[123,456],"suggestedPlaylistName":"Optional Name","createPlaylist":{"name":"Playlist Name","description":"Short vibe description","trackIds":[123,456]}}
            (Set "createPlaylist" to null if the user did not ask to create/build a playlist.)
        """.trimIndent()

        val userPrompt = """
            Now playing: ${currentTrack?.let { "\"${it.title}\" by ${it.artist} (${it.album}, ${it.genre})" } ?: "None"}
            User's local library (${tracks.size} tracks, compact id|title|artist|genre, showing up to 700):
            $catalog

            User request: $question
        """.trimIndent()

        val res = callGenerate(
            apiKey = apiKey,
            preferredModel = model,
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            useJsonMode = !wantsFreshHits,
            useWebSearch = wantsFreshHits
        )
        if (res.isFailure) {
            if (wantsPlaylist && tracks.isNotEmpty()) {
                val localDraft = buildLocalSmartPlaylists(tracks).firstOrNull()
                if (localDraft != null) {
                    return@withContext AiReply(
                        text = "Gemini is temporarily busy, so I built \"${localDraft.name}\" directly from your local library.",
                        recommendedIds = localDraft.trackIds,
                        suggestedPlaylistName = localDraft.name,
                        autoCreatePlaylist = localDraft
                    )
                }
            }
            return@withContext AiReply("Gemini error: ${res.exceptionOrNull()?.message}")
        }
        val raw = res.getOrThrow()
        val clean = raw.replace("```json", "").replace("```", "").trim()
        val first = clean.indexOf('{')
        val last = clean.lastIndexOf('}')
        if (first >= 0 && last > first) {
            runCatching {
                val obj = JSONObject(clean.substring(first, last + 1))
                val validIds = tracks.map { it.id }.toSet()
                val recArr = obj.optJSONArray("recommendedIds")
                val ids = mutableListOf<Long>()
                if (recArr != null) {
                    for (i in 0 until recArr.length()) {
                        val id = recArr.optLong(i)
                        if (validIds.contains(id)) ids.add(id)
                    }
                }
                var draft: SmartPlaylistDraft? = null
                val cp = obj.optJSONObject("createPlaylist")
                if (cp != null) {
                    val cpArr = cp.optJSONArray("trackIds")
                    val cpIds = mutableListOf<Long>()
                    if (cpArr != null) {
                        for (i in 0 until cpArr.length()) {
                            val id = cpArr.optLong(i)
                            if (validIds.contains(id)) cpIds.add(id)
                        }
                    }
                    cpIds.addAll(matching(cp, tracks).filterNot { it in cpIds })
                    if (cpIds.isNotEmpty() || (obj.optJSONArray("onlineSongs")?.length() ?: 0) > 0) {
                        draft = SmartPlaylistDraft(
                            name = cp.optString("name", obj.optString("suggestedPlaylistName", "AI Mix")),
                            description = cp.optString("description", "Created by Aurelia AI DJ"),
                            category = "ai",
                            trackIds = cpIds
                        )
                    }
                }
                // Fallback: if user explicitly asked for a playlist and recommendedIds is non-empty
                if (draft == null && wantsPlaylist && ids.isNotEmpty()) {
                    draft = SmartPlaylistDraft(
                        name = obj.optString("suggestedPlaylistName").ifBlank { "AI DJ Mix" },
                        description = "Created by Aurelia AI DJ",
                        category = "ai",
                        trackIds = ids
                    )
                }
                val online = obj.optJSONArray("onlineSongs")?.let { arr ->
                    (0 until arr.length()).mapNotNull { n ->
                        val o = arr.optJSONObject(n) ?: return@mapNotNull null
                        val t = o.optString("title")
                        val who = o.optString("artist")
                        if (t.isBlank()) null else com.aurelia.player.media.OnlineTrackItem("ai_$n", t, who)
                    }
                }.orEmpty()
                return@withContext AiReply(
                    onlineSongs = online,
                    actions = obj.optJSONArray("actions")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty(),
                    text = obj.optString("reply", raw).replace("**", "").trim(),
                    recommendedIds = if (ids.isNotEmpty()) ids else draft?.trackIds.orEmpty(),
                    suggestedPlaylistName = obj.optString("suggestedPlaylistName").takeIf { it.isNotBlank() } ?: draft?.name,
                    autoCreatePlaylist = draft
                )
            }
        }
        AiReply(text = raw.replace("**", "").trim())
    }

    /** Expands the model's genre/artist criteria so playlists hold every matching song. */
    private fun matching(o: JSONObject, tracks: List<Track>): List<Long> {
        fun set(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it).trim().lowercase() } }
            ?.filter { it.isNotBlank() }?.toSet().orEmpty()
        val genres = set("matchGenres")
        val artists = set("matchArtists")
        return tracks.filter { it.genre.lowercase() in genres || it.artist.lowercase() in artists }.map { it.id }
    }

    suspend fun autoOrganizePlaylists(
        apiKey: String,
        model: String,
        tracks: List<Track>
    ): Result<List<SmartPlaylistDraft>> = withContext(Dispatchers.IO) {
        if (tracks.isEmpty()) return@withContext Result.failure(Exception("Your library is empty."))
        // Compact catalog capped at 80 tracks to avoid mobile network timeouts
        val catalog = tracks.take(700).joinToString("\n") {
            "${it.id}|${it.title}|${it.artist}|${it.genre}"
        }
        val systemPrompt = """
            Organize the user's library into 4 cohesive playlists by genre & mood (include ${currentTimeMood()}).
            ONLY use exact numeric track IDs from the provided list. Include EVERY track that fits each playlist, not a sample.
            For each playlist you may add "matchGenres":[] and "matchArtists":[] listing whole genres or artists that belong.
            Return strictly JSON:
            {"playlists":[{"name":"...","description":"...","category":"ai","trackIds":[1,2,3]}]}
        """.trimIndent()

        val res = callGenerate(
            apiKey = apiKey,
            preferredModel = model,
            systemPrompt = systemPrompt,
            userPrompt = catalog,
            useJsonMode = true,
            useWebSearch = false
        )
        if (res.isFailure) return@withContext Result.failure(res.exceptionOrNull()!!)
        val raw = res.getOrThrow().replace("```json", "").replace("```", "").trim()
        val first = raw.indexOf('{')
        val last = raw.lastIndexOf('}')
        if (first < 0 || last <= first) return@withContext Result.failure(Exception("AI returned invalid playlist format."))

        runCatching {
            val obj = JSONObject(raw.substring(first, last + 1))
            val arr = obj.optJSONArray("playlists") ?: JSONArray()
            val validIds = tracks.map { it.id }.toSet()
            val out = mutableListOf<SmartPlaylistDraft>()
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                val idsArr = item.optJSONArray("trackIds") ?: JSONArray()
                val ids = mutableListOf<Long>()
                for (j in 0 until idsArr.length()) {
                    val id = idsArr.optLong(j)
                    if (validIds.contains(id)) ids.add(id)
                }
                ids.addAll(matching(item, tracks).filterNot { it in ids })
                if (ids.isNotEmpty()) {
                    out.add(
                        SmartPlaylistDraft(
                            name = item.optString("name", "AI Mix"),
                            description = item.optString("description", ""),
                            category = item.optString("category", "ai"),
                            trackIds = ids
                        )
                    )
                }
            }
            out
        }
    }
}
