package com.aurelia.player.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore(name = "aurelia_settings")

@Singleton
class SettingsStore @Inject constructor(@ApplicationContext private val context: Context) {
    private object Keys {
        val GLASS_PROFILE = stringPreferencesKey("glass_profile")
        val GLASS_TINT_STRENGTH = floatPreferencesKey("glass_tint_strength")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val LAST_TRACK_ID = longPreferencesKey("last_track_id")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val HIGH_CONTRAST = booleanPreferencesKey("high_contrast")
        val CROSSFADE_SECONDS = intPreferencesKey("crossfade_seconds")
        val REPLAYGAIN_ENABLED = booleanPreferencesKey("replaygain_enabled")
        val REPLAYGAIN_PREAMP_DB = floatPreferencesKey("replaygain_preamp_db")
    }

    val glassProfile: Flow<GlassProfile> = context.dataStore.data.map { prefs ->
        runCatching {
            GlassProfile.valueOf(prefs[Keys.GLASS_PROFILE] ?: GlassProfile.MAXIMUM.name)
        }.getOrDefault(GlassProfile.MAXIMUM)
    }

    val tintStrength: Flow<Float> = context.dataStore.data.map { it[Keys.GLASS_TINT_STRENGTH] ?: 0.28f }
    val geminiApiKey: Flow<String> = context.dataStore.data.map { it[Keys.GEMINI_API_KEY] ?: "" }
    val geminiModel: Flow<String> = context.dataStore.data.map { it[Keys.GEMINI_MODEL] ?: "gemini-2.5-flash" }
    val reducedMotion: Flow<Boolean> = context.dataStore.data.map { it[Keys.REDUCED_MOTION] ?: false }
    val highContrast: Flow<Boolean> = context.dataStore.data.map { it[Keys.HIGH_CONTRAST] ?: false }
    val lastTrackId: Flow<Long> = context.dataStore.data.map { it[Keys.LAST_TRACK_ID] ?: -1L }
    val crossfadeSeconds: Flow<Int> = context.dataStore.data.map { (it[Keys.CROSSFADE_SECONDS] ?: 0).coerceIn(0, 12) }
    val replayGainEnabled: Flow<Boolean> = context.dataStore.data.map { it[Keys.REPLAYGAIN_ENABLED] ?: false }
    val replayGainPreampDb: Flow<Float> = context.dataStore.data.map { (it[Keys.REPLAYGAIN_PREAMP_DB] ?: 0f).coerceIn(-6f, 6f) }

    suspend fun setGlassProfile(profile: GlassProfile) {
        context.dataStore.edit { it[Keys.GLASS_PROFILE] = profile.name }
    }

    suspend fun setTintStrength(strength: Float) {
        context.dataStore.edit { it[Keys.GLASS_TINT_STRENGTH] = strength.coerceIn(0f, 1f) }
    }

    suspend fun setGeminiConfig(key: String, model: String) {
        context.dataStore.edit {
            it[Keys.GEMINI_API_KEY] = key.trim()
            it[Keys.GEMINI_MODEL] = model.trim().ifEmpty { "gemini-2.5-flash" }
        }
    }

    suspend fun setReducedMotion(enabled: Boolean) {
        context.dataStore.edit { it[Keys.REDUCED_MOTION] = enabled }
    }

    suspend fun setHighContrast(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HIGH_CONTRAST] = enabled }
    }

    suspend fun setLastTrackId(id: Long) {
        context.dataStore.edit { it[Keys.LAST_TRACK_ID] = id }
    }

    suspend fun setCrossfadeSeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.CROSSFADE_SECONDS] = seconds.coerceIn(0, 12) }
    }

    suspend fun setReplayGainEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.REPLAYGAIN_ENABLED] = enabled }
    }

    suspend fun setReplayGainPreampDb(db: Float) {
        context.dataStore.edit { it[Keys.REPLAYGAIN_PREAMP_DB] = db.coerceIn(-6f, 6f) }
    }
}
