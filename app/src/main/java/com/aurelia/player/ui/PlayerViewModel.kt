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
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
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

    private val _rawTracks = MutableStateFlow<List<Track>>(emptyList())
    private val _sortOrder = MutableStateFlow(SortOrder.RECENT)
    val sortOrder: StateFlow<SortOrder> = _sortOrder

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    val tracks: StateFlow<List<Track>> = combine(
        _rawTracks,
        statsDao.observeAll(),
        _sortOrder,
        _searchQuery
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

    private val _adaptiveAccent = MutableStateFlow(Color(0xFF7DD3FC))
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
                text = "Welcome to Aurelia AI DJ. Ask anything about music, request a time/mood mix from your library, or tap Auto-Organize to sort your tracks."
            )
        )
    )
    val aiMessages: StateFlow<List<AiMessage>> = _aiMessages

    private val _aiThinking = MutableStateFlow(false)
    val aiThinking: StateFlow<Boolean> = _aiThinking

    init {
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
                override fun onIsPlayingChanged(playing: Boolean) {
                    _isPlaying.value = playing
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
            while (true) {
                controller?.let {
                    if (it.isPlaying || _positionMs.value != it.currentPosition) {
                        _positionMs.value = it.currentPosition.coerceAtLeast(0L)
                        _durationMs.value = it.duration.coerceAtLeast(0L)
                    }
                }
                delay(180)
            }
        }
    }

    fun scanLibrary() {
        viewModelScope.launch {
            _rawTracks.value = scanner.scanTracks()
        }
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
                        palette.getDominantColor(0xFF7DD3FC.toInt())
                    )
                )
                _adaptiveAccent.value = Color(dominant)
            } catch (_: Throwable) {
                _adaptiveAccent.value = Color(0xFF7DD3FC)
            } finally {
                runCatching { retriever.release() }
            }
        }
    }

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
                if (parsed.isNotEmpty()) _lyricsLines.value = parsed else _plainLyrics.value = raw
            }
            _lyricsLoading.value = false
        }
    }

    fun togglePlayPause() {
        controller?.let { if (it.isPlaying) it.pause() else it.play() }
    }
    fun next() { controller?.seekToNextMediaItem() }
    fun previous() { controller?.seekToPreviousMediaItem() }
    fun seekTo(ms: Long) { controller?.seekTo(ms); _positionMs.value = ms }

    fun toggleShuffle() {
        val next = !_shuffleEnabled.value
        _shuffleEnabled.value = next
        controller?.shuffleModeEnabled = next
    }

    fun cycleRepeat() {
        val next = when (_repeatMode.value) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        _repeatMode.value = next
        controller?.repeatMode = next
    }

    fun toggleFavorite(track: Track) {
        viewModelScope.launch {
            val prev = statsDao.get(track.id) ?: TrackStatsEntity(track.id)
            statsDao.upsert(prev.copy(isFavorite = !prev.isFavorite))
            if (_currentTrack.value?.id == track.id) {
                _currentTrack.value = track.copy(isFavorite = !prev.isFavorite)
            }
        }
    }

    fun setPlaybackSpeed(speed: Float) { controller?.setPlaybackSpeed(speed) }
    fun updateEq(eq: EqSettings) = dspController.applyEq(eq)
    fun setGlassProfile(profile: GlassProfile) = viewModelScope.launch { settingsStore.setGlassProfile(profile) }
    fun setReducedMotion(enabled: Boolean) = viewModelScope.launch { settingsStore.setReducedMotion(enabled) }
    fun saveGeminiConfig(key: String, model: String) = viewModelScope.launch { settingsStore.setGeminiConfig(key, model) }

    fun createPlaylist(name: String, ids: List<Long> = emptyList(), category: String = "user") {
        if (name.isBlank()) return
        viewModelScope.launch {
            playlistDao.insert(
                PlaylistEntity(name = name.trim(), category = category, trackIdsCsv = ids.joinToString(","))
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
}
