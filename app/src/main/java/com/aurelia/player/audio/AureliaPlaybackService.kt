package com.aurelia.player.audio

import com.aurelia.player.widget.WidgetState
import com.aurelia.player.widget.AureliaWidgetProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.cancel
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
    @Inject lateinit var lyricsService: com.aurelia.player.media.LyricsService

    @Inject lateinit var statsDao: com.aurelia.player.data.TrackStatsDao
    private val scope = kotlinx.coroutines.MainScope()
    private val favCmd = SessionCommand("aurelia.FAVORITE", Bundle.EMPTY)

    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer

    /** With shuffle on, "Play next" songs are moved to the front of the shuffle order; the rest stays shuffled. */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun keepPlayNextFirst() {
        val played = HashSet<String>()
        fun key(i: Int): Pair<Long, String>? {
            val item = player.getMediaItemAt(i)
            val stamp = item.mediaMetadata.extras?.getLong("playNext", 0L) ?: 0L
            return if (stamp > 0L) stamp to "$stamp:${item.mediaId}" else null
        }
        fun arrange() {
            val current = player.currentMediaItemIndex
            if (player.mediaItemCount == 0) return
            key(current)?.let { played.add(it.second) }
            if (!player.shuffleModeEnabled) return
            val pending = (0 until player.mediaItemCount)
                .filter { i -> i != current && key(i)?.let { it.second !in played } == true }
                .sortedByDescending { key(it)!!.first }
            if (pending.isEmpty()) return
            val timeline = player.currentTimeline
            val order = ArrayList<Int>()
            var i = timeline.getFirstWindowIndex(true)
            while (i != androidx.media3.common.C.INDEX_UNSET && order.size < timeline.windowCount) {
                order.add(i)
                i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true)
            }
            val wanted = ArrayList(order).apply { removeAll(pending.toSet()); addAll(indexOf(current) + 1, pending) }
            if (wanted != order) player.setShuffleOrder(
                androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder(wanted.toIntArray(), System.nanoTime()))
        }
        player.addListener(object : Player.Listener {
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) = arrange()
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = arrange()
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) = arrange()
        })
    }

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
            .setWakeMode(androidx.media3.common.C.WAKE_MODE_NETWORK)
            .build()

        // Records why playback stopped or the app crashed, and shows it when the screen comes back.
        val diag = getSharedPreferences("aurelia_diag", MODE_PRIVATE)
        fun note(text: String) { diag.edit().putString("last", text).commit() }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            var root: Throwable = e
            while (root.cause != null && root.cause !== root) root = root.cause!!
            val at = root.stackTrace.firstOrNull { it.className.startsWith("com.aurelia") }
            note("Crash: " + root.javaClass.simpleName + " " + root.message.orEmpty().take(150) + " at " + at +
                "\n\n" + android.util.Log.getStackTraceString(e).take(4000))
            previous?.uncaughtException(t, e)
        }
        fun report() = diag.getString("last", null)?.let {
            getSystemService(android.content.ClipboardManager::class.java)
                .setPrimaryClip(android.content.ClipData.newPlainText("Aurelia report", it))
            android.widget.Toast.makeText(this, "Report copied, paste it in chat. " + it.take(90), android.widget.Toast.LENGTH_LONG).show()
            diag.edit().remove("last").apply()
        }
        report()
        screenOnReport = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, i: Intent) { report() }
        }
        androidx.core.content.ContextCompat.registerReceiver(this, screenOnReport,
            android.content.IntentFilter(Intent.ACTION_SCREEN_ON),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady) note("Paused: " + when (reason) {
                    Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> "another app took audio focus"
                    Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> "audio output disconnected"
                    Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST -> "a pause command"
                    else -> "reason $reason"
                })
            }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                note("Player error: " + error.errorCodeName)
            }
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                dspController.attachToSession(audioSessionId)
                visualizerEngine.attach(audioSessionId)
            }
        })

        dspController.attachToSession(player.audioSessionId)
        visualizerEngine.attach(player.audioSessionId)

        PlaybackMemory.restoreEq(this, dspController)
        PlaybackMemory.restore(this, player)
        player.addListener(object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION))
                    PlaybackMemory.saveQueue(this@AureliaPlaybackService, p)
                else PlaybackMemory.savePosition(this@AureliaPlaybackService, p)
                if (events.contains(Player.EVENT_IS_PLAYING_CHANGED) && p.isPlaying)
                    dspController.applyEq(dspController.eqSettings.value)
                publishWidget()
                if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION))
                    AureliaWidgetProvider.refreshList(this@AureliaPlaybackService)
            }
        })
        scope.launch {
            dspController.eqSettings.collect { PlaybackMemory.saveEq(this@AureliaPlaybackService, dspController) }
        }
        scope.launch {
            var id = 0L
            var startedAt = 0L
            var listened = 0L
            while (true) {
                val now = player.currentMediaItem?.mediaId?.toLongOrNull() ?: 0L
                if (now != id) {
                    if (id != 0L) com.aurelia.player.media.PlayLog.add(this@AureliaPlaybackService,
                        com.aurelia.player.media.Play(startedAt, id, listened))
                    id = now
                    startedAt = System.currentTimeMillis()
                    listened = 0L
                }
                if (player.isPlaying) listened += 1000
                kotlinx.coroutines.delay(1000)
            }
        }
        scope.launch {
            var ticks = 0
            while (true) {
                if (player.isPlaying) {
                    publishLyric()
                    if (++ticks % 10 == 0) PlaybackMemory.savePosition(this@AureliaPlaybackService, player)
                }
                kotlinx.coroutines.delay(500)
            }
        }
        publishWidget()
        androidx.core.content.ContextCompat.registerReceiver(this, screenOff,
            android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)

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

    private val shuffleCmd = SessionCommand("aurelia.SHUFFLE", Bundle.EMPTY)
    private val repeatCmd = SessionCommand("aurelia.REPEAT", Bundle.EMPTY)

    private fun button(name: String, icon: Int, cmd: SessionCommand) =
        CommandButton.Builder().setDisplayName(name).setIconResId(icon).setSessionCommand(cmd).build()

    private val screenOff = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: android.content.Intent) {
            val wanted = getSharedPreferences("aurelia_lock", MODE_PRIVATE).getBoolean("on", false)
            if (wanted && mediaSession?.player?.isPlaying == true && android.provider.Settings.canDrawOverlays(context)) runCatching {
                startActivity(android.content.Intent(context, com.aurelia.player.ui.AureliaLockActivity::class.java)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    private var lyricsFor: String? = null
    private var lines: List<Pair<Long, String>> = emptyList()
    private var translated: List<String> = emptyList()
    private var lastLine = -2

    private fun publishWidget() {
        val m = player.currentMediaItem ?: return
        WidgetState.title = m.mediaMetadata.title?.toString().orEmpty()
        WidgetState.artist = m.mediaMetadata.artist?.toString().orEmpty()
        WidgetState.trackUri = m.localConfiguration?.uri?.toString()
        WidgetState.isPlaying = player.isPlaying
        WidgetState.shuffle = player.shuffleModeEnabled
        WidgetState.repeat = player.repeatMode
        if (m.mediaId != lyricsFor) loadWidgetLyrics(m.mediaId)
        AureliaWidgetProvider.updateAll(this)
    }

    private fun loadWidgetLyrics(mediaId: String) {
        lyricsFor = mediaId
        lines = emptyList()
        translated = emptyList()
        lastLine = -2
        WidgetState.lyricLine = "♪"
        WidgetState.lyricBlock = ""
        val id = mediaId.toLongOrNull() ?: return
        scope.launch {
            // The app fetches and caches lyrics; wait a little for that before giving up.
            repeat(10) {
                val raw = statsDao.get(id)?.cachedLyrics
                if (lyricsFor != mediaId) return@launch
                if (!raw.isNullOrBlank()) {
                    lines = lyricsService.parseLrc(raw).map { it.timeMs to it.text }
                    return@launch
                }
                kotlinx.coroutines.delay(1500)
            }
        }
    }

    private fun publishLyric() {
        if (lines.isEmpty()) return
        val at = lines.indexOfLast { player.currentPosition - WidgetState.offsetMs >= it.first }
        val tr = getSharedPreferences("aurelia_translate_v1", MODE_PRIVATE)
        if (translated.size != lines.size && tr.getBoolean("on", false)) {
            val lang = getSharedPreferences("aurelia_ui_prefs_v33", MODE_PRIVATE).getString("lyrics_translate_lang", "en")
            tr.getString("tr_${lyricsFor}_$lang", null)?.let { raw ->
                val a = org.json.JSONArray(raw)
                translated = List(a.length()) { a.optString(it) }
            }
        }
        if (at < 0 || at == lastLine) return
        lastLine = at
        fun text(i: Int): String {
            val extra = if (tr.getBoolean("on", false)) translated.getOrNull(i)?.takeIf { it.isNotBlank() } else null
            return lines[i].second + (extra?.let { "\n   $it" } ?: "")
        }
        WidgetState.lyricLine = text(at)
        WidgetState.lyricBlock = (at - 1..at + 1).filter { it in lines.indices }
            .joinToString("\n") { (if (it == at) "▸ " else "") + text(it) }
        AureliaWidgetProvider.updateAll(this)
    }

    private val tabCmd = SessionCommand("aurelia.TAB", Bundle.EMPTY)
    private val playCmd = SessionCommand("aurelia.PLAY", Bundle.EMPTY)

    private fun showTab(action: String) {
        scope.launch {
            if (action == AureliaWidgetProvider.TAB_QUEUE) WidgetState.tab = null
            else {
                val stats = statsDao.observeAll().first()
                val ids = if (action == AureliaWidgetProvider.TAB_FAV) stats.filter { it.isFavorite }.map { it.trackId }.take(30)
                    else stats.filter { it.lastPlayedAt > 0 }.sortedByDescending { it.lastPlayedAt }.map { it.trackId }.take(30)
                val rows = org.json.JSONArray()
                ids.forEach { id ->
                    val uri = android.content.ContentUris.withAppendedId(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    contentResolver.query(uri, arrayOf("title", "artist"), null, null, null)?.use {
                        if (it.moveToFirst()) rows.put(org.json.JSONObject().put("id", id.toString()).put("uri", uri.toString())
                            .put("title", it.getString(0)).put("artist", it.getString(1)))
                    }
                }
                getSharedPreferences("aurelia_session", MODE_PRIVATE).edit().putString("widget_list", rows.toString()).apply()
                WidgetState.tab = action
            }
            AureliaWidgetProvider.updateAll(this@AureliaPlaybackService)
            AureliaWidgetProvider.refreshList(this@AureliaPlaybackService)
        }
    }

    private fun playFromWidget(raw: String) {
        val o = org.json.JSONObject(raw)
        var at = (0 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).mediaId == o.getString("id") }
        if (at == null) {
            at = if (player.mediaItemCount == 0) 0 else player.currentMediaItemIndex + 1
            player.addMediaItem(at, androidx.media3.common.MediaItem.Builder().setMediaId(o.getString("id"))
                .setUri(android.net.Uri.parse(o.getString("uri")))
                .setMediaMetadata(androidx.media3.common.MediaMetadata.Builder()
                    .setTitle(o.optString("title")).setArtist(o.optString("artist")).build())
                .build())
        }
        player.seekTo(at, 0)
        player.prepare()
        player.play()
    }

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
                    .add(favCmd).add(shuffleCmd).add(repeatCmd).add(tabCmd).add(playCmd).build())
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
                tabCmd.customAction -> args.getString("tab")?.let(::showTab)
                playCmd.customAction -> args.getString("track")?.let(::playFromWidget)
            }
            session.setCustomLayout(buttons())
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    private var screenOnReport: android.content.BroadcastReceiver? = null

    override fun onDestroy() {
        screenOnReport?.let { runCatching { unregisterReceiver(it) } }
        runCatching { unregisterReceiver(screenOff) }
        PlaybackMemory.savePosition(this, player)
        scope.cancel()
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
