package com.aurelia.player.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

enum class DoubleTapAction(val label: String) {
    FAVORITE("Toggle Favorite"),
    PLAY_PAUSE("Play / Pause"),
    LYRICS("Open Lyrics"),
    NONE("Disabled")
}

enum class SwipeTrackAction(val label: String) {
    PLAY_NEXT("Play Next"),
    ADD_QUEUE("Add to Queue"),
    FAVORITE("Toggle Favorite"),
    NONE("Disabled")
}

enum class HomeSection(val label: String) {
    CONTINUE_LISTENING("Continue Listening"),
    DAILY_MIX("Daily Mix & Moods"),
    RECENTLY_PLAYED("Recently Played"),
    RECENTLY_ADDED("Recently Added"),
    PLAYLISTS("Favorite Playlists"),
    ALBUMS("Recommended Albums"),
    ARTISTS("Favorite Artists"),
    INTERNET("Internet Charts & Videos"),
    QUICK_ACCESS("Quick Library Access")
}

data class EqPresetDef(
    val name: String,
    val ratios: List<Float>, // -1.0 .. 1.0 scaled to device minMb..maxMb
    val bassBoost: Int = 0,
    val virtualizer: Int = 0,
    val preamp: Int = 0,
    val isCustom: Boolean = false
)

val BUILT_IN_EQ_PRESETS = listOf(
    EqPresetDef("Flat", listOf(0f, 0f, 0f, 0f, 0f), 0, 0, 0),
    EqPresetDef("Bass Boost", listOf(0.75f, 0.50f, 0.05f, -0.05f, 0.10f), 620, 220, 200),
    EqPresetDef("Vocal", listOf(-0.20f, 0.10f, 0.55f, 0.45f, 0.15f), 80, 150, 180),
    EqPresetDef("Rock", listOf(0.50f, 0.25f, -0.15f, 0.30f, 0.55f), 320, 260, 240),
    EqPresetDef("Pop", listOf(-0.10f, 0.35f, 0.45f, 0.20f, -0.05f), 200, 180, 180),
    EqPresetDef("Electronic", listOf(0.65f, 0.35f, -0.10f, 0.25f, 0.60f), 550, 420, 260),
    EqPresetDef("Acoustic", listOf(0.30f, 0.15f, 0.35f, 0.40f, 0.25f), 140, 220, 160),
    EqPresetDef("Jazz", listOf(0.35f, 0.15f, -0.15f, 0.25f, 0.45f), 180, 320, 140),
    EqPresetDef("Classical", listOf(0.40f, 0.20f, -0.10f, 0.30f, 0.45f), 120, 380, 120),
    EqPresetDef("Late Night", listOf(0.45f, 0.25f, -0.10f, -0.15f, 0.10f), 380, 120, 100)
)

/**
 * Lightweight UI preference holder persisted via SharedPreferences.
 * Avoids modifying Room/DataStore schema in the host repository.
 */
object AureliaUiPrefs {
    private const val PREF = "aurelia_ui_prefs_v33"
    private var loaded = false

    var compactSongRows by mutableStateOf(false)
    var albumGridView by mutableStateOf(true)
    var artistGridView by mutableStateOf(true)
    var doubleTapAction by mutableStateOf(DoubleTapAction.FAVORITE)
    var swipeRightAction by mutableStateOf(SwipeTrackAction.PLAY_NEXT)
    var swipeLeftAction by mutableStateOf(SwipeTrackAction.FAVORITE)
    var lyricsFontSizeSp by mutableStateOf(22f)
    var gestureHintsSeen by mutableStateOf(false)
    var hiddenHomeSections by mutableStateOf(emptySet<String>())
    var customEqPresets by mutableStateOf(emptyList<EqPresetDef>())

    // v3.4.0 Optical Glass, Custom Background & Connected Services
    var customBgPath by mutableStateOf<String?>(null)
    var bgBlurDp by mutableStateOf(18f)
    var glassRefraction by mutableStateOf(0.72f)
    var spotifyClientId by mutableStateOf("")
    var ytMusicHelperEnabled by mutableStateOf(false)
    var autoEnrichEnabled by mutableStateOf(true)
    var spotifyWebConnected by mutableStateOf(false)
    var lyricsTranslateLang by mutableStateOf("en")

    // v3.7.0 Personalization & In-App yt-dlp Downloads
    var userDisplayName by mutableStateOf("")
    var aiDisplayName by mutableStateOf("Aurelia AI")
    var dlFormat by mutableStateOf("ORIGINAL")
    var dlFolderName by mutableStateOf("Aurelia")
    var dlEmbedMeta by mutableStateOf(true)
    var dlEmbedThumb by mutableStateOf(true)
    var dlUseInternalEngine by mutableStateOf(true)
    var dlCustomArgs by mutableStateOf("")
    var dlCookiesPath by mutableStateOf<String?>(null)

    fun reload(context: Context) {
        loaded = false
        ensureLoaded(context)
    }

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        compactSongRows = p.getBoolean("compact_rows", false)
        albumGridView = p.getBoolean("album_grid", true)
        artistGridView = p.getBoolean("artist_grid", true)
        doubleTapAction = runCatching {
            DoubleTapAction.valueOf(p.getString("double_tap", DoubleTapAction.FAVORITE.name)!!)
        }.getOrDefault(DoubleTapAction.FAVORITE)
        swipeRightAction = runCatching {
            SwipeTrackAction.valueOf(p.getString("swipe_right", SwipeTrackAction.PLAY_NEXT.name)!!)
        }.getOrDefault(SwipeTrackAction.PLAY_NEXT)
        swipeLeftAction = runCatching {
            SwipeTrackAction.valueOf(p.getString("swipe_left", SwipeTrackAction.FAVORITE.name)!!)
        }.getOrDefault(SwipeTrackAction.FAVORITE)
        lyricsFontSizeSp = p.getFloat("lyrics_size", 22f).coerceIn(15f, 32f)
        gestureHintsSeen = p.getBoolean("hints_seen", false)
        hiddenHomeSections = p.getStringSet("hidden_home", emptySet())?.toSet() ?: emptySet()
        customEqPresets = loadCustomPresets(p.getString("custom_eq", "[]").orEmpty())

        customBgPath = p.getString("custom_bg_path", null)?.takeIf { it.isNotBlank() }
        bgBlurDp = p.getFloat("bg_blur_dp", 18f).coerceIn(0f, 48f)
        glassRefraction = p.getFloat("glass_refraction", 0.72f).coerceIn(0f, 1f)
        spotifyClientId = p.getString("spotify_client_id", "").orEmpty()
        ytMusicHelperEnabled = p.getBoolean("yt_music_helper", false)
        autoEnrichEnabled = p.getBoolean("auto_enrich", true)
        spotifyWebConnected = p.getBoolean("spotify_web_connected", false)
        lyricsTranslateLang = p.getString("lyrics_translate_lang", "en").orEmpty().ifBlank { "en" }
        userDisplayName = p.getString("user_display_name", "").orEmpty()
        aiDisplayName = p.getString("ai_display_name", "Aurelia AI").orEmpty().ifBlank { "Aurelia AI" }
        dlFormat = p.getString("dl_format", "ORIGINAL").orEmpty().ifBlank { "ORIGINAL" }
        dlFolderName = p.getString("dl_folder_name", "Aurelia").orEmpty().ifBlank { "Aurelia" }
        dlEmbedMeta = p.getBoolean("dl_embed_meta", true)
        dlEmbedThumb = p.getBoolean("dl_embed_thumb", true)
        dlUseInternalEngine = p.getBoolean("dl_use_internal", true)
        dlCustomArgs = p.getString("dl_custom_args", "").orEmpty()
        dlCookiesPath = p.getString("dl_cookies_path", null)?.takeIf { it.isNotBlank() }
    }

    fun persist(context: Context) {
        val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        p.edit()
            .putBoolean("compact_rows", compactSongRows)
            .putBoolean("album_grid", albumGridView)
            .putBoolean("artist_grid", artistGridView)
            .putString("double_tap", doubleTapAction.name)
            .putString("swipe_right", swipeRightAction.name)
            .putString("swipe_left", swipeLeftAction.name)
            .putFloat("lyrics_size", lyricsFontSizeSp)
            .putBoolean("hints_seen", gestureHintsSeen)
            .putStringSet("hidden_home", hiddenHomeSections)
            .putString("custom_eq", saveCustomPresets(customEqPresets))
            .putString("custom_bg_path", customBgPath)
            .putFloat("bg_blur_dp", bgBlurDp.coerceIn(0f, 48f))
            .putFloat("glass_refraction", glassRefraction.coerceIn(0f, 1f))
            .putString("spotify_client_id", spotifyClientId.trim())
            .putBoolean("yt_music_helper", ytMusicHelperEnabled)
            .putBoolean("auto_enrich", autoEnrichEnabled)
            .putBoolean("spotify_web_connected", spotifyWebConnected)
            .putString("lyrics_translate_lang", lyricsTranslateLang)
            .putString("user_display_name", userDisplayName.trim())
            .putString("ai_display_name", aiDisplayName.trim().ifBlank { "Aurelia AI" })
            .putString("dl_format", dlFormat)
            .putString("dl_folder_name", dlFolderName.trim().ifBlank { "Aurelia" })
            .putBoolean("dl_embed_meta", dlEmbedMeta)
            .putBoolean("dl_embed_thumb", dlEmbedThumb)
            .putBoolean("dl_use_internal", dlUseInternalEngine)
            .putString("dl_custom_args", dlCustomArgs.trim())
            .putString("dl_cookies_path", dlCookiesPath)
            .apply()
    }

    fun toggleHomeSection(context: Context, section: HomeSection) {
        val next = hiddenHomeSections.toMutableSet()
        if (!next.add(section.name)) next.remove(section.name)
        hiddenHomeSections = next
        persist(context)
    }

    fun saveCustomPreset(context: Context, preset: EqPresetDef) {
        customEqPresets = customEqPresets.filterNot { it.name.equals(preset.name, true) } + preset.copy(isCustom = true)
        persist(context)
    }

    fun deleteCustomPreset(context: Context, name: String) {
        customEqPresets = customEqPresets.filterNot { it.name.equals(name, true) }
        persist(context)
    }

    private fun loadCustomPresets(raw: String): List<EqPresetDef> = runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val rArr = o.optJSONArray("ratios") ?: JSONArray()
            EqPresetDef(
                name = o.optString("name", "Custom"),
                ratios = List(rArr.length()) { j -> rArr.optDouble(j, 0.0).toFloat() },
                bassBoost = o.optInt("bass", 0),
                virtualizer = o.optInt("virt", 0),
                preamp = o.optInt("preamp", 0),
                isCustom = true
            )
        }
    }.getOrDefault(emptyList())

    private fun saveCustomPresets(list: List<EqPresetDef>): String {
        val arr = JSONArray()
        list.forEach { p ->
            val o = JSONObject()
                .put("name", p.name)
                .put("ratios", JSONArray().apply { p.ratios.forEach { put(it.toDouble()) } })
                .put("bass", p.bassBoost)
                .put("virt", p.virtualizer)
                .put("preamp", p.preamp)
            arr.put(o)
        }
        return arr.toString()
    }
}
