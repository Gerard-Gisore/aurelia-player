package com.aurelia.player.audio

import android.media.audiofx.Visualizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.hypot

/**
 * Captures real-time FFT frequency magnitudes directly from the active ExoPlayer audio session.
 */
@Singleton
class AudioVisualizerEngine @Inject constructor() {
    private var visualizer: Visualizer? = null
    private val _bands = MutableStateFlow(FloatArray(32) { 0f })
    val bands: StateFlow<FloatArray> = _bands

    fun attach(audioSessionId: Int) {
        if (audioSessionId <= 0) return
        release()
        try {
            visualizer = Visualizer(audioSessionId).apply {
                captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(512)
                setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(v: Visualizer?, waveform: ByteArray?, rate: Int) {}
                    override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, rate: Int) {
                        if (fft == null || fft.size < 64) return
                        val out = FloatArray(32)
                        val binsPerBand = (fft.size / 2) / 32
                        for (i in 0 until 32) {
                            var sum = 0f
                            val start = i * binsPerBand
                            for (j in 0 until binsPerBand) {
                                val idx = (start + j) * 2
                                if (idx + 1 < fft.size) {
                                    sum += hypot(fft[idx].toDouble(), fft[idx + 1].toDouble()).toFloat()
                                }
                            }
                            out[i] = ((sum / binsPerBand.coerceAtLeast(1)) / 48f).coerceIn(0f, 1f)
                        }
                        _bands.value = out
                    }
                }, Visualizer.getMaxCaptureRate() / 2, false, true)
                enabled = true
            }
        } catch (_: Throwable) {
            // RECORD_AUDIO not granted or OEM restricted; emits silence instead of fake bars.
        }
    }

    fun release() {
        runCatching { visualizer?.enabled = false }
        runCatching { visualizer?.release() }
        visualizer = null
        _bands.value = FloatArray(32) { 0f }
    }
}
