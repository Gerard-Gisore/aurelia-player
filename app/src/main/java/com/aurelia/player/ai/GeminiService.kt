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

@Singleton
class GeminiService @Inject constructor() {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private fun currentTimeMood(): String {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (h) {
            in 5..10 -> "morning"
            in 11..16 -> "afternoon"
            in 17..20 -> "evening"
            else -> "late night"
        }
    }

    suspend fun ask(
        apiKey: String,
        model: String,
        question: String,
        tracks: List<Track>,
        currentTrack: Track?
    ): AiReply = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        if (key.isEmpty()) {
            return@withContext AiReply("Add your Gemini API key in Settings → AI DJ to enable smart recommendations and music Q&A.")
        }

        val catalog = tracks.take(80).joinToString("\n") {
            "ID:${it.id} | \"${it.title}\" by ${it.artist} | Album:${it.album} | Genre:${it.genre} | Plays:${it.playCount}"
        }

        val systemPrompt = """
            You are Aurelia AI DJ inside a high-end Android music player.
            Current local time mood: ${currentTimeMood()}.
            Respond concisely and warmly. When recommending songs from the user's library, ONLY use real numeric IDs from the provided list.
            Return strictly JSON:
            {"reply":"...","recommendedIds":[123,456],"suggestedPlaylistName":"Optional Mix Name"}
        """.trimIndent()

        val userPrompt = """
            Now playing: ${currentTrack?.let { "\"${it.title}\" by ${it.artist} (${it.genre})" } ?: "None"}
            Library (${tracks.size} tracks, showing up to 80):
            $catalog

            User: $question
        """.trimIndent()

        // Try configured model first (default gemini-2.5-flash), with fallback to gemini-2.5-flash-lite
        val modelsToTry = listOf(model.ifBlank { "gemini-2.5-flash" }, "gemini-2.5-flash-lite").distinct()
        var lastError = ""

        for (m in modelsToTry) {
            val payload = JSONObject().apply {
                put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
                put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))))
                put("generationConfig", JSONObject().put("temperature", 0.7).put("maxOutputTokens", 1024))
            }

            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent")
                .addHeader("x-goog-api-key", key)
                .post(payload.toString().toRequestBody(jsonType))
                .build()

            try {
                client.newCall(req).execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        lastError = "HTTP ${resp.code} ($m)"
                        return@use
                    }
                    val root = JSONObject(bodyStr)
                    val text = root.optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")
                        ?.optJSONObject(0)
                        ?.optString("text")
                        .orEmpty()

                    val clean = text.replace("```json", "").replace("```", "").trim()
                    val first = clean.indexOf('{')
                    val last = clean.lastIndexOf('}')
                    if (first >= 0 && last > first) {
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
                            text = obj.optString("reply", text),
                            recommendedIds = ids,
                            suggestedPlaylistName = obj.optString("suggestedPlaylistName").takeIf { it.isNotBlank() }
                        )
                    }
                    return@withContext AiReply(text = text.ifBlank { "No response received." })
                }
            } catch (e: Throwable) {
                lastError = e.message ?: "Network error"
            }
        }
        AiReply(text = "Gemini could not respond ($lastError). Check your API key or model in Settings.")
    }
}
