package com.aurelia.player.audio

import android.content.Context
import android.media.audiofx.DynamicsProcessing
import android.os.Build

enum class MasteringPreset(val label: String) {
    STUDIO_ULTRA("Studio Ultra"),
    DEEP_BEAT("Deep Beat"),
    VOCAL_SILK("Vocal Silk"),
    STUDIO_WARM("Studio Warm"),
    OFF("Off")
}

/**
 * High-resolution Android DynamicsProcessing mastering chain (API 28+):
 *   - 10-band Pre-EQ (32Hz..16kHz): surgical sub control, anti-mud, vocal presence & studio air
 *   - 4-band Multiband Compressor (Sub / Kick-Bass / Mids-Vocals / Brilliance-Air)
 *   - 3-band Post-EQ final polish shelf so compressed tracks stay open & holographic
 *   - Brickwall true-peak Limiter (-0.5 dB ceiling) preventing clipping at any volume
 *
 * Uses VARIANT_FAVOR_FREQUENCY_RESOLUTION with 2-channel stereo linking for cohesive imaging.
 */
class AureliaMasteringFilter(private val context: Context) {
    private var processor: DynamicsProcessing? = null
    private var attachedSessionId: Int = -1
    private val prefs = context.getSharedPreferences("aurelia_mastering", Context.MODE_PRIVATE)

    var preset: MasteringPreset
        get() = runCatching {
            MasteringPreset.valueOf(prefs.getString("preset", MasteringPreset.STUDIO_ULTRA.name).orEmpty())
        }.getOrDefault(MasteringPreset.STUDIO_ULTRA)
        set(value) {
            prefs.edit().putString("preset", value.name).apply()
            applyCurrentPreset()
        }

    fun attach(sessionId: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        if (sessionId <= 0 || sessionId == attachedSessionId) return
        release()
        attachedSessionId = sessionId
        runCatching {
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                /* channelCount = */ 2,
                /* preEqInUse = */ true,
                /* preEqBandCount = */ 10,
                /* mbcInUse = */ true,
                /* mbcBandCount = */ 4,
                /* postEqInUse = */ true,
                /* postEqBandCount = */ 3,
                /* limiterInUse = */ true
            ).build()
            processor = DynamicsProcessing(250, sessionId, config)
            applyCurrentPreset()
        }.onFailure {
            processor = null
        }
    }

    fun applyCurrentPreset() {
        val dp = processor ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val active = preset
        runCatching {
            if (active == MasteringPreset.OFF) {
                dp.enabled = false
                return
            }

            // 10-band Pre-EQ: 32, 60, 125, 260, 520, 1200, 2800, 5500, 10000, 16000 Hz
            val preFreqs = floatArrayOf(
                32f, 60f, 125f, 260f, 520f, 1200f, 2800f, 5500f, 10000f, 16000f
            )
            val preGains = when (active) {
                MasteringPreset.STUDIO_ULTRA -> floatArrayOf(1.2f, 3.8f, 2.4f, -0.8f, -1.6f, 0.4f, 1.4f, 1.8f, 2.6f, 3.2f)
                MasteringPreset.DEEP_BEAT    -> floatArrayOf(2.4f, 5.2f, 3.2f, -1.2f, -1.8f, 0.2f, 1.0f, 1.5f, 2.2f, 2.8f)
                MasteringPreset.VOCAL_SILK   -> floatArrayOf(0.4f, 1.8f, 1.0f, -1.0f, -1.5f, 1.6f, 2.6f, 2.8f, 3.0f, 3.4f)
                MasteringPreset.STUDIO_WARM  -> floatArrayOf(0.8f, 3.2f, 2.0f, 0.2f, -1.2f, 0.8f, 1.2f, 1.4f, 2.2f, 2.6f)
                MasteringPreset.OFF          -> FloatArray(10) { 0f }
            }
            for (i in preFreqs.indices) {
                dp.setPreEqBandAllChannelsTo(
                    i,
                    DynamicsProcessing.EqBand(true, preFreqs[i], preGains[i])
                )
            }

            // 4-band Multiband Compressor (Sub / Kick-Bass / Vocals-Mids / Air-Brilliance)
            val subGain = if (active == MasteringPreset.DEEP_BEAT) 2.2f else 1.4f
            val bassRatio = if (active == MasteringPreset.DEEP_BEAT) 3.4f else 2.8f
            val mbcBands = listOf(
                // Band 0: Sub-bass (< 110 Hz) — deep rumble glue without flabbiness
                DynamicsProcessing.MbcBand(
                    true, 110f, 10f, 130f, 2.6f, -19f, 4f, -72f, 1f, 0f, subGain
                ),
                // Band 1: Kick & bass punch (110..320 Hz) — tight rhythmic body
                DynamicsProcessing.MbcBand(
                    true, 320f, 7f, 100f, bassRatio, -17f, 4f, -72f, 1f, 0f, 1.2f
                ),
                // Band 2: Vocals & mids (320..3200 Hz) — warm, smooth, non-fatiguing
                DynamicsProcessing.MbcBand(
                    true, 3200f, 15f, 150f, 2.1f, -20f, 5f, -72f, 1f, 0f, 0.7f
                ),
                // Band 3: Brilliance & studio air (3200..20000 Hz) — de-harshing silk
                DynamicsProcessing.MbcBand(
                    true, 20000f, 6f, 90f, 2.4f, -18.5f, 4f, -72f, 1f, 0f, 1.0f
                )
            )
            mbcBands.forEachIndexed { idx, band ->
                dp.setMbcBandAllChannelsTo(idx, band)
            }

            // 3-band Post-EQ final mastering polish
            val postFreqs = floatArrayOf(95f, 1000f, 13500f)
            val postGains = when (active) {
                MasteringPreset.STUDIO_ULTRA -> floatArrayOf(0.8f, 0.0f, 1.2f)
                MasteringPreset.DEEP_BEAT    -> floatArrayOf(1.4f, -0.3f, 0.9f)
                MasteringPreset.VOCAL_SILK   -> floatArrayOf(0.2f, 0.6f, 1.5f)
                MasteringPreset.STUDIO_WARM  -> floatArrayOf(0.6f, 0.2f, 0.8f)
                MasteringPreset.OFF          -> FloatArray(3) { 0f }
            }
            for (i in postFreqs.indices) {
                dp.setPostEqBandAllChannelsTo(
                    i,
                    DynamicsProcessing.EqBand(true, postFreqs[i], postGains[i])
                )
            }

            // Brickwall true-peak Limiter (-0.5 dB ceiling)
            dp.setLimiterAllChannelsTo(
                DynamicsProcessing.Limiter(
                    /* inUse = */ true,
                    /* enabled = */ true,
                    /* linkGroup = */ 0,
                    /* attackTime = */ 1.5f,
                    /* releaseTime = */ 55f,
                    /* ratio = */ 12f,
                    /* threshold = */ -0.5f,
                    /* postGain = */ 0.4f
                )
            )
            dp.enabled = true
        }
    }

    fun release() {
        runCatching { processor?.release() }
        processor = null
        attachedSessionId = -1
    }
}
