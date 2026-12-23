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
import java.util.Calendar
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class AiReply(
    val text: String,
    val recommendedIds: List<Long> = emptyList(),
    val suggestedPlaylistName: String? = null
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
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private var cachedWorkingModel: String? = null

    private fun currentTimeMood(): String {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (h) {
            in 5..10 -> "morning"
            in 11..16 -> "afternoon"
            in 17..20 -> "evening"
            else -> "late night"
        }
    }

    /**
     * Queries Google's /models endpoint to discover the actual live Gemini model
     * supported by the user's API key, preventing blind 404 model-deprecated errors.
     */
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
                    if (name.contains("gemini") && methods.contains("generateContent") && !name.contains("vision") && !name.contains("embedding")) {
                        discovered.add(name)
                    }
                }
                // Prefer flash models for speed
                val sorted = discovered.sortedByDescending {
                    when {
                        it.contains("2.5-flash") && !it.contains("lite") -> 100
                        it.contains("2.5-flash-lite") -> 90
                        it.contains("2.0-flash") -> 80
                        it.contains("1.5-flash") -> 70
                        it.contains("flash") -> 60
                        else -> 10
                    }
                }
                candidates.addAll(sorted.take(5))
            }
        }

        candidates.addAll(listOf("gemini-flash-latest", "gemini-flash-lite-latest", "gemini-2.5-flash", "gemini-2.5-flash-lite"))
        candidates.removeAll { it.startsWith("gemini-1.") || it.startsWith("gemini-2.0") }
        return candidates.distinct()
    }

    private fun callGenerate(apiKey: String, preferredModel: String, systemPrompt: String, userPrompt: String): Result<String> {
        val key = apiKey.trim()
        if (key.isEmpty()) return Result.failure(Exception("No Gemini API key saved. Enter it in Settings and tap Save AI Config."))

        val models = discoverAvailableModels(key, preferredModel)
        var lastErr = "No reachable model"

        for ((attempt, model) in (models + models).withIndex()) {
            // Second pass only when Google's servers are busy
            if (attempt >= models.size && !(lastErr.toString().contains("HTTP 503") || lastErr.toString().contains("HTTP 429"))) break
            if (attempt == models.size) Thread.sleep(4000)
            val payload = JSONObject().apply {
                put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
                put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))))
                put("generationConfig", JSONObject().put("temperature", 0.72).put("maxOutputTokens", 1400))
            }

            if (payload.toString().contains("strictly JSON")) {
                val cfg = payload.optJSONObject("generationConfig") ?: JSONObject()
                payload.put("generationConfig", cfg.put("responseMimeType", "application/json").put("maxOutputTokens", 16384))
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
                            .filterNot { it.optBoolean("thought") }.joinToString("") { it.optString("text") }
                        if (text.isNotBlank()) {
                            cachedWorkingModel = model
                            return Result.success(text)
                        }
                    } else {
                        val errMsg = runCatching { JSONObject(body).optJSONObject("error")?.optString("message") }.getOrNull()
                        lastErr = "HTTP ${resp.code} ($model): ${errMsg?.take(100) ?: "error"}"
                    }
                }
            } catch (e: Throwable) {
                lastErr = e.message ?: "Network error"
            }
        }
        return Result.failure(Exception(lastErr))
    }

    suspend fun ask(
        apiKey: String,
        model: String,
        question: String,
        tracks: List<Track>,
        currentTrack: Track?
    ): AiReply = withContext(Dispatchers.IO) {
        val catalog = tracks.take(80).joinToString("\n") {
            "ID:${it.id} | \"${it.title}\" by ${it.artist} | Album:${it.album} | Genre:${it.genre} | Plays:${it.playCount}"
        }

        val systemPrompt = """
            You are Aurelia AI DJ, a knowledgeable music historian, producer, and personal DJ inside a high-end Android music player.
            Current local time mood: ${currentTimeMood()}.
            You are NOT limited to the user's device library: you can freely recommend new songs/artists from the wider music world, discuss music history, meanings, production, BPM, genres, or audio/EQ tuning.
            When the user asks for songs from their library or matching songs they already own, include their real numeric IDs from the provided list in "recommendedIds".
            Return strictly JSON:
            {"reply":"...","recommendedIds":[123,456],"suggestedPlaylistName":"Optional Mix Name"}
        """.trimIndent()

        val userPrompt = """
            Now playing: ${currentTrack?.let { "\"${it.title}\" by ${it.artist} (${it.album}, ${it.genre})" } ?: "None"}
            Local library (${tracks.size} tracks, showing up to 80):
            $catalog

            User: $question
        """.trimIndent()

        val res = callGenerate(apiKey, model, systemPrompt, userPrompt)
        if (res.isFailure) {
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
                return@withContext AiReply(
                    text = obj.optString("reply", raw).replace("*", ""),
                    recommendedIds = ids,
                    suggestedPlaylistName = obj.optString("suggestedPlaylistName").takeIf { it.isNotBlank() }
                )
            }
        }
        AiReply(text = raw.trim())
    }

    suspend fun autoOrganizePlaylists(
        apiKey: String,
        model: String,
        tracks: List<Track>
    ): Result<List<SmartPlaylistDraft>> = withContext(Dispatchers.IO) {
        if (tracks.isEmpty()) return@withContext Result.failure(Exception("Your library is empty."))
        val catalog = tracks.take(120).joinToString("\n") {
            "ID:${it.id} | \"${it.title}\" by ${it.artist} | Genre:${it.genre} | Plays:${it.playCount}"
        }
        val systemPrompt = """
            Organize the user's library into 4 to 6 smart playlists combining Genres and Mood/Time-of-Day vibes (including ${currentTimeMood()}).
            ONLY use real numeric track IDs from the provided list.
            Return strictly JSON:
            {"playlists":[{"name":"...","description":"...","category":"genre|mood","trackIds":[1,2,3]}]}
        """.trimIndent()

        val res = callGenerate(apiKey, model, systemPrompt, catalog)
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
                val idsArr = item.optJSONArray("trackIds") ?: continue
                val ids = mutableListOf<Long>()
                for (j in 0 until idsArr.length()) {
                    val id = idsArr.optLong(j)
                    if (validIds.contains(id)) ids.add(id)
                }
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
