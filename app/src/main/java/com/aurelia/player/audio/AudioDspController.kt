package com.aurelia.player.audio

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import com.aurelia.player.data.EqSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class HardwareDspCaps(
    val attachedSessionId: Int = -1,
    val numBands: Int = 5,
    val minMb: Int = -1500,
    val maxMb: Int = 1500,
    val centerFreqHz: List<Int> = listOf(60, 230, 910, 3600, 14000),
    val hasEqualizer: Boolean = false,
    val hasBassBoost: Boolean = false,
    val hasVirtualizer: Boolean = false,
    val hasLoudness: Boolean = false,
    val hasReverb: Boolean = false
)

@Singleton
class AudioDspController @Inject constructor() {
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudness: LoudnessEnhancer? = null
    private var reverb: PresetReverb? = null

    private val _caps = MutableStateFlow(HardwareDspCaps())
    val caps: StateFlow<HardwareDspCaps> = _caps

    private val _eq = MutableStateFlow(EqSettings())
    val eqSettings: StateFlow<EqSettings> = _eq

    fun attachToSession(sessionId: Int) {
        if (sessionId <= 0 || sessionId == _caps.value.attachedSessionId) return
        release()
        try {
            equalizer = runCatching { Equalizer(100, sessionId).apply { enabled = true } }.getOrNull()
            bassBoost = runCatching { BassBoost(100, sessionId).apply { enabled = true } }.getOrNull()
            virtualizer = runCatching { Virtualizer(100, sessionId).apply { enabled = true } }.getOrNull()
            loudness = runCatching { LoudnessEnhancer(sessionId).apply { enabled = true } }.getOrNull()
            reverb = runCatching { PresetReverb(100, sessionId).apply { enabled = false } }.getOrNull()

            val eq = equalizer
            val numBands = eq?.numberOfBands?.toInt() ?: 5
            val range = eq?.bandLevelRange
            val freqs = if (eq != null) {
                (0 until numBands).map { (eq.getCenterFreq(it.toShort()) / 1000) }
            } else listOf(60, 230, 910, 3600, 14000)

            _caps.value = HardwareDspCaps(
                attachedSessionId = sessionId,
                numBands = numBands,
                minMb = range?.get(0)?.toInt() ?: -1500,
                maxMb = range?.get(1)?.toInt() ?: 1500,
                centerFreqHz = freqs,
                hasEqualizer = eq != null,
                hasBassBoost = bassBoost != null,
                hasVirtualizer = virtualizer != null,
                hasLoudness = loudness != null,
                hasReverb = reverb != null
            )

            // Re-apply current preset with matching band count
            val current = _eq.value
            val resized = if (current.bandsMb.size == numBands) current.bandsMb else List(numBands) { 0 }
            applyEq(current.copy(bandsMb = resized))
        } catch (_: Throwable) {}
    }

    fun applyEq(settings: EqSettings) {
        _eq.value = settings
        try {
            equalizer?.let { eq ->
                eq.enabled = settings.enabled
                val minMb = eq.bandLevelRange[0].toInt()
                val maxMb = eq.bandLevelRange[1].toInt()
                settings.bandsMb.forEachIndexed { idx, mb ->
                    if (idx < eq.numberOfBands) {
                        eq.setBandLevel(idx.toShort(), mb.coerceIn(minMb, maxMb).toShort())
                    }
                }
            }
            bassBoost?.let { bb ->
                if (bb.strengthSupported) {
                    bb.setStrength(settings.bassBoostStrength.coerceIn(0, 1000).toShort())
                    bb.enabled = settings.enabled && settings.bassBoostStrength > 0
                }
            }
            virtualizer?.let { vt ->
                if (vt.strengthSupported) {
                    vt.setStrength(settings.virtualizerStrength.coerceIn(0, 1000).toShort())
                    vt.enabled = settings.enabled && settings.virtualizerStrength > 0
                }
            }
            loudness?.let { ln ->
                ln.setTargetGain(settings.preampMb.coerceIn(0, 1200))
                ln.enabled = settings.enabled && settings.preampMb > 0
            }
            reverb?.let { rev ->
                val p = when (settings.reverbPreset) {
                    1 -> PresetReverb.PRESET_SMALLROOM
                    2 -> PresetReverb.PRESET_MEDIUMROOM
                    3 -> PresetReverb.PRESET_LARGEROOM
                    4 -> PresetReverb.PRESET_MEDIUMHALL
                    5 -> PresetReverb.PRESET_LARGEHALL
                    6 -> PresetReverb.PRESET_PLATE
                    else -> PresetReverb.PRESET_NONE
                }
                rev.preset = p
                rev.enabled = settings.enabled && p != PresetReverb.PRESET_NONE
            }
        } catch (_: Throwable) {}
    }

    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        runCatching { loudness?.release() }
        runCatching { reverb?.release() }
        equalizer = null
        bassBoost = null
        virtualizer = null
        loudness = null
        reverb = null
    }
}
