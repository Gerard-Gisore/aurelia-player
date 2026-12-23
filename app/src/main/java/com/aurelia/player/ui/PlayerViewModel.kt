package com.aurelia.player.ui

import android.app.Application
import android.content.ComponentName
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.palette.graphics.Palette
import com.aurelia.player.ai.GeminiService
import com.aurelia.player.audio.AudioDspController
import com.aurelia.player.audio.AudioVisualizerEngine
import com.aurelia.player.audio.AureliaPlaybackService
import com.aurelia.player.data.*
import com.aurelia.player.media.LyricLine
import com.aurelia.player.media.LyricsService
import com.aurelia.player.media.MediaStoreScanner
import com.aurelia.player.widget.AureliaWidgetProvider
import com.aurelia.player.widget.WidgetState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlin.math.pow
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(
    application: Application,
    private val scanner: MediaStoreScanner,
    private val statsDao: TrackStatsDao,
    private val playlistDao: PlaylistDao,
    private val settingsStore: SettingsStore,
    private val dspController: AudioDspController,
    private val visualizerEngine: AudioVisualizerEngine,
    private val geminiService: GeminiService,
    private val lyricsService: LyricsService
) : AndroidViewModel(application) {

    private var controller: MediaController? = null
    private var lastSyncedLyric: String = ""

    private val _rawTracks = MutableStateFlow<List<Track>>(emptyList())
    private val _sortOrder = MutableStateFlow(SortOrder.RECENT)
    val sortOrder: StateFlow<SortOrder> = _sortOrder

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    val tracks: StateFlow<List<Track>> = combine(
        _rawTracks, statsDao.observeAll(), _sortOrder, _searchQuery
    ) { raw, stats, sort, query ->
        val statMap = stats.associateBy { it.trackId }
        val merged = raw.map { t ->
            val st = statMap[t.id]
            t.copy(
                isFavorite = st?.isFavorite ?: false,
                playCount = st?.playCount ?: 0,
                lastPlayedAt = st?.lastPlayedAt ?: 0L
            )
        }.filter {
            query.isBlank() ||
                it.title.contains(query, true) ||
                it.artist.contains(query, true) ||
                it.album.contains(query, true) ||
                it.genre.contains(query, true) ||
                it.folder.contains(query, true)
        }
        when (sort) {
            SortOrder.TITLE -> merged.sortedBy { it.title.lowercase() }
            SortOrder.ARTIST -> merged.sortedBy { it.artist.lowercase() }
            SortOrder.ALBUM -> merged.sortedBy { it.album.lowercase() }
            SortOrder.DURATION -> merged.sortedByDescending { it.durationMs }
            SortOrder.PLAYS -> merged.sortedByDescending { it.playCount }
            SortOrder.RECENT -> merged.sortedByDescending { it.dateAdded }
        }
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val playlists: StateFlow<List<PlaylistEntity>> =
        playlistDao.observeAll().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val glassProfile = settingsStore.glassProfile.stateIn(viewModelScope, SharingStarted.Eagerly, GlassProfile.MAXIMUM)
    val geminiApiKey = settingsStore.geminiApiKey.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val geminiModel = settingsStore.geminiModel.stateIn(viewModelScope, SharingStarted.Eagerly, "gemini-2.5-flash")
    val crossfadeSeconds: StateFlow<Int> = settingsStore.crossfadeSeconds.stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val replayGainEnabled: StateFlow<Boolean> = settingsStore.replayGainEnabled.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val replayGainPreampDb: StateFlow<Float> = settingsStore.replayGainPreampDb.stateIn(viewModelScope, SharingStarted.Eagerly, 0f)
    val reducedMotion = settingsStore.reducedMotion.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val dspCaps = dspController.caps
    val eqSettings = dspController.eqSettings
    val visualizerBands = visualizerEngine.bands

    private val _currentTrack = MutableStateFlow<Track?>(null)
    val currentTrack: StateFlow<Track?> = _currentTrack

    private val _queue = MutableStateFlow<List<Track>>(emptyList())
    val queue: StateFlow<List<Track>> = _queue

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs

    private val _shuffleEnabled = MutableStateFlow(false)
    val shuffleEnabled: StateFlow<Boolean> = _shuffleEnabled

    private val _repeatMode = MutableStateFlow(Player.REPEAT_MODE_ALL)
    val repeatMode: StateFlow<Int> = _repeatMode

    private val _adaptiveAccent = MutableStateFlow(Color(0xFF4CA8FF))
    val adaptiveAccent: StateFlow<Color> = _adaptiveAccent

    private val _lyricsLines = MutableStateFlow<List<LyricLine>>(emptyList())
    val lyricsLines: StateFlow<List<LyricLine>> = _lyricsLines

    private val _plainLyrics = MutableStateFlow<String?>(null)
    val plainLyrics: StateFlow<String?> = _plainLyrics

    private val _lyricsLoading = MutableStateFlow(false)
    val lyricsLoading: StateFlow<Boolean> = _lyricsLoading

    private val _aiMessages = MutableStateFlow(
        listOf(
            AiMessage(
                isUser = false,
                text = "Hey! I'm Aurelia AI DJ. Ask me anything about music in the world, get song/mood recommendations, or tap Auto-Organize to create smart genre & mood playlists from your phone."
            )
        )
    )
    val aiMessages: StateFlow<List<AiMessage>> = _aiMessages

    private val _aiThinking = MutableStateFlow(false)
    val aiThinking: StateFlow<Boolean> = _aiThinking

    private val _aiSavedNotice = MutableStateFlow(false)
    val aiSavedNotice: StateFlow<Boolean> = _aiSavedNotice

    private val _device = MutableStateFlow<String?>(null)
    val device: StateFlow<String?> = _device

    private fun watchDevices() {
        val am = getApplication<Application>().getSystemService(android.media.AudioManager::class.java)
        fun refresh() {
            // 3/4 wired, 8 Bluetooth, 11/22 USB, 26/27 LE Audio
            _device.value = am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)
                .firstOrNull { it.type in listOf(3, 4, 8, 11, 22, 26, 27) }?.productName?.toString()
            WidgetState.device = _device.value
            AureliaWidgetProvider.updateAll(getApplication())
        }
        am.registerAudioDeviceCallback(object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out android.media.AudioDeviceInfo>) = refresh()
            override fun onAudioDevicesRemoved(removed: Array<out android.media.AudioDeviceInfo>) = refresh()
        }, null)
        refresh()
    }

    init {
        watchDevices()
        viewModelScope.launch {
            combine(statsDao.observeAll(), _currentTrack) { stats, t -> t to (stats.find { it.trackId == t?.id }?.isFavorite == true) }
                .collect { (t, fav) ->
                    if (t != null && t.isFavorite != fav) _currentTrack.value = t.copy(isFavorite = fav)
                    WidgetState.favorite = fav
                    AureliaWidgetProvider.updateAll(getApplication())
                }
        }
        WidgetState.onAction = { action ->
            when (action) {
                AureliaWidgetProvider.ACTION_PREV -> previous()
                AureliaWidgetProvider.ACTION_TOGGLE -> togglePlayPause()
                AureliaWidgetProvider.ACTION_NEXT -> next()
                AureliaWidgetProvider.ACTION_FAV -> _currentTrack.value?.let { toggleFavorite(it) }
                AureliaWidgetProvider.ACTION_SHUFFLE -> toggleShuffle()
                AureliaWidgetProvider.ACTION_REPEAT -> cycleRepeat()
            }
        }
        connectMediaSession()
        startProgressTicker()
    }

    private fun connectMediaSession() {
        val app = getApplication<Application>()
        val token = SessionToken(app, ComponentName(app, AureliaPlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        future.addListener({
            val mc = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = mc
            mc.repeatMode = _repeatMode.value
            mc.addListener(object : Player.Listener {
                override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) { _shuffleEnabled.value = shuffleModeEnabled; WidgetState.shuffle = shuffleModeEnabled; AureliaWidgetProvider.updateAll(getApplication()) }
                override fun onRepeatModeChanged(repeatMode: Int) { _repeatMode.value = repeatMode; WidgetState.repeat = repeatMode; AureliaWidgetProvider.updateAll(getApplication()) }
                override fun onIsPlayingChanged(playing: Boolean) {
                    _isPlaying.value = playing
                    WidgetState.isPlaying = playing
                    AureliaWidgetProvider.updateAll(app)
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    val id = mediaItem?.mediaId?.toLongOrNull() ?: return
                    val found = _rawTracks.value.find { it.id == id } ?: return
                    selectCurrentTrack(found)
                }
            })
        }, app.mainExecutor)
    }

    private fun startProgressTicker() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            while (true) {
                controller?.let { mc ->
                    if (mc.isPlaying || _positionMs.value != mc.currentPosition) {
                        val pos = mc.currentPosition.coerceAtLeast(0L)
                        _positionMs.value = pos
                        val dur = mc.duration.coerceAtLeast(0L)
                        _durationMs.value = dur
                        applyPlaybackGain(mc, pos, dur)

                        // Update widget + notification with live synced lyric line
                        val lines = _lyricsLines.value
                        if (lines.isNotEmpty()) {
                            val active = lines.lastOrNull { pos >= it.timeMs }?.text.orEmpty()
                            if (active.isNotBlank() && active != lastSyncedLyric) {
                                lastSyncedLyric = active
                                WidgetState.lyricLine = active
                                val at = lines.indexOfLast { pos >= it.timeMs }
                                WidgetState.upNext = controller?.let { c ->
                                    if (c.hasNextMediaItem()) c.getMediaItemAt(c.nextMediaItemIndex).mediaMetadata.title?.toString() else null
                                }
                                WidgetState.lyricBlock = (at - 1..at + 2).mapNotNull { lines.getOrNull(it)?.let { l -> if (it == at) "▶ " + l.text else l.text } }.joinToString("\n")
                                AureliaWidgetProvider.updateAll(app)
                                pushLyricToNotification(mc, active)
                            }
                        }
                    }
                }
                delay(220)
            }
        }
    }

    private fun pushLyricToNotification(mc: MediaController, lyric: String) {
        val current = _currentTrack.value ?: return
        val idx = mc.currentMediaItemIndex
        if (idx < 0 || idx >= mc.mediaItemCount) return
        val updatedMeta = MediaMetadata.Builder()
            .setTitle(current.title)
            .setArtist("${current.artist} • $lyric")
            .setAlbumTitle(current.album)
            .setSubtitle(lyric)
            .build()
        val updatedItem = MediaItem.Builder()
            .setMediaId(current.id.toString())
            .setUri(Uri.parse(current.uri))
            .setMediaMetadata(updatedMeta)
            .build()
        // Update playlist metadata gently only on widget/display (skip replace to avoid audio glitch!)
        WidgetState.lyricLine = lyric
    }

    fun scanLibrary() {
        viewModelScope.launch { _rawTracks.value = scanner.scanTracks() }
    }

    fun setSearchQuery(q: String) { _searchQuery.value = q }
    fun setSortOrder(order: SortOrder) { _sortOrder.value = order }

    private fun toMediaItem(t: Track): MediaItem {
        val meta = MediaMetadata.Builder()
            .setTitle(t.title)
            .setArtist(t.artist)
            .setAlbumTitle(t.album)
            .setGenre(t.genre)
            .build()
        return MediaItem.Builder()
            .setMediaId(t.id.toString())
            .setUri(Uri.parse(t.uri))
            .setMediaMetadata(meta)
            .build()
    }

    fun playTrack(track: Track, list: List<Track> = tracks.value) {
        val activeList = if (list.isEmpty()) listOf(track) else list
        _queue.value = activeList
        val idx = activeList.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        controller?.let { mc ->
            mc.setMediaItems(activeList.map(::toMediaItem), idx, 0L)
            mc.prepare()
            mc.play()
        }
        selectCurrentTrack(track)
    }

    private fun selectCurrentTrack(track: Track) {
        _currentTrack.value = track
        _durationMs.value = track.durationMs
        lastSyncedLyric = ""
        WidgetState.lyricBlock = ""
        WidgetState.title = track.title
        WidgetState.artist = track.artist
        WidgetState.trackUri = track.uri
        WidgetState.lyricLine = "♪ Loading lyrics..."
        WidgetState.isPlaying = true
        AureliaWidgetProvider.updateAll(getApplication())

        viewModelScope.launch {
            settingsStore.setLastTrackId(track.id)
            val prev = statsDao.get(track.id) ?: TrackStatsEntity(track.id)
            statsDao.upsert(prev.copy(playCount = prev.playCount + 1, lastPlayedAt = System.currentTimeMillis()))
            extractAdaptiveAccent(track)
            loadLyricsFor(track)
        }
    }

    private fun extractAdaptiveAccent(track: Track) {
        viewModelScope.launch(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(getApplication<Application>(), Uri.parse(track.uri))
                val bytes = retriever.embeddedPicture ?: return@launch
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@launch
                val palette = Palette.from(bmp).generate()
                val dominant = palette.getVibrantColor(
                    palette.getLightVibrantColor(
                        palette.getDominantColor(0xFF4CA8FF.toInt())
                    )
                )
                _adaptiveAccent.value = Color(dominant)
            } catch (_: Throwable) {
                _adaptiveAccent.value = Color(0xFF4CA8FF)
            } finally {
                runCatching { retriever.release() }
            }
        }
    }

    private val _sleepMinutes = MutableStateFlow(0)
    val sleepMinutes: StateFlow<Int> = _sleepMinutes
    private var sleepJob: kotlinx.coroutines.Job? = null

    /** Off, 15, 30, 60 minutes. */
    fun cycleSleepTimer() {
        val next = when (_sleepMinutes.value) { 0 -> 15; in 1..15 -> 30; in 16..30 -> 60; else -> 0 }
        sleepJob?.cancel()
        _sleepMinutes.value = next
        if (next > 0) sleepJob = viewModelScope.launch {
            while (_sleepMinutes.value > 0) { delay(60_000); _sleepMinutes.value -= 1 }
            controller?.pause()
        }
    }

    suspend fun about(query: String) = lyricsService.about(query)

    fun loadLyricsFor(track: Track) {
        viewModelScope.launch {
            _lyricsLoading.value = true
            _lyricsLines.value = emptyList()
            _plainLyrics.value = null
            val cached = statsDao.get(track.id)?.cachedLyrics
            val raw = cached ?: lyricsService.fetchLyrics(track)?.also {
                val prev = statsDao.get(track.id) ?: TrackStatsEntity(track.id)
                statsDao.upsert(prev.copy(cachedLyrics = it))
            }
            if (!raw.isNullOrBlank()) {
                val parsed = lyricsService.parseLrc(raw)
                if (parsed.isNotEmpty()) {
                    _lyricsLines.value = parsed
                    WidgetState.lyricLine = parsed.first().text
                } else {
                    _plainLyrics.value = raw
                    WidgetState.lyricLine = raw.lines().firstOrNull { it.isNotBlank() } ?: "♪ Lyrics loaded"
                }
            } else {
                WidgetState.lyricLine = "♪ Instrumental / no lyrics found"
            }
            AureliaWidgetProvider.updateAll(getApplication())
            _lyricsLoading.value = false
        }
    }

    fun togglePlayPause() { controller?.let { if (it.isPlaying) it.pause() else it.play() } }
    fun next() { controller?.seekToNextMediaItem() }
    fun previous() { controller?.seekToPreviousMediaItem() }
    fun seekTo(ms: Long) { controller?.seekTo(ms); _positionMs.value = ms }
    fun toggleShuffle() { val n = !_shuffleEnabled.value; _shuffleEnabled.value = n; controller?.shuffleModeEnabled = n }
    fun cycleRepeat() {
        val next = when (_repeatMode.value) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        _repeatMode.value = next; controller?.repeatMode = next
    }

    fun toggleFavorite(track: Track) {
        viewModelScope.launch {
            val prev = statsDao.get(track.id) ?: TrackStatsEntity(track.id)
            statsDao.upsert(prev.copy(isFavorite = !prev.isFavorite))
            if (_currentTrack.value?.id == track.id) _currentTrack.value = track.copy(isFavorite = !prev.isFavorite)
        }
    }

    fun updateEq(eq: EqSettings) = dspController.applyEq(eq)
    fun setCrossfadeSeconds(seconds: Int) {
        viewModelScope.launch { settingsStore.setCrossfadeSeconds(seconds) }
    }

    fun setReplayGainEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setReplayGainEnabled(enabled)
            controller?.let { applyPlaybackGain(it, it.currentPosition, it.duration) }
        }
    }

    fun setReplayGainPreampDb(db: Float) {
        viewModelScope.launch {
            settingsStore.setReplayGainPreampDb(db)
            controller?.let { applyPlaybackGain(it, it.currentPosition, it.duration) }
        }
    }

    private fun computeReplayGainFactor(): Float {
        if (!replayGainEnabled.value) return 1.0f
        val baseDb = -2.0f + replayGainPreampDb.value
        return (10.0.pow(baseDb / 20.0)).toFloat().coerceIn(0.2f, 1.0f)
    }

    private fun applyPlaybackGain(mc: MediaController, posMs: Long, durMs: Long) {
        val baseGain = computeReplayGainFactor()
        val xfMs = crossfadeSeconds.value * 1000L
        val xfFactor = if (xfMs > 0L && durMs > xfMs * 2L) {
            when {
                posMs < xfMs -> (posMs.toFloat() / xfMs.toFloat()).coerceIn(0.08f, 1f)
                durMs - posMs < xfMs -> ((durMs - posMs).toFloat() / xfMs.toFloat()).coerceIn(0.08f, 1f)
                else -> 1f
            }
        } else 1f
        runCatching { mc.volume = (baseGain * xfFactor).coerceIn(0.05f, 1f) }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val currentList = _queue.value.toMutableList()
        if (fromIndex !in currentList.indices || toIndex !in currentList.indices || fromIndex == toIndex) return
        val item = currentList.removeAt(fromIndex)
        currentList.add(toIndex, item)
        _queue.value = currentList
        runCatching { controller?.moveMediaItem(fromIndex, toIndex) }
    }

    fun removeFromQueue(index: Int) {
        val currentList = _queue.value.toMutableList()
        if (index !in currentList.indices) return
        currentList.removeAt(index)
        _queue.value = currentList
        runCatching { controller?.removeMediaItem(index) }
    }

    fun setGlassProfile(profile: GlassProfile) = viewModelScope.launch { settingsStore.setGlassProfile(profile) }

    fun saveGeminiConfig(key: String, model: String) {
        viewModelScope.launch {
            settingsStore.setGeminiConfig(key.trim(), model.trim().ifBlank { "gemini-2.5-flash" })
            _aiSavedNotice.value = true
            delay(2500)
            _aiSavedNotice.value = false
        }
    }

    fun clearUpcoming() {
        val mc = controller ?: return
        val keep = mc.currentMediaItemIndex + 1
        if (keep < mc.mediaItemCount) mc.removeMediaItems(keep, mc.mediaItemCount)
        _queue.value = _queue.value.take(keep)
    }

    fun enqueue(track: Track, next: Boolean) {
        val mc = controller ?: return
        if (mc.mediaItemCount == 0) { playTrack(track, listOf(track)); return }
        val at = if (next) mc.currentMediaItemIndex + 1 else mc.mediaItemCount
        mc.addMediaItem(at, toMediaItem(track))
        _queue.value = _queue.value.toMutableList().apply { add(at.coerceIn(0, size), track) }
    }

    fun addToPlaylist(pl: PlaylistEntity, track: Track) = viewModelScope.launch {
        val ids = pl.trackIdsCsv.split(",").filter { it.isNotBlank() }
        playlistDao.insert(pl.copy(trackIdsCsv = (ids + track.id.toString()).distinct().joinToString(",")))
    }

    fun createPlaylist(name: String, ids: List<Long> = emptyList(), category: String = "user", desc: String = "") {
        if (name.isBlank()) return
        viewModelScope.launch {
            playlistDao.insert(
                PlaylistEntity(name = name.trim(), description = desc, category = category, trackIdsCsv = ids.joinToString(","))
            )
        }
    }

    fun deletePlaylist(pl: PlaylistEntity) = viewModelScope.launch { playlistDao.delete(pl) }

    fun askAi(question: String) {
        if (question.isBlank() || _aiThinking.value) return
        _aiMessages.value = _aiMessages.value + AiMessage(isUser = true, text = question.trim())
        _aiThinking.value = true
        viewModelScope.launch {
            val reply = geminiService.ask(
                apiKey = geminiApiKey.value,
                model = geminiModel.value,
                question = question,
                tracks = _rawTracks.value,
                currentTrack = _currentTrack.value
            )
            _aiMessages.value = _aiMessages.value + AiMessage(
                isUser = false,
                text = reply.text,
                recommendedIds = reply.recommendedIds,
                suggestedPlaylistName = reply.suggestedPlaylistName
            )
            _aiThinking.value = false
        }
    }

    fun autoOrganizeLibraryWithAi() {
        if (_aiThinking.value) return
        _aiThinking.value = true
        _aiMessages.value = _aiMessages.value + AiMessage(isUser = true, text = "Auto-organize my library into smart genre & mood playlists")
        viewModelScope.launch {
            val res = geminiService.autoOrganizePlaylists(geminiApiKey.value, geminiModel.value, _rawTracks.value)
            if (res.isSuccess) {
                val drafts = res.getOrThrow()
                drafts.forEach { createPlaylist(it.name, it.trackIds, it.category, it.description) }
                val summary = drafts.joinToString("\n") { "• ${it.name} (${it.trackIds.size} tracks)" }
                _aiMessages.value = _aiMessages.value + AiMessage(
                    isUser = false,
                    text = "Created ${drafts.size} smart playlists! Open Library → Playlists to play them:\n$summary"
                )
            } else {
                _aiMessages.value = _aiMessages.value + AiMessage(
                    isUser = false,
                    text = "Could not organize: ${res.exceptionOrNull()?.message}"
                )
            }
            _aiThinking.value = false
        }
    }
}
