package com.aurelia.player.audio

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/**
 * Smart playback behaviors for AureliaPlaybackService (v3.79.0):
 * 1. Auto-resume after temporary external audio-focus loss (calls, videos, etc.).
 * 2. Pause when media volume drops to 0; auto-resume when raised back above 0.
 * 3. Pause on wired/Bluetooth audio disconnect; auto-resume on reconnect if paused by disconnect.
 */
class AureliaSmartPlaybackGuard(
    private val context: Context,
    private val player: ExoPlayer
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var started = false
    private var focusListenerAttached = false
    private var pausedByFocusLoss = false
    private var pausedByMute = false
    private var pausedByDisconnect = false
    private var lastVolume = -1
    private var internalActionAtMs = 0L

    private var focusRequest: AudioFocusRequest? = null
    private var pendingResumeRunnable: Runnable? = null

    private fun markInternalAction() {
        internalActionAtMs = System.currentTimeMillis()
    }

    private fun isRecentInternalAction(): Boolean =
        System.currentTimeMillis() - internalActionAtMs < 600L

    private fun cancelPendingResume() {
        pendingResumeRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingResumeRunnable = null
    }

    private fun scheduleResume(delayMs: Long, reasonCheck: () -> Boolean) {
        cancelPendingResume()
        val r = Runnable {
            pendingResumeRunnable = null
            if (!started) return@Runnable
            if (!reasonCheck()) return@Runnable
            val vol = runCatching { audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(1)
            if (vol <= 0) return@Runnable
            if (player.mediaItemCount > 0 && !player.isPlaying) {
                markInternalAction()
                runCatching {
                    player.prepare()
                    player.play()
                }
            }
        }
        pendingResumeRunnable = r
        mainHandler.postDelayed(r, delayMs)
    }

    private fun ensureFocusListener() {
        if (focusListenerAttached) return
        focusListenerAttached = true
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attrs)
                    .setOnAudioFocusChangeListener(focusListener, mainHandler)
                    .build()
                focusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    focusListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                )
            }
        }
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (player.isPlaying || player.playWhenReady) {
                    pausedByFocusLoss = true
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                if (player.isPlaying) {
                    pausedByFocusLoss = true
                    markInternalAction()
                    runCatching { player.pause() }
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (pausedByFocusLoss) {
                    scheduleResume(280L) {
                        val should = pausedByFocusLoss
                        pausedByFocusLoss = false
                        should
                    }
                }
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                // Only attach focus observer once user actually starts playback
                ensureFocusListener()
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady) {
                when (reason) {
                    Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> {
                        pausedByFocusLoss = true
                    }
                    Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> {
                        pausedByDisconnect = true
                    }
                    Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST -> {
                        if (!isRecentInternalAction()) {
                            pausedByFocusLoss = false
                            pausedByMute = false
                            pausedByDisconnect = false
                            cancelPendingResume()
                        }
                    }
                }
            } else {
                if (!isRecentInternalAction()) {
                    pausedByFocusLoss = false
                    pausedByMute = false
                    pausedByDisconnect = false
                    cancelPendingResume()
                }
            }
        }
    }

    private val volumeObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            super.onChange(selfChange)
            val vol = runCatching { audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(lastVolume)
            if (vol == lastVolume) return
            val prev = lastVolume
            lastVolume = vol
            if (vol == 0 && (prev > 0 || prev == -1)) {
                if (player.isPlaying) {
                    pausedByMute = true
                    markInternalAction()
                    runCatching { player.pause() }
                }
            } else if (vol > 0 && prev == 0 && pausedByMute) {
                scheduleResume(120L) {
                    val should = pausedByMute
                    pausedByMute = false
                    should
                }
            }
        }
    }

    private fun handleOutputDisconnected() {
        if (player.isPlaying || player.playWhenReady) {
            pausedByDisconnect = true
            markInternalAction()
            runCatching { player.pause() }
        }
    }

    private fun handleOutputReconnected() {
        if (pausedByDisconnect) {
            scheduleResume(850L) {
                val should = pausedByDisconnect
                pausedByDisconnect = false
                should
            }
        }
    }

    private val outputReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                AudioManager.ACTION_AUDIO_BECOMING_NOISY -> {
                    handleOutputDisconnected()
                }
                Intent.ACTION_HEADSET_PLUG -> {
                    if (isInitialStickyBroadcast) return
                    when (intent.getIntExtra("state", -1)) {
                        0 -> handleOutputDisconnected()
                        1 -> handleOutputReconnected()
                    }
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    handleOutputDisconnected()
                }
                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    handleOutputReconnected()
                }
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED -> {
                    when (intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)) {
                        BluetoothProfile.STATE_DISCONNECTED -> handleOutputDisconnected()
                        BluetoothProfile.STATE_CONNECTED -> handleOutputReconnected()
                    }
                }
            }
        }
    }

    fun start() {
        if (started) return
        started = true
        lastVolume = runCatching { audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(-1)

        player.addListener(playerListener)
        if (player.isPlaying) {
            ensureFocusListener()
        }

        // Watch STREAM_MUSIC volume changes for mute-pause / unmute-resume
        runCatching {
            context.contentResolver.registerContentObserver(
                Settings.System.CONTENT_URI,
                true,
                volumeObserver
            )
        }

        // Watch headset / Bluetooth connect & disconnect
        runCatching {
            val filter = IntentFilter().apply {
                addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
                addAction(Intent.ACTION_HEADSET_PLUG)
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(outputReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                context.registerReceiver(outputReceiver, filter)
            }
        }
    }

    fun stop() {
        if (!started) return
        started = false
        focusListenerAttached = false
        cancelPendingResume()
        runCatching { player.removeListener(playerListener) }
        runCatching { context.contentResolver.unregisterContentObserver(volumeObserver) }
        runCatching { context.unregisterReceiver(outputReceiver) }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                focusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(focusListener)
            }
        }
    }
}
