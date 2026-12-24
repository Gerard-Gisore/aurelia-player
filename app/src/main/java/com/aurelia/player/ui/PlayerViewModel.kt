package com.aurelia.player.ui

import android.app.Application
import android.content.ComponentName
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkRequest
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
import com.aurelia.player.media.LyricsCandidate
import com.aurelia.player.media.LyricsService
import com.aurelia.player.media.EnrichedTrackMeta
import com.aurelia.player.media.ExternalArtistProfile
import com.aurelia.player.media.InternetMusicService
import com.aurelia.player.media.OnlinePlaylistItem
import com.aurelia.player.media.OnlineTrackItem
import com.aurelia.player.media.MediaStoreScanner
import com.aurelia.player.media.ArtworkRepository
import com.aurelia.player.media.DownloadTask
import com.aurelia.player.media.YtDlpDownloadManager
import com.aurelia.player.media.MetadataEnricher
import com.aurelia.player.media.RelatedArtistItem
import com.aurelia.player.widget.AureliaWidgetProvider
import com.aurelia.player.widget.WidgetState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.pow
import javax.inject.Inject

data class TrackFileDetails(
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String?,
    val composer: String?,
    val genre: String,
    val year: Int,
    val trackNumber: String?,
    val bitrateKbps: Int?,
    val sampleRateHz: Int?,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val folder: String,
    val playCount: Int,
    val lastPlayedAt: Long,
    val hasEmbeddedLyrics: Boolean,
    val lyricsSource: String?
)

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
    private val lyricsService: LyricsService,
    private val metadataEnricher: MetadataEnricher,
    private val internetMusicService: InternetMusicService,
    private val ytDlpDownloadManager: YtDlpDownloadManager,
    private val artworkRepository: ArtworkRepository,
    private val listeningStatsTracker: ListeningStatsTracker,
    private val backupRestoreManager: BackupRestoreManager
) : AndroidViewModel(application) {

    private var controller: MediaController? = null
    private var lastSyncedLyric: String = ""

    private val _rawTracks = MutableStateFlow<List<Track>>(emptyList())
    private val _enrichedMeta = MutableStateFlow<Map<Long, EnrichedTrackMeta>>(metadataEnricher.loadAllCached())
    val enrichedMeta: StateFlow<Map<Long, EnrichedTrackMeta>> = _enrichedMeta
    private val _enrichStatus = MutableStateFlow<String?>(null)
    val enrichStatus: StateFlow<String?> = _enrichStatus
    private val _trendingSongs = MutableStateFlow<List<OnlineTrackItem>>(emptyList())
    val trendingSongs: StateFlow<List<OnlineTrackItem>> = _trendingSongs
    private val _chartTracks = MutableStateFlow<List<OnlineTrackItem>>(emptyList())
    val chartTracks: StateFlow<List<OnlineTrackItem>> = _chartTracks
    private val _chartPlaylists = MutableStateFlow<List<OnlinePlaylistItem>>(emptyList())
    val chartPlaylists: StateFlow<List<OnlinePlaylistItem>> = _chartPlaylists
    private val _internetLoading = MutableStateFlow(false)
    val internetLoading: StateFlow<Boolean> = _internetLoading
    private val _isOnline = MutableStateFlow(internetMusicService.isOnline())
    val isOnline: StateFlow<Boolean> = _isOnline
    private val _translatedLyrics = MutableStateFlow<List<String>>(emptyList())
    val translatedLyrics: StateFlow<List<String>> = _translatedLyrics
    private val _translatingLyrics = MutableStateFlow(false)
    val translatingLyrics: StateFlow<Boolean> = _translatingLyrics
    private val _sortOrder = MutableStateFlow(SortOrder.RECENT)
    val sortOrder: StateFlow<SortOrder> = _sortOrder

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    val tracks: StateFlow<List<Track>> = combine(
        _rawTracks, statsDao.observeAll(), _enrichedMeta, _sortOrder, _searchQuery
    ) { raw, stats, enriched, sort, query ->
        val statMap = stats.associateBy { it.trackId }
        val merged = raw.map { t ->
            val st = statMap[t.id]
            val em = enriched[t.id]
            val bestGenre = if (!MetadataEnricher.isGenericGenre(t.genre)) t.genre else em?.genre ?: t.genre
            val bestYear = if (t.year > 0) t.year else (em?.releaseYear ?: 0)
            t.copy(
                genre = bestGenre,
                year = bestYear,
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

    /** Unfiltered library tracks merged with latest live stats for Home/Album/Artist pages. */
    val allTracks: StateFlow<List<Track>> = combine(
        _rawTracks, statsDao.observeAll(), _enrichedMeta
    ) { raw, stats, enriched ->
        val statMap = stats.associateBy { it.trackId }
        raw.map { t ->
            val st = statMap[t.id]
            val em = enriched[t.id]
            val bestGenre = if (!MetadataEnricher.isGenericGenre(t.genre)) t.genre else em?.genre ?: t.genre
            val bestYear = if (t.year > 0) t.year else (em?.releaseYear ?: 0)
            t.copy(
                genre = bestGenre,
                year = bestYear,
                isFavorite = st?.isFavorite ?: false,
                playCount = st?.playCount ?: 0,
                lastPlayedAt = st?.lastPlayedAt ?: 0L
            )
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

    private val _adaptiveAccent = MutableStateFlow(Color(0xFF5DA9FF))
    val adaptiveAccent: StateFlow<Color> = _adaptiveAccent

    private val _lyricsLines = MutableStateFlow<List<LyricLine>>(emptyList())
    val lyricsLines: StateFlow<List<LyricLine>> = _lyricsLines

    private val _plainLyrics = MutableStateFlow<String?>(null)
    val plainLyrics: StateFlow<String?> = _plainLyrics

    private val _lyricsLoading = MutableStateFlow(false)
    val lyricsLoading: StateFlow<Boolean> = _lyricsLoading

    private val _lyricsSource = MutableStateFlow<String?>(null)
    val lyricsSource: StateFlow<String?> = _lyricsSource

    private val _lyricsOffsetMs = MutableStateFlow(0L)
    val lyricsOffsetMs: StateFlow<Long> = _lyricsOffsetMs

    private val _aiMessages = MutableStateFlow(
        listOf(
            AiMessage(
                isUser = false,
                text = "Welcome to Aurelia AI DJ. Ask about any song, mood, artist, or ideal EQ preset — or tap Auto-Organize to build smart playlists from your library."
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
        runCatching {
            val cm = application.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            cm?.registerNetworkCallback(
                NetworkRequest.Builder().build(),
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        val wasOffline = !_isOnline.value
                        _isOnline.value = true
                        if (wasOffline) refreshInternetSection(force = false)
                    }
                    override fun onLost(network: Network) {
                        _isOnline.value = internetMusicService.isOnline()
                    }
                }
            )
        }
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
        refreshInternetSection(force = false)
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
                override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                    _shuffleEnabled.value = shuffleModeEnabled
                    WidgetState.shuffle = shuffleModeEnabled
                    AureliaWidgetProvider.updateAll(getApplication())
                }
                override fun onRepeatModeChanged(repeatMode: Int) {
                    _repeatMode.value = repeatMode
                    WidgetState.repeat = repeatMode
                    AureliaWidgetProvider.updateAll(getApplication())
                }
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

                        val adjPos = (pos - _lyricsOffsetMs.value).coerceAtLeast(0L)
                        val lines = _lyricsLines.value
                        if (lines.isNotEmpty()) {
                            val active = lines.lastOrNull { adjPos >= it.timeMs }?.text.orEmpty()
                            if (active.isNotBlank() && active != lastSyncedLyric) {
                                lastSyncedLyric = active
                                WidgetState.lyricLine = active
                                val at = lines.indexOfLast { adjPos >= it.timeMs }
                                WidgetState.upNext = controller?.let { c ->
                                    if (c.hasNextMediaItem()) c.getMediaItemAt(c.nextMediaItemIndex).mediaMetadata.title?.toString() else null
                                }
                                WidgetState.lyricBlock = (at - 1..at + 2).mapNotNull {
                                    lines.getOrNull(it)?.let { l -> if (it == at) "▸ " + l.text else l.text }
                                }.joinToString("\n")
                                AureliaWidgetProvider.updateAll(app)
                                pushLyricToNotification(mc, active)
                            }
                        }
                    }
                }
                delay(200)
            }
        }
    }

    private fun pushLyricToNotification(mc: MediaController, lyric: String) {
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
        _lyricsOffsetMs.value = 0L
        _translatedLyrics.value = emptyList()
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
            if (AureliaUiPrefs.autoEnrichEnabled && (MetadataEnricher.isGenericGenre(track.genre) || track.year <= 0)) {
                enrichTrack(track)
            }
        }
    }

    private fun extractAdaptiveAccent(track: Track) {
        viewModelScope.launch(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(getApplication<Application>(), Uri.parse(track.uri))
                val bytes = retriever.embeddedPicture ?: run {
                    _adaptiveAccent.value = Color(0xFF5DA9FF)
                    return@launch
                }
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@launch
                val palette = Palette.from(bmp).generate()
                val dominant = palette.getVibrantColor(
                    palette.getLightVibrantColor(
                        palette.getDominantColor(0xFF5DA9FF.toInt())
                    )
                )
                _adaptiveAccent.value = Color(dominant)
            } catch (_: Throwable) {
                _adaptiveAccent.value = Color(0xFF5DA9FF)
            } finally {
                runCatching { retriever.release() }
            }
        }
    }

    suspend fun extractFullMetadata(track: Track): TrackFileDetails = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        var albumArtist: String? = null
        var composer: String? = null
        var year = track.year
        var genre = track.genre
        var trackNo: String? = null
        var bitrateKbps: Int? = null
        var sampleRateHz: Int? = null
        try {
            retriever.setDataSource(getApplication<Application>(), Uri.parse(track.uri))
            albumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.takeIf { it.isNotBlank() }
            composer = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COMPOSER)?.takeIf { it.isNotBlank() }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)?.toIntOrNull()?.let { if (it > 0) year = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)?.takeIf { it.isNotBlank() }?.let { genre = it }
            trackNo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)?.takeIf { it.isNotBlank() }
            bitrateKbps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()?.div(1000)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                sampleRateHz = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull()
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { retriever.release() }
        }
        val cachedMeta = _enrichedMeta.value[track.id] ?: metadataEnricher.getCachedMeta(track.id)
        if (MetadataEnricher.isGenericGenre(genre) && !cachedMeta?.genre.isNullOrBlank()) {
            genre = cachedMeta!!.genre!!
        }
        if (year <= 0 && (cachedMeta?.releaseYear ?: 0) > 0) {
            year = cachedMeta!!.releaseYear
        }
        val hasEmbedded = lyricsService.hasEmbeddedLyrics(track)
        val savedSrc = lyricsService.getLyricsSource(track.id)
        TrackFileDetails(
            title = track.title,
            artist = track.artist,
            album = track.album,
            albumArtist = albumArtist,
            composer = composer,
            genre = genre,
            year = year,
            trackNumber = trackNo,
            bitrateKbps = bitrateKbps,
            sampleRateHz = sampleRateHz,
            mimeType = track.mimeType,
            sizeBytes = track.sizeBytes,
            durationMs = track.durationMs,
            folder = track.folder,
            playCount = track.playCount,
            lastPlayedAt = track.lastPlayedAt,
            hasEmbeddedLyrics = hasEmbedded,
            lyricsSource = if (_currentTrack.value?.id == track.id) (_lyricsSource.value ?: savedSrc) else savedSrc
        )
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

    suspend fun fetchRelatedArtists(artistName: String): List<RelatedArtistItem> {
        val all = _rawTracks.value
        val libArtists = all.map { it.artist }.toSet()
        val remote = if (_isOnline.value) metadataEnricher.fetchRelatedArtists(artistName, libArtists) else emptyList()
        if (remote.isNotEmpty()) return remote

        // Offline-first fallback: match local library artists sharing genre or featured credits
        val targetTracks = all.filter { it.artist.contains(artistName, ignoreCase = true) }
        val targetGenres = targetTracks.map { it.genre }.filter { !MetadataEnricher.isGenericGenre(it) }.map { it.lowercase() }.toSet()
        val cleanTarget = artistName.trim().lowercase()
        val localRelated = all
            .filter { !it.artist.equals(artistName, true) && !it.artist.lowercase().contains(cleanTarget) }
            .groupBy { it.artist }
            .entries
            .sortedByDescending { (_, list) ->
                val sameGenre = list.count { it.genre.lowercase() in targetGenres }
                sameGenre * 10 + list.size
            }
            .take(8)
            .map { (name, _) -> RelatedArtistItem(name = name, pictureUrl = null, inLibrary = true) }
        return localRelated
    }

    fun enrichTrack(track: Track, force: Boolean = false) {
        viewModelScope.launch {
            val meta = metadataEnricher.enrichTrack(track, force = force) ?: return@launch
            _enrichedMeta.value = _enrichedMeta.value + (track.id to meta)
        }
    }

    fun enrichLibraryMetadata() {
        if (_enrichStatus.value?.startsWith("Syncing") == true) return
        viewModelScope.launch {
            val targets = _rawTracks.value.filter { t ->
                val cached = _enrichedMeta.value[t.id]
                (MetadataEnricher.isGenericGenre(t.genre) && cached?.genre.isNullOrBlank()) ||
                    (t.year <= 0 && (cached?.releaseYear ?: 0) <= 0)
            }.take(120)
            if (targets.isEmpty()) {
                _enrichStatus.value = "All tracks already enriched!"
                delay(2800)
                _enrichStatus.value = null
                return@launch
            }
            var updated = 0
            targets.forEachIndexed { idx, t ->
                _enrichStatus.value = "Syncing ${idx + 1}/${targets.size}…"
                val res = metadataEnricher.enrichTrack(t, force = false)
                if (res != null) {
                    _enrichedMeta.value = _enrichedMeta.value + (t.id to res)
                    updated++
                }
                delay(180)
            }
            _enrichStatus.value = "Enriched $updated tracks from iTunes"
            delay(3500)
            _enrichStatus.value = null
        }
    }

    fun refreshInternetSection(force: Boolean = false) {
        if (_internetLoading.value) return
        viewModelScope.launch {
            _internetLoading.value = true
            runCatching { _trendingSongs.value = internetMusicService.fetchTrendingSongs(force) }
            runCatching { _chartTracks.value = internetMusicService.fetchChartTracks(force) }
            runCatching { _chartPlaylists.value = internetMusicService.fetchChartPlaylists(force) }
            _internetLoading.value = false
        }
    }

    suspend fun fetchOnlinePlaylistTracks(playlistId: String): List<OnlineTrackItem> =
        internetMusicService.fetchPlaylistTracks(playlistId)

    suspend fun fetchExternalArtistProfile(artistName: String): ExternalArtistProfile =
        internetMusicService.fetchExternalArtistProfile(artistName)

    suspend fun fetchSimilarSongs(artist: String, title: String): List<OnlineTrackItem> {
        val all = _rawTracks.value
        val targetTrack = all.firstOrNull { it.title.equals(title, true) && it.artist.equals(artist, true) }
        val targetGenre = targetTrack?.genre?.takeIf { !MetadataEnricher.isGenericGenre(it) }
        val localSimilar = all
            .filterNot { it.title.equals(title, true) && it.artist.equals(artist, true) }
            .filter { t ->
                t.artist.equals(artist, true) ||
                    (targetGenre != null && t.genre.equals(targetGenre, true))
            }
            .sortedByDescending { (if (it.artist.equals(artist, true)) 10 else 0) + it.playCount }
            .take(6)
            .map { t ->
                OnlineTrackItem(
                    id = "local_${t.id}",
                    title = t.title,
                    artist = t.artist,
                    album = t.album,
                    artworkUrl = null,
                    durationSec = (t.durationMs / 1000L).toInt()
                )
            }

        if (!_isOnline.value) return localSimilar
        val onlineSimilar = internetMusicService.fetchSimilarSongs(artist, title)
        return (localSimilar + onlineSimilar)
            .distinctBy { "${it.artist.lowercase()}::${it.title.lowercase()}" }
            .take(12)
    }

    fun findLocalMatch(artist: String, title: String): Track? {
        val normTitle = title.lowercase().substringBefore("(").substringBefore("[").trim()
        val normArtist = artist.lowercase().substringBefore(",").substringBefore("feat").trim()
        return _rawTracks.value.firstOrNull { t ->
            val tt = t.title.lowercase().substringBefore("(").substringBefore("[").trim()
            val ta = t.artist.lowercase()
            tt == normTitle && (normArtist.isBlank() || ta.contains(normArtist) || normArtist.contains(ta.substringBefore(",")))
        }
    }

    fun translateCurrentLyrics(targetLang: String) {
        val track = _currentTrack.value ?: return
        val srcLines = if (_lyricsLines.value.isNotEmpty()) {
            _lyricsLines.value.map { it.text }
        } else {
            _plainLyrics.value?.lines()?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
        }
        if (srcLines.isEmpty() || targetLang == "off") {
            _translatedLyrics.value = emptyList()
            return
        }
        viewModelScope.launch {
            _translatingLyrics.value = true
            val result = internetMusicService.translateLyrics(track.id, srcLines, targetLang)
            _translatedLyrics.value = result
            _translatingLyrics.value = false
        }
    }

    fun clearAllInfoCaches() {
        lyricsService.clearAboutCache()
        metadataEnricher.clearCaches()
        _enrichedMeta.value = emptyMap()
        viewModelScope.launch {
            _enrichStatus.value = "Cleared bio & metadata caches"
            delay(2800)
            _enrichStatus.value = null
        }
    }

    fun adjustLyricsOffset(deltaMs: Long) {
        _lyricsOffsetMs.value = (_lyricsOffsetMs.value + deltaMs).coerceIn(-15_000L, 15_000L)
    }

    fun resetLyricsOffset() { _lyricsOffsetMs.value = 0L }

    suspend fun searchLyricsCandidates(artist: String, title: String): List<LyricsCandidate> =
        lyricsService.searchCandidates(artist, title)

    fun applyManualLyrics(track: Track, raw: String, source: String) {
        viewModelScope.launch {
            val prev = statsDao.get(track.id) ?: TrackStatsEntity(track.id)
            statsDao.upsert(prev.copy(cachedLyrics = raw))
            val parsed = lyricsService.parseLrc(raw)
            if (parsed.isNotEmpty()) {
                _lyricsLines.value = parsed
                _plainLyrics.value = null
            } else {
                _lyricsLines.value = emptyList()
                _plainLyrics.value = raw
            }
            _lyricsSource.value = source
            lyricsService.saveLyricsSource(track.id, source)
        }
    }

    fun loadLyricsFor(track: Track, forceRefresh: Boolean = false) {
        viewModelScope.launch {
            _lyricsLoading.value = true
            _lyricsLines.value = emptyList()
            _plainLyrics.value = null
            _lyricsSource.value = null
            val cached = if (forceRefresh) null else statsDao.get(track.id)?.cachedLyrics
            val detailed = if (!cached.isNullOrBlank()) {
                val savedSrc = lyricsService.getLyricsSource(track.id) ?: "Saved offline"
                com.aurelia.player.media.LyricsResult(
                    raw = cached,
                    source = savedSrc,
                    isSynced = lyricsService.parseLrc(cached).isNotEmpty()
                )
            } else {
                lyricsService.fetchLyricsDetailed(track)?.also {
                    val prev = statsDao.get(track.id) ?: TrackStatsEntity(track.id)
                    statsDao.upsert(prev.copy(cachedLyrics = it.raw))
                    lyricsService.saveLyricsSource(track.id, it.source)
                }
            }

            if (detailed != null && detailed.raw.isNotBlank()) {
                _lyricsSource.value = detailed.source
                val parsed = lyricsService.parseLrc(detailed.raw)
                if (parsed.isNotEmpty()) {
                    _lyricsLines.value = parsed
                    WidgetState.lyricLine = parsed.first().text
                } else {
                    _plainLyrics.value = detailed.raw
                    WidgetState.lyricLine = detailed.raw.lines().firstOrNull { it.isNotBlank() } ?: "♪ Lyrics loaded"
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

    fun applyEqPreset(preset: EqPresetDef) {
        val caps = dspCaps.value
        val cur = eqSettings.value
        val n = cur.bandsMb.size.coerceAtLeast(1)
        val newBands = List(n) { i ->
            val ratio = if (preset.ratios.isEmpty()) 0f else {
                val mapped = (i.toFloat() / maxOf(1, n - 1)) * (preset.ratios.size - 1)
                preset.ratios[mapped.toInt().coerceIn(0, preset.ratios.lastIndex)]
            }
            val scaled = if (ratio >= 0f) (ratio * caps.maxMb).toInt() else (-ratio * caps.minMb).toInt()
            scaled.coerceIn(caps.minMb, caps.maxMb)
        }
        dspController.applyEq(
            cur.copy(
                enabled = true,
                bandsMb = newBands,
                presetName = preset.name,
                bassBoostStrength = preset.bassBoost.coerceIn(0, 1000),
                virtualizerStrength = preset.virtualizer.coerceIn(0, 1000),
                preampMb = preset.preamp.coerceIn(0, 1200)
            )
        )
    }

    fun resetEq() {
        val cur = eqSettings.value
        dspController.applyEq(
            cur.copy(
                bandsMb = List(cur.bandsMb.size) { 0 },
                presetName = "Flat",
                bassBoostStrength = 0,
                virtualizerStrength = 0,
                preampMb = 0
            )
        )
    }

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

    fun enqueueMultiple(tracksToAdd: List<Track>, next: Boolean = false) {
        if (tracksToAdd.isEmpty()) return
        val mc = controller ?: return
        if (mc.mediaItemCount == 0) { playTrack(tracksToAdd.first(), tracksToAdd); return }
        val at = if (next) mc.currentMediaItemIndex + 1 else mc.mediaItemCount
        mc.addMediaItems(at, tracksToAdd.map(::toMediaItem))
        _queue.value = _queue.value.toMutableList().apply { addAll(at.coerceIn(0, size), tracksToAdd) }
    }

    fun addToPlaylist(pl: PlaylistEntity, track: Track) = viewModelScope.launch {
        val ids = pl.trackIdsCsv.split(",").filter { it.isNotBlank() }
        playlistDao.insert(pl.copy(trackIdsCsv = (ids + track.id.toString()).distinct().joinToString(",")))
    }

    fun addMultipleToPlaylist(pl: PlaylistEntity, tracksToAdd: List<Track>) = viewModelScope.launch {
        val ids = pl.trackIdsCsv.split(",").filter { it.isNotBlank() }
        val merged = (ids + tracksToAdd.map { it.id.toString() }).distinct().joinToString(",")
        playlistDao.insert(pl.copy(trackIdsCsv = merged))
    }

    fun removeTrackFromPlaylist(pl: PlaylistEntity, trackId: Long) = viewModelScope.launch {
        val ids = pl.trackIdsCsv.split(",").filter { it.isNotBlank() && it != trackId.toString() }
        playlistDao.insert(pl.copy(trackIdsCsv = ids.joinToString(",")))
    }

    fun updatePlaylist(pl: PlaylistEntity, name: String, description: String) = viewModelScope.launch {
        if (name.isBlank()) return@launch
        playlistDao.insert(pl.copy(name = name.trim(), description = description.trim()))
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

    fun clearAiHistory() {
        _aiMessages.value = listOf(
            AiMessage(
                isUser = false,
                text = "Conversation cleared. Ask me anything about music, your library, mood mixes, or EQ tuning."
            )
        )
    }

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
            val validIds = _rawTracks.value.map { it.id }.toSet()
            val autoDraft = reply.autoCreatePlaylist
            val verifiedIds = autoDraft?.trackIds?.filter { it in validIds }?.distinct().orEmpty()
            val finalText = if (autoDraft != null && verifiedIds.isNotEmpty()) {
                createPlaylist(autoDraft.name, verifiedIds, autoDraft.category, autoDraft.description)
                reply.text + "\n\nSaved playlist \"${autoDraft.name}\" (${verifiedIds.size} tracks) in Library → Playlists."
            } else {
                reply.text
            }
            _aiMessages.value = _aiMessages.value + AiMessage(
                isUser = false,
                text = finalText,
                recommendedIds = reply.recommendedIds,
                suggestedPlaylistName = autoDraft?.name ?: reply.suggestedPlaylistName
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
                val validIds = _rawTracks.value.map { it.id }.toSet()
                val drafts = res.getOrThrow().mapNotNull { d ->
                    val realIds = d.trackIds.filter { it in validIds }.distinct()
                    if (realIds.isEmpty()) null else d.copy(trackIds = realIds)
                }
                if (drafts.isEmpty()) {
                    _aiMessages.value = _aiMessages.value + AiMessage(
                        isUser = false,
                        text = "Gemini didn't match valid local track IDs this time. Please tap Auto-Organize again."
                    )
                } else {
                    drafts.forEach { createPlaylist(it.name, it.trackIds, it.category, it.description) }
                    val summary = drafts.joinToString("\n") { "• ${it.name} (${it.trackIds.size} tracks)" }
                    _aiMessages.value = _aiMessages.value + AiMessage(
                        isUser = false,
                        text = "Created ${drafts.size} smart playlists. Open Library → Playlists to explore them:\n$summary"
                    )
                }
            } else {
                val localDrafts = geminiService.buildLocalSmartPlaylists(_rawTracks.value)
                if (localDrafts.isNotEmpty()) {
                    localDrafts.forEach { createPlaylist(it.name, it.trackIds, it.category, it.description) }
                    val summary = localDrafts.joinToString("\n") { "• ${it.name} (${it.trackIds.size} tracks)" }
                    _aiMessages.value = _aiMessages.value + AiMessage(
                        isUser = false,
                        text = "Gemini is temporarily busy, so I organized your library locally into ${localDrafts.size} playlists:\n$summary"
                    )
                } else {
                    _aiMessages.value = _aiMessages.value + AiMessage(
                        isUser = false,
                        text = "Could not organize: ${res.exceptionOrNull()?.message}"
                    )
                }
            }
            _aiThinking.value = false
        }
    }

    // --- v3.7.0 Native In-App yt-dlp Downloads, Listening Stats, Backup & Notifications ---
    val downloadTasks: StateFlow<List<DownloadTask>> = ytDlpDownloadManager.tasks
    val ytDlpEngineStatus: StateFlow<String> = ytDlpDownloadManager.engineStatus
    val ytDlpUpdating: StateFlow<Boolean> = ytDlpDownloadManager.updatingEngine
    val ytDlpVersion: StateFlow<String> = ytDlpDownloadManager.ytDlpVersion
    val listeningStats: StateFlow<ListeningStatsSummary> = listeningStatsTracker.summary

    fun downloadSongInApp(artist: String, title: String, directUrl: String? = null) {
        ytDlpDownloadManager.enqueueSong(artist, title, directUrl) {
            scanLibrary()
        }
    }

    fun downloadUrlInApp(url: String) {
        ytDlpDownloadManager.enqueueUrl(url) {
            scanLibrary()
        }
    }

    fun cancelDownload(taskId: String) = ytDlpDownloadManager.cancelTask(taskId)
    fun retryDownload(taskId: String) = ytDlpDownloadManager.retryTask(taskId) { scanLibrary() }
    fun clearFinishedDownloads() = ytDlpDownloadManager.clearFinished()

    fun updateYtDlpEngine(nightly: Boolean = true) {
        viewModelScope.launch {
            ytDlpDownloadManager.updateYtDlp(nightly)
        }
    }

    suspend fun createBackup(uri: Uri): Result<String> = backupRestoreManager.createBackup(uri)
    suspend fun restoreBackup(uri: Uri): Result<String> = backupRestoreManager.restoreBackup(uri)
}
