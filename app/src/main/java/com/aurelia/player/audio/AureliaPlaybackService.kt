package com.aurelia.player.audio

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.aurelia.player.MainActivity
import com.aurelia.player.R
import com.aurelia.player.data.TrackStatsDao
import com.aurelia.player.data.TrackStatsEntity
import com.aurelia.player.media.LyricsService
import com.aurelia.player.media.Play
import com.aurelia.player.media.PlayLog
import com.aurelia.player.ui.AureliaLockActivity
import com.aurelia.player.widget.AureliaWidgetProvider
import com.aurelia.player.widget.WidgetState
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject

/**
 * Real Media3 MediaSessionService.
 * Hardened against screen-off crashes, recursive exception handlers, main-thread I/O,
 * and excessive widget Binder updates.
 */
@AndroidEntryPoint
@OptIn(UnstableApi::class)
class AureliaPlaybackService : MediaSessionService() {

    companion object {
        @Volatile
        private var diagHandlerInstalled = false
        private const val TAG = "AureliaPlaybackService"
    }

    @Inject lateinit var dspController: AudioDspController
    @Inject lateinit var visualizerEngine: AudioVisualizerEngine
    @Inject lateinit var lyricsService: LyricsService
    @Inject lateinit var statsDao: TrackStatsDao

    private val scope = MainScope()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val favCmd = SessionCommand("aurelia.FAVORITE", Bundle.EMPTY)
    private val shuffleCmd = SessionCommand("aurelia.SHUFFLE", Bundle.EMPTY)
    private val repeatCmd = SessionCommand("aurelia.REPEAT", Bundle.EMPTY)
    private val tabCmd = SessionCommand("aurelia.TAB", Bundle.EMPTY)
    private val playCmd = SessionCommand("aurelia.PLAY", Bundle.EMPTY)

    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private var smartPlaybackGuard: AureliaSmartPlaybackGuard? = null

    private var favorites: Set<Long> = emptySet()
    private var watching = false
    private var lyricsFor: String? = null
    private var lines: List<Pair<Long, String>> = emptyList()
    private var translated: List<String> = emptyList()
    private var lastLine = -2
    private var lastWidgetUpdateMs = 0L

    private var screenOffRegistered = false

    /** With shuffle on, "Play next" songs are moved to the front of the shuffle order; the rest stays shuffled. */
    private fun keepPlayNextFirst() {
        val played = HashSet<String>()
        fun key(i: Int): Pair<Long, String>? {
            if (i !in 0 until player.mediaItemCount) return null
            val item = player.getMediaItemAt(i)
            val stamp = item.mediaMetadata.extras?.getLong("playNext", 0L) ?: 0L
            return if (stamp > 0L) stamp to "$stamp:${item.mediaId}" else null
        }
        fun arrange() {
            runCatching {
                val count = player.mediaItemCount
                if (count == 0) return
                val current = player.currentMediaItemIndex
                key(current)?.let { played.add(it.second) }
                if (!player.shuffleModeEnabled) return
                val pending = (0 until count)
                    .filter { i -> i != current && key(i)?.let { it.second !in played } == true }
                    .sortedByDescending { key(it)?.first ?: 0L }
                if (pending.isEmpty()) return
                val timeline = player.currentTimeline
                if (timeline.isEmpty) return
                val order = ArrayList<Int>(timeline.windowCount)
                var i = timeline.getFirstWindowIndex(true)
                while (i != C.INDEX_UNSET && order.size < timeline.windowCount) {
                    order.add(i)
                    i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true)
                }
                val wanted = ArrayList(order)
                wanted.removeAll(pending.toSet())
                val curPos = wanted.indexOf(current)
                if (curPos < 0) return
                wanted.addAll(curPos + 1, pending)
                if (wanted != order) {
                    player.setShuffleOrder(
                        ShuffleOrder.DefaultShuffleOrder(wanted.toIntArray(), System.nanoTime())
                    )
                }
            }.onFailure { Log.w(TAG, "keepPlayNextFirst failed", it) }
        }
        player.addListener(object : Player.Listener {
            override fun onTimelineChanged(timeline: Timeline, reason: Int) = arrange()
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = arrange()
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = arrange()
        })
    }

    override fun onCreate() {
        super.onCreate()
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        player = ExoPlayer.Builder(this)
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        smartPlaybackGuard = AureliaSmartPlaybackGuard(applicationContext, player).also { it.start() }

        // Install crash recorder once per process so recreating the service never chains handlers.
        val diag = getSharedPreferences("aurelia_diag", MODE_PRIVATE)
        fun note(text: String) {
            runCatching { diag.edit().putString("last", text).apply() }
        }
        if (!diagHandlerInstalled) {
            diagHandlerInstalled = true
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { t, e ->
                runCatching {
                    var root: Throwable = e
                    while (root.cause != null && root.cause !== root) root = root.cause!!
                    val at = root.stackTrace.firstOrNull { it.className.startsWith("com.aurelia") }
                    diag.edit().putString(
                        "last",
                        "Crash: ${root.javaClass.simpleName} ${root.message.orEmpty().take(150)} at $at\n\n" +
                            Log.getStackTraceString(e).take(4000)
                    ).commit()
                }
                previous?.uncaughtException(t, e)
            }
        }

        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady) {
                    note(
                        "Paused: " + when (reason) {
                            Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> "another app took audio focus"
                            Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> "audio output disconnected"
                            Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST -> "a pause command"
                            else -> "reason $reason"
                        }
                    )
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                note("Player error: ${error.errorCodeName}")
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (audioSessionId > 0) {
                    runCatching { dspController.attachToSession(audioSessionId) }
                        .onFailure { Log.w(TAG, "DSP attach failed", it) }
                    runCatching { visualizerEngine.attach(audioSessionId) }
                        .onFailure { Log.w(TAG, "Visualizer attach failed", it) }
                }
            }
        })

        if (player.audioSessionId > 0) {
            runCatching { dspController.attachToSession(player.audioSessionId) }
                .onFailure { Log.w(TAG, "Initial DSP attach failed", it) }
            runCatching { visualizerEngine.attach(player.audioSessionId) }
                .onFailure { Log.w(TAG, "Initial visualizer attach failed", it) }
        }

        runCatching { PlaybackMemory.restoreEq(this, dspController) }
            .onFailure { Log.w(TAG, "restoreEq failed", it) }
        runCatching { PlaybackMemory.restore(this, player) }
            .onFailure { Log.w(TAG, "restore failed", it) }

        player.addListener(object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                val queueChanged = events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION
                )
                val uiChanged = queueChanged || events.containsAny(
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                    Player.EVENT_PLAYBACK_STATE_CHANGED
                )
                if (queueChanged) {
                    runCatching { PlaybackMemory.saveQueue(this@AureliaPlaybackService, p) }
                }
                if (events.contains(Player.EVENT_IS_PLAYING_CHANGED) && p.isPlaying) {
                    runCatching { dspController.applyEq(dspController.eqSettings.value) }
                }
                if (uiChanged) {
                    publishWidget(force = queueChanged)
                }
                if (queueChanged) {
                    runCatching { AureliaWidgetProvider.refreshList(this@AureliaPlaybackService) }
                }
            }
        })

        scope.launch {
            dspController.eqSettings.collect {
                runCatching { PlaybackMemory.saveEq(this@AureliaPlaybackService, dspController) }
            }
        }

        scope.launch(Dispatchers.IO) {
            var id = 0L
            var startedAt = 0L
            var listened = 0L
            while (true) {
                val (nowId, isPlaying) = withContext(Dispatchers.Main) {
                    (player.currentMediaItem?.mediaId?.toLongOrNull() ?: 0L) to player.isPlaying
                }
                if (nowId != id) {
                    if (id != 0L) {
                        runCatching {
                            PlayLog.add(this@AureliaPlaybackService, Play(startedAt, id, listened))
                        }
                    }
                    id = nowId
                    startedAt = System.currentTimeMillis()
                    listened = 0L
                }
                if (isPlaying) listened += 1000L
                delay(1000L)
            }
        }

        scope.launch {
            var ticks = 0
            while (true) {
                if (player.isPlaying) {
                    publishLyric()
                    if (++ticks % 10 == 0) {
                        runCatching { PlaybackMemory.savePosition(this@AureliaPlaybackService, player) }
                    }
                }
                delay(650L)
            }
        }

        publishWidget(force = true)

        runCatching {
            ContextCompat.registerReceiver(
                this,
                screenOff,
                IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            screenOffRegistered = true
        }.onFailure { Log.w(TAG, "screenOff receiver registration failed", it) }

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        keepPlayNextFirst()
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(openAppIntent)
            .setCallback(quickTools)
            .build()
    }

    private fun button(name: String, icon: Int, cmd: SessionCommand) =
        CommandButton.Builder().setDisplayName(name).setIconResId(icon).setSessionCommand(cmd).build()

    /**
     * Safely opens AureliaLockActivity when the screen turns off only when:
     * - User enabled the lock screen option
     * - Audio is actively playing
     * - Overlay permission is actually granted (requires SYSTEM_ALERT_WINDOW in AndroidManifest)
     * Posted with a short delay & wrapped in runCatching to prevent OEM screen-off crashes.
     */
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_SCREEN_OFF) return
            val wanted = runCatching {
                getSharedPreferences("aurelia_lock", MODE_PRIVATE).getBoolean("on", false)
            }.getOrDefault(false)
            if (!wanted) return
            val activeSession = mediaSession ?: return
            if (!activeSession.player.isPlaying) return
            if (!Settings.canDrawOverlays(context)) return

            mainHandler.postDelayed({
                runCatching {
                    val lockIntent = Intent(context, AureliaLockActivity::class.java).apply {
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                Intent.FLAG_ACTIVITY_NO_ANIMATION
                        )
                    }
                    startActivity(lockIntent)
                }.onFailure { Log.w(TAG, "Failed to launch AureliaLockActivity on screen off", it) }
            }, 120L)
        }
    }

    private fun publishWidget(force: Boolean = false) {
        val m = player.currentMediaItem ?: return
        val now = System.currentTimeMillis()
        if (!force && now - lastWidgetUpdateMs < 400L) return
        lastWidgetUpdateMs = now

        val mediaId = m.mediaId
        val nextIdx = player.nextMediaItemIndex
        val upNextTitle = if (nextIdx != C.INDEX_UNSET && nextIdx in 0 until player.mediaItemCount) {
            player.getMediaItemAt(nextIdx).mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() }
        } else {
            null
        }

        WidgetState.title = m.mediaMetadata.title?.toString().orEmpty().ifBlank { "Aurelia Music" }
        WidgetState.artist = m.mediaMetadata.artist?.toString().orEmpty().ifBlank { "Unknown Artist" }
        WidgetState.trackUri = m.localConfiguration?.uri?.toString()
        WidgetState.isPlaying = player.isPlaying
        WidgetState.shuffle = player.shuffleModeEnabled
        WidgetState.repeat = player.repeatMode
        WidgetState.favorite = mediaId.toLongOrNull() in favorites
        WidgetState.upNext = upNextTitle

        if (mediaId != lyricsFor) loadWidgetLyrics(mediaId)
        runCatching { AureliaWidgetProvider.updateAll(this) }
            .onFailure { Log.w(TAG, "Widget updateAll failed", it) }
    }

    private fun loadWidgetLyrics(mediaId: String) {
        lyricsFor = mediaId
        lines = emptyList()
        translated = emptyList()
        lastLine = -2
        WidgetState.lyricLine = "♪"
        WidgetState.lyricBlock = ""
        val id = mediaId.toLongOrNull() ?: return
        scope.launch(Dispatchers.IO) {
            repeat(10) {
                val raw = runCatching { statsDao.get(id)?.cachedLyrics }.getOrNull()
                if (lyricsFor != mediaId) return@launch
                if (!raw.isNullOrBlank()) {
                    val parsed = runCatching {
                        lyricsService.parseLrc(raw).map { it.timeMs to it.text }
                    }.getOrDefault(emptyList())
                    withContext(Dispatchers.Main) {
                        if (lyricsFor == mediaId) lines = parsed
                    }
                    return@launch
                }
                delay(1500L)
            }
        }
    }

    private fun publishLyric() {
        if (lines.isEmpty()) return
        val at = lines.indexOfLast { player.currentPosition - WidgetState.offsetMs >= it.first }
        val tr = getSharedPreferences("aurelia_translate_v1", MODE_PRIVATE)
        if (translated.size != lines.size && tr.getBoolean("on", false)) {
            val lang = getSharedPreferences("aurelia_ui_prefs_v33", MODE_PRIVATE)
                .getString("lyrics_translate_lang", "en")
            tr.getString("tr_${lyricsFor}_$lang", null)?.let { raw ->
                runCatching {
                    val a = JSONArray(raw)
                    translated = List(a.length()) { a.optString(it) }
                }
            }
        }
        if (at < 0 || at == lastLine) return
        lastLine = at
        fun text(i: Int): String {
            val extra = if (tr.getBoolean("on", false)) {
                translated.getOrNull(i)?.takeIf { it.isNotBlank() }
            } else null
            return lines[i].second + (extra?.let { "\n   $it" } ?: "")
        }
        WidgetState.lyricLine = text(at)
        WidgetState.lyricBlock = (at - 1..at + 1)
            .filter { it in lines.indices }
            .joinToString("\n") { (if (it == at) "▸ " else "") + text(it) }
        runCatching { AureliaWidgetProvider.updateAll(this) }
            .onFailure { Log.w(TAG, "Lyric widget update failed", it) }
    }

    private fun showTab(action: String) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                if (action == AureliaWidgetProvider.TAB_QUEUE) {
                    WidgetState.tab = null
                } else {
                    val stats = statsDao.observeAll().first()
                    val ids = if (action == AureliaWidgetProvider.TAB_FAV) {
                        stats.filter { it.isFavorite }.map { it.trackId }.take(30)
                    } else {
                        stats.filter { it.lastPlayedAt > 0 }
                            .sortedByDescending { it.lastPlayedAt }
                            .map { it.trackId }
                            .take(30)
                    }
                    val rows = JSONArray()
                    ids.forEach { id ->
                        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                        runCatching {
                            contentResolver.query(uri, arrayOf("title", "artist"), null, null, null)?.use {
                                if (it.moveToFirst()) {
                                    rows.put(
                                        JSONObject()
                                            .put("id", id.toString())
                                            .put("uri", uri.toString())
                                            .put("title", it.getString(0).orEmpty())
                                            .put("artist", it.getString(1).orEmpty())
                                    )
                                }
                            }
                        }
                    }
                    getSharedPreferences("aurelia_session", MODE_PRIVATE)
                        .edit()
                        .putString("widget_list", rows.toString())
                        .apply()
                    WidgetState.tab = action
                }
            }.onFailure { Log.w(TAG, "showTab failed", it) }

            withContext(Dispatchers.Main) {
                runCatching { AureliaWidgetProvider.updateAll(this@AureliaPlaybackService) }
                runCatching { AureliaWidgetProvider.refreshList(this@AureliaPlaybackService) }
            }
        }
    }

    private fun playFromWidget(raw: String) {
        runCatching {
            val o = JSONObject(raw)
            val trackId = o.getString("id")
            var at = (0 until player.mediaItemCount).firstOrNull {
                player.getMediaItemAt(it).mediaId == trackId
            }
            if (at == null) {
                at = if (player.mediaItemCount == 0) 0 else player.currentMediaItemIndex + 1
                player.addMediaItem(
                    at,
                    MediaItem.Builder()
                        .setMediaId(trackId)
                        .setUri(Uri.parse(o.getString("uri")))
                        .setMediaMetadata(
                            MediaMetadata.Builder()
                                .setTitle(o.optString("title"))
                                .setArtist(o.optString("artist"))
                                .build()
                        )
                        .build()
                )
            }
            player.seekTo(at, 0L)
            player.prepare()
            player.play()
        }.onFailure { Log.w(TAG, "playFromWidget failed", it) }
    }

    private fun buttons(): ImmutableList<CommandButton> {
        val fav = player.currentMediaItem?.mediaId?.toLongOrNull() in favorites
        val (repeatName, repeatIcon) = when (player.repeatMode) {
            Player.REPEAT_MODE_ONE -> "Repeat one" to R.drawable.ic_aurelia_repeat_one
            Player.REPEAT_MODE_ALL -> "Repeat all" to R.drawable.ic_aurelia_repeat_all
            else -> "Repeat off" to R.drawable.ic_aurelia_repeat_off
        }
        return ImmutableList.of(
            button(
                if (fav) "Unfavorite" else "Favorite",
                if (fav) R.drawable.ic_aurelia_fav_on else R.drawable.ic_aurelia_fav_off,
                favCmd
            ),
            button(
                if (player.shuffleModeEnabled) "Shuffle on" else "Shuffle off",
                if (player.shuffleModeEnabled) R.drawable.ic_aurelia_shuffle_on else R.drawable.ic_aurelia_shuffle_off,
                shuffleCmd
            ),
            button(repeatName, repeatIcon, repeatCmd)
        )
    }

    private fun watch(session: MediaSession) {
        if (watching) return
        watching = true
        player.addListener(object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                if (events.containsAny(
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                        Player.EVENT_REPEAT_MODE_CHANGED
                    )
                ) {
                    session.setCustomLayout(buttons())
                }
            }
        })
        scope.launch {
            statsDao.observeAll().collect { stats ->
                favorites = stats.filter { it.isFavorite }.map { it.trackId }.toSet()
                WidgetState.favorite = player.currentMediaItem?.mediaId?.toLongOrNull() in favorites
                session.setCustomLayout(buttons())
                publishWidget(force = true)
            }
        }
    }

    private val quickTools = object : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                        .add(favCmd).add(shuffleCmd).add(repeatCmd).add(tabCmd).add(playCmd)
                        .build()
                )
                .setCustomLayout(buttons())
                .build()

        override fun onPostConnect(session: MediaSession, controller: MediaSession.ControllerInfo) =
            watch(session)

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                favCmd.customAction -> player.currentMediaItem?.mediaId?.toLongOrNull()?.let { id ->
                    scope.launch(Dispatchers.IO) {
                        runCatching {
                            val prev = statsDao.get(id) ?: TrackStatsEntity(id)
                            statsDao.upsert(prev.copy(isFavorite = !prev.isFavorite))
                        }.onFailure { Log.w(TAG, "Favorite toggle failed", it) }
                    }
                }
                shuffleCmd.customAction -> player.shuffleModeEnabled = !player.shuffleModeEnabled
                repeatCmd.customAction -> player.repeatMode = (player.repeatMode + 2) % 3
                tabCmd.customAction -> args.getString("tab")?.let(::showTab)
                playCmd.customAction -> args.getString("track")?.let(::playFromWidget)
            }
            session.setCustomLayout(buttons())
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        if (screenOffRegistered) {
            runCatching { unregisterReceiver(screenOff) }
            screenOffRegistered = false
        }
        runCatching { PlaybackMemory.savePosition(this, player) }
        scope.cancel()
        runCatching { visualizerEngine.release() }
        runCatching { dspController.release() }
        mediaSession?.run {
            runCatching { player.release() }
            runCatching { release() }
            mediaSession = null
        }
        smartPlaybackGuard?.stop()
        smartPlaybackGuard = null
        super.onDestroy()
    }
}
