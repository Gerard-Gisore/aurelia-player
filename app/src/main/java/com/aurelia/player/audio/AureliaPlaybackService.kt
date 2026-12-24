package com.aurelia.player.audio

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import kotlinx.coroutines.launch
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.aurelia.player.MainActivity
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Real Media3 MediaSessionService.
 * Powers background playback, persistent media notification, lock-screen controls,
 * Bluetooth/headset controls, and Android Dynamic Island / status-bar media pill.
 */
@AndroidEntryPoint
@OptIn(UnstableApi::class)
class AureliaPlaybackService : MediaSessionService() {

    @Inject lateinit var dspController: AudioDspController
    @Inject lateinit var visualizerEngine: AudioVisualizerEngine

    @Inject lateinit var statsDao: com.aurelia.player.data.TrackStatsDao
    private val scope = kotlinx.coroutines.MainScope()
    private val favCmd = SessionCommand("aurelia.FAVORITE", Bundle.EMPTY)

    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        player = ExoPlayer.Builder(this)
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                dspController.attachToSession(audioSessionId)
                visualizerEngine.attach(audioSessionId)
            }
        })

        dspController.attachToSession(player.audioSessionId)
        visualizerEngine.attach(player.audioSessionId)

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(openAppIntent)
            .setCallback(quickTools)
            .build()
    }

    private val shuffleCmd = SessionCommand("aurelia.SHUFFLE", Bundle.EMPTY)
    private val repeatCmd = SessionCommand("aurelia.REPEAT", Bundle.EMPTY)

    private fun button(name: String, icon: Int, cmd: SessionCommand) =
        CommandButton.Builder().setDisplayName(name).setIconResId(icon).setSessionCommand(cmd).build()

    private var favorites = emptySet<Long>()
    private var watching = false

    private fun buttons(): ImmutableList<CommandButton> {
        val fav = player.currentMediaItem?.mediaId?.toLongOrNull() in favorites
        val (repeatName, repeatIcon) = when (player.repeatMode) {
            Player.REPEAT_MODE_ONE -> "Repeat one" to com.aurelia.player.R.drawable.ic_aurelia_repeat_one
            Player.REPEAT_MODE_ALL -> "Repeat all" to com.aurelia.player.R.drawable.ic_aurelia_repeat_all
            else -> "Repeat off" to com.aurelia.player.R.drawable.ic_aurelia_repeat_off
        }
        return ImmutableList.of(
            button(if (fav) "Unfavorite" else "Favorite", if (fav) com.aurelia.player.R.drawable.ic_aurelia_fav_on else com.aurelia.player.R.drawable.ic_aurelia_fav_off, favCmd),
            button(if (player.shuffleModeEnabled) "Shuffle on" else "Shuffle off", if (player.shuffleModeEnabled) com.aurelia.player.R.drawable.ic_aurelia_shuffle_on else com.aurelia.player.R.drawable.ic_aurelia_shuffle_off, shuffleCmd),
            button(repeatName, repeatIcon, repeatCmd)
        )
    }

    private fun watch(session: MediaSession) {
        if (watching) return
        watching = true
        player.addListener(object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED))
                    session.setCustomLayout(buttons())
            }
        })
        scope.launch {
            statsDao.observeAll().collect { stats ->
                favorites = stats.filter { it.isFavorite }.map { it.trackId }.toSet()
                session.setCustomLayout(buttons())
            }
        }
    }

    private val quickTools = object : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                    .add(favCmd).add(shuffleCmd).add(repeatCmd).build())
                .setCustomLayout(buttons())
                .build()

        override fun onPostConnect(session: MediaSession, controller: MediaSession.ControllerInfo) = watch(session)

        override fun onCustomCommand(
            session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                favCmd.customAction -> player.currentMediaItem?.mediaId?.toLongOrNull()?.let { id ->
                    scope.launch {
                        val prev = statsDao.get(id) ?: com.aurelia.player.data.TrackStatsEntity(id)
                        statsDao.upsert(prev.copy(isFavorite = !prev.isFavorite))
                    }
                }
                shuffleCmd.customAction -> player.shuffleModeEnabled = !player.shuffleModeEnabled
                repeatCmd.customAction -> player.repeatMode = (player.repeatMode + 2) % 3
            }
            session.setCustomLayout(buttons())
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onDestroy() {
        visualizerEngine.release()
        dspController.release()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
