package com.aurelia.player.ui

import kotlinx.coroutines.flow.first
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
    private val internetMusicService: InternetMusicService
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
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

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
        startEqRules()
        saveForOffline()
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
        connectMediaSession()
        observeDownloads()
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
            _repeatMode.value = mc.repeatMode
            _shuffleEnabled.value = mc.shuffleModeEnabled
            _isPlaying.value = mc.isPlaying
            restoreNowPlaying()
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

    /** Picks up whatever the playback service is already holding. */
    private fun restoreNowPlaying() {
        val mc = controller ?: return
        if (_currentTrack.value != null || mc.mediaItemCount == 0) return
        val byId = _rawTracks.value.associateBy { it.id }
        _queue.value = (0 until mc.mediaItemCount).mapNotNull { byId[mc.getMediaItemAt(it).mediaId.toLongOrNull()] }
        val track = byId[mc.currentMediaItem?.mediaId?.toLongOrNull()] ?: return
        _positionMs.value = mc.currentPosition
        _durationMs.value = track.durationMs
        selectCurrentTrack(track)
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
                        com.aurelia.player.widget.WidgetState.offsetMs = _lyricsOffsetMs.value
                    }
                }
                delay(200)
            }
        }
    }

    private fun pushLyricToNotification(mc: MediaController, lyric: String) {
        WidgetState.lyricLine = lyric
    }

    val downloadTasks = com.aurelia.player.media.YtDlpDownloadManager.tasks

    /** Rescans after each download, then fetches art/metadata and lyrics for the new song. */
    private fun observeDownloads() {
        com.aurelia.player.media.YtDlpDownloadManager.warmUp(getApplication())
        viewModelScope.launch {
            com.aurelia.player.media.YtDlpDownloadManager.completed.collect { id ->
                _rawTracks.value = applyEdits(scanner.scanTracks())
                absorbPending()
                val track = _rawTracks.value.firstOrNull { it.id == id } ?: return@collect
                enrichTrack(track)
                launch {
                    runCatching {
                        lyricsService.fetchLyricsDetailed(track)?.let {
                            val prev = statsDao.get(track.id) ?: TrackStatsEntity(track.id)
                            statsDao.upsert(prev.copy(cachedLyrics = it.raw))
                            lyricsService.saveLyricsSource(track.id, it.source)
                        }
                    }
                }
            }
        }
    }

    private var enrichJob: kotlinx.coroutines.Job? = null

    private fun pendingPrefs() = getApplication<Application>().getSharedPreferences("aurelia_pending", 0)

    fun pendingSongs(playlist: String): List<com.aurelia.player.media.OnlineTrackItem> =
        com.aurelia.player.media.MixCodec.decode(pendingPrefs().getString(playlist, "[]").orEmpty())
            .firstOrNull()?.tracks.orEmpty()

    private fun savePending(playlist: String, songs: List<com.aurelia.player.media.OnlineTrackItem>) {
        val mix = if (songs.isEmpty()) emptyList() else listOf(com.aurelia.player.media.OnlineMix(playlist, songs))
        pendingPrefs().edit().putString(playlist, com.aurelia.player.media.MixCodec.encode(mix)).apply()
    }

    /** Moves songs that have since been downloaded into their playlists. */
    private fun absorbPending() = viewModelScope.launch {
        val names = pendingPrefs().all.keys
        if (names.isEmpty()) return@launch
        val lists = playlistDao.observeAll().first()
        names.toList().forEach { name ->
            val waiting = pendingSongs(name)
            val found = waiting.mapNotNull { song -> findLocalMatch(song.artist, song.title)?.let { song to it } }
            val list = lists.firstOrNull { it.name == name } ?: return@forEach
            if (found.isEmpty()) return@forEach
            val ids = list.trackIdsCsv.split(",").mapNotNull { it.toLongOrNull() }
            addMultipleToPlaylist(list, found.map { it.second }.filter { it.id !in ids })
            savePending(name, waiting - found.map { it.first }.toSet())
        }
    }

    private fun applyEdits(list: List<Track>): List<Track> {
        val edits = getApplication<Application>().getSharedPreferences("aurelia_tag_edits", 0)
        return list.map { t ->
            val o = edits.getString(t.id.toString(), null)?.let { runCatching { org.json.JSONObject(it) }.getOrNull() }
                ?: return@map t
            t.copy(title = o.getString("title"), artist = o.getString("artist"), album = o.getString("album"),
                genre = o.getString("genre"), year = o.getString("year").toIntOrNull() ?: t.year)
        }
    }

    fun saveTagEdit(id: Long, title: String, artist: String, album: String, genre: String, year: String) {
        val edit = org.json.JSONObject().put("title", title.trim()).put("artist", artist.trim())
            .put("album", album.trim()).put("genre", genre.trim()).put("year", year)
        getApplication<Application>().getSharedPreferences("aurelia_tag_edits", 0).edit()
            .putString(id.toString(), edit.toString()).apply()
        _enrichedMeta.value = _enrichedMeta.value - id
        _rawTracks.value = applyEdits(_rawTracks.value)
        _currentTrack.value = _currentTrack.value?.let { applyEdits(listOf(it)).first() }
    }

    /** Daily, weekly or monthly copies in Download/Aurelia/Backups, keeping only the newest few. */
    fun autoBackupIfDue() {
        val app = getApplication<Application>()
        val p = app.getSharedPreferences("aurelia_backup", 0)
        val days = p.getInt("days", 0)
        if (days == 0 || android.os.Build.VERSION.SDK_INT < 29 || _rawTracks.value.isEmpty()) return
        if (System.currentTimeMillis() - p.getLong("last", 0) < days * 86_400_000L) return
        viewModelScope.launch {
            val json = backupJson()
            val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val files = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI
                    val values = android.content.ContentValues().apply {
                        put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "aurelia-auto-${System.currentTimeMillis()}.json")
                        put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/json")
                        put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download/Aurelia/Backups")
                    }
                    val uri = app.contentResolver.insert(files, values)!!
                    app.contentResolver.openOutputStream(uri)!!.use { it.write(json.toByteArray()) }
                    val old = mutableListOf<Long>()
                    app.contentResolver.query(files, arrayOf("_id"), "_display_name LIKE 'aurelia-auto-%'", null,
                        "_display_name DESC")?.use { c -> while (c.moveToNext()) old.add(c.getLong(0)) }
                    old.drop(p.getInt("keep", 5)).forEach {
                        app.contentResolver.delete(android.content.ContentUris.withAppendedId(files, it), null, null)
                    }
                }.isSuccess
            }
            if (saved) p.edit().putLong("last", System.currentTimeMillis()).apply()
            AureliaToast.show(if (saved) "Automatic backup saved" else "Automatic backup failed; will retry")
        }
    }

    fun scanLibrary() {
        viewModelScope.launch {
            _rawTracks.value = applyEdits(scanner.scanTracks())
            restoreNowPlaying()
            announceNewSongs()
            autoBackupIfDue()
            absorbPending()
            com.aurelia.player.media.AureliaNotifier.schedule(getApplication())
            if (enrichJob?.isActive != true && AureliaUiPrefs.autoEnrichEnabled && _isOnline.value) enrichJob = viewModelScope.launch {
                val todo = _rawTracks.value.filter { it.id !in _enrichedMeta.value }
                val found = _enrichedMeta.value.toMutableMap()
                var fresh = 0
                todo.forEachIndexed { index, t ->
                    metadataEnricher.enrichTrack(t)?.let { found[t.id] = it; fresh++ }
                    if (fresh >= 20 || (fresh > 0 && index == todo.lastIndex)) {
                        _enrichedMeta.value = _enrichedMeta.value + found
                        fresh = 0
                    }
                    delay(350)
                }
            }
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

    fun playTrack(track: Track, list: List<Track> = tracks.value, replace: Boolean = false) {
        val activeList = if (list.isEmpty()) listOf(track) else list
        val running = controller
        // While music is playing, a single song plays now and the queue carries on after it.
        // Only Play and Shuffle buttons start a new queue.
        if (!replace && running != null && running.isPlaying && running.mediaItemCount > 1 &&
            running.mediaItemCount == _queue.value.size) {
            val queued = _queue.value
            val existing = queued.indexOfFirst { it.id == track.id }
            val sameList = queued.map { it.id }.toSet() == activeList.map { it.id }.toSet()
            if (sameList && existing >= 0) {
                running.seekTo(existing, 0L)
            } else {
                val at = (running.currentMediaItemIndex + 1).coerceIn(0, queued.size)
                running.addMediaItem(at, toMediaItem(track))
                _queue.value = queued.toMutableList().apply { add(at, track) }
                running.seekTo(at, 0L)
            }
            running.play()
            selectCurrentTrack(track)
            return
        }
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
        com.aurelia.player.widget.WidgetState.trackId = track.id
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

    /** Every sleep button opens the timer sheet. */
    fun cycleSleepTimer() { sleepSheetRequest = true }

    fun cancelSleepTimer() {
        sleepJob?.cancel()
        controller?.volume = 1f
        _sleepMinutes.value = 0
    }

    fun startSleepTimer(minutes: Int, finishSong: Boolean, fade: Boolean) {
        cancelSleepTimer()
        _sleepMinutes.value = minutes
        sleepJob = viewModelScope.launch {
            val end = android.os.SystemClock.elapsedRealtime() + minutes * 60_000L
            while (android.os.SystemClock.elapsedRealtime() < end - 10_000) {
                _sleepMinutes.value = ((end - android.os.SystemClock.elapsedRealtime() + 59_999) / 60_000).toInt()
                delay(1000)
            }
            if (finishSong) {
                val playing = controller?.currentMediaItem?.mediaId
                while (controller?.isPlaying == true && controller?.currentMediaItem?.mediaId == playing &&
                    (controller?.duration ?: 0L) - (controller?.currentPosition ?: 0L) > 10_000) delay(500)
            }
            val volume = controller?.volume ?: 1f
            for (step in 9 downTo 0) {
                if (fade) controller?.volume = volume * step / 10f
                delay(1000)
            }
            controller?.pause()
            controller?.volume = volume
            _sleepMinutes.value = 0
        }
    }

    private val _mixes = MutableStateFlow<List<com.aurelia.player.media.OnlineMix>>(emptyList())
    val mixes: StateFlow<List<com.aurelia.player.media.OnlineMix>> = _mixes
    private var mixJob: kotlinx.coroutines.Job? = null

    /** Recommendation playlists from your most played genres, saved for the day. */
    fun loadMixes() {
        if (mixJob?.isActive == true || _rawTracks.value.isEmpty()) return
        val prefs = getApplication<Application>().getSharedPreferences("aurelia_mixes", 0)
        val gson = com.aurelia.player.media.MixCodec
        if (_mixes.value.isEmpty()) _mixes.value = gson.decode(prefs.getString("mixes", "[]").orEmpty())
        val today = System.currentTimeMillis() / 86_400_000L
        if (!_isOnline.value || (prefs.getLong("day", 0) == today && _mixes.value.isNotEmpty())) return
        mixJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val app = getApplication<Application>()
            val store = com.aurelia.player.media.ArtStore
            val library = allTracks.value
            fun score(list: List<Track>) = list.sumOf { it.playCount + (if (it.isFavorite) 3 else 0) } * 10 + list.size
            val built = library.filter { it.genre.isNotBlank() && !it.genre.equals("Unknown", true) }
                .groupBy { it.genre }.entries.sortedByDescending { score(it.value) }.take(4)
                .mapNotNull { (genre, songs) ->
                    val mine = songs.groupBy { it.artist }.entries.sortedByDescending { score(it.value) }.take(3).map { it.key }
                    val others = mine.take(2).flatMap { store.relatedArtists(app, it, true).take(3) }
                    val picks = (mine + others).distinct().flatMap { store.topTracks(it) }
                        .filter { findLocalMatch(it.artist, it.title) == null }.distinctBy { it.id }.shuffled().take(25)
                    if (picks.isEmpty()) null else com.aurelia.player.media.OnlineMix("Recommended $genre", picks)
                }
            if (built.isNotEmpty()) {
                _mixes.value = built
                prefs.edit().putString("mixes", gson.encode(built)).putLong("day", today).apply()
            }
        }
    }

    fun showRecentlyAdded() { _sortOrder.value = SortOrder.RECENT }

    fun playAfternoonMix() {
        val list = allTracks.value.sortedByDescending { it.playCount + if (it.isFavorite) 3 else 0 }.take(60).shuffled().take(30)
        if (list.isNotEmpty()) playTrack(list.first(), list, replace = true)
    }

    private fun announceNewSongs() {
        val app = getApplication<Application>()
        val prefs = app.getSharedPreferences("aurelia_mixes", 0)
        val known = prefs.getStringSet("known", null)
        val now = _rawTracks.value.map { it.id.toString() }.toSet()
        if (now.isEmpty()) return
        val added = if (known == null) 0 else (now - known).size
        if (added > 0) com.aurelia.player.media.AureliaNotifier.post(app, 63, "New songs added", "$added new in your library", "added")
        prefs.edit().putStringSet("known", now).apply()
    }

    suspend fun about(query: String): String = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val artist = query.removeSuffix(" album").removeSuffix(" musician").substringAfter(" | ")
        val afro = _rawTracks.value.any { it.artist.equals(artist, true) && it.genre.contains("Afro", true) }
        com.aurelia.player.media.BioStore.about(getApplication(), query, afro)
    }

    private val backupPrefs = listOf("aurelia_ui_prefs_v33", "aurelia_downloads", "aurelia_smart_rules",
        "aurelia_translate_v1", "aurelia_countries", "aurelia_tag_edits", "aurelia_backup", "aurelia_pending", "aurelia_lock", "aurelia_about_v3", "aurelia_theme")

    /** Songs are stored by artist and title so a backup also restores on another phone. */
    private fun songKey(t: Track) = "${t.artist}\u0001${t.title}".lowercase()

    suspend fun backupJson(): String = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val app = getApplication<Application>()
        val byId = _rawTracks.value.associateBy { it.id }
        val stats = org.json.JSONArray()
        statsDao.observeAll().first().forEach { s ->
            val t = byId[s.trackId] ?: return@forEach
            stats.put(org.json.JSONObject().put("song", songKey(t)).put("fav", s.isFavorite)
                .put("plays", s.playCount).put("last", s.lastPlayedAt).put("lyrics", s.cachedLyrics ?: ""))
        }
        val lists = org.json.JSONArray()
        playlists.value.forEach { p ->
            val songs = p.trackIdsCsv.split(",").mapNotNull { it.toLongOrNull() }.mapNotNull { byId[it] }.map { songKey(it) }
            lists.put(org.json.JSONObject().put("name", p.name).put("desc", p.description)
                .put("category", p.category).put("songs", org.json.JSONArray(songs)))
        }
        val log = org.json.JSONArray()
        com.aurelia.player.media.PlayLog.read(app).forEach { play ->
            byId[play.trackId]?.let { log.put(org.json.JSONArray().put(play.at).put(songKey(it)).put(play.ms)) }
        }
        val prefs = org.json.JSONObject()
        backupPrefs.forEach { name ->
            val values = org.json.JSONObject()
            app.getSharedPreferences(name, 0).all.forEach { (key, value) ->
                // A picked folder only means something on the phone that granted it.
                val type = when (value) {
                    is Boolean -> "b"; is Int -> "i"; is Long -> "l"; is Float -> "f"; is String -> "s"; else -> null
                }
                if (type != null && key != "folder") values.put(key, org.json.JSONArray().put(type).put(value))
            }
            prefs.put(name, values)
        }
        org.json.JSONObject().put("aurelia", 1).put("stats", stats).put("playlists", lists)
            .put("log", log).put("prefs", prefs).toString()
    }

    suspend fun restoreBackup(raw: String): String {
        val app = getApplication<Application>()
        val root = org.json.JSONObject(raw)
        require(root.has("aurelia"))
        val bySong = _rawTracks.value.associateBy { songKey(it) }
        var matched = 0
        val stats = root.getJSONArray("stats")
        for (i in 0 until stats.length()) {
            val o = stats.getJSONObject(i)
            val t = bySong[o.getString("song")] ?: continue
            val prev = statsDao.get(t.id) ?: TrackStatsEntity(t.id)
            val lyrics = o.optString("lyrics")
            var next = prev.copy(isFavorite = prev.isFavorite || o.getBoolean("fav"),
                playCount = maxOf(prev.playCount, o.getInt("plays")),
                lastPlayedAt = maxOf(prev.lastPlayedAt, o.getLong("last")))
            if (prev.cachedLyrics.isNullOrBlank() && lyrics.isNotBlank()) next = next.copy(cachedLyrics = lyrics)
            statsDao.upsert(next)
            matched++
        }
        val existing = playlists.value.map { it.name }.toSet()
        val lists = root.getJSONArray("playlists")
        var added = 0
        for (i in 0 until lists.length()) {
            val o = lists.getJSONObject(i)
            if (o.getString("name") in existing) continue
            val songs = o.getJSONArray("songs")
            val ids = (0 until songs.length()).mapNotNull { bySong[songs.getString(it)]?.id }
            playlistDao.insert(PlaylistEntity(name = o.getString("name"), description = o.optString("desc"),
                category = o.optString("category", "user"), trackIdsCsv = ids.joinToString(",")))
            added++
        }
        val known = com.aurelia.player.media.PlayLog.read(app).map { it.at }.toSet()
        val log = root.getJSONArray("log")
        for (i in 0 until log.length()) {
            val a = log.getJSONArray(i)
            val t = bySong[a.getString(1)] ?: continue
            if (a.getLong(0) !in known) com.aurelia.player.media.PlayLog.add(app,
                com.aurelia.player.media.Play(a.getLong(0), t.id, a.getLong(2)))
        }
        val prefs = root.getJSONObject("prefs")
        backupPrefs.forEach { name ->
            val values = prefs.optJSONObject(name) ?: return@forEach
            val editor = app.getSharedPreferences(name, 0).edit()
            values.keys().forEach { key ->
                val pair = values.getJSONArray(key)
                when (pair.getString(0)) {
                    "b" -> editor.putBoolean(key, pair.getBoolean(1))
                    "i" -> editor.putInt(key, pair.getInt(1))
                    "l" -> editor.putLong(key, pair.getLong(1))
                    "f" -> editor.putFloat(key, pair.getDouble(1).toFloat())
                    else -> editor.putString(key, pair.getString(1))
                }
            }
            editor.apply()
        }
        AureliaUiPrefs.reload(app)
        com.aurelia.player.media.Countries.load(app)
        return "Restored $matched songs and $added playlists"
    }

    suspend fun cachedLyrics(): Map<Long, String> = statsDao.observeAll().first()
        .mapNotNull { s -> s.cachedLyrics?.takeIf { it.isNotBlank() }?.let { s.trackId to it } }.toMap()

    /** Only real related artists; saved ones are used offline. */
    suspend fun fetchRelatedArtists(artistName: String): List<RelatedArtistItem> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val app = getApplication<Application>()
            val names = com.aurelia.player.media.ArtStore.relatedArtists(app, artistName, _isOnline.value)
            val mine = _rawTracks.value.map { it.artist.lowercase() }.toSet()
            viewModelScope.launch {
                if (_isOnline.value) names.forEach { runCatching { about("$it musician") } }
                com.aurelia.player.media.ArtStore.relatedAlbums(app, artistName, _isOnline.value)
            }
            names.map { n ->
                val photo = com.aurelia.player.media.ArtStore.artistFile(app, n).takeIf { it.exists() }?.absolutePath
                RelatedArtistItem(name = n, pictureUrl = photo, inLibrary = n.lowercase() in mine)
            }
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
        internetMusicService.fetchExternalArtistProfile(artistName).let {
            if (_isOnline.value) it else it.copy(topSongs = emptyList())
        }

    /** Same artist and same genre from the library, then the artist's radio from the internet. */
    suspend fun fetchSimilarSongs(artist: String, title: String): List<OnlineTrackItem> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.aurelia.player.media.ArtStore.sameGenre(getApplication(), artist, title,
                _rawTracks.value.firstOrNull { it.title == title && it.artist == artist }?.genre
                    ?.takeUnless { com.aurelia.player.media.MetadataEnricher.isGenericGenre(it) }.orEmpty(),
                _isOnline.value)
                .filter { !it.title.equals(title, true) && findLocalMatch(it.artist, it.title) == null }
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

    private var translationJob: kotlinx.coroutines.Job? = null
    private var translateToken: Long = 0L

    fun translateCurrentLyrics(targetLang: String) {
        val track = _currentTrack.value ?: return
        val prefs = getApplication<Application>().getSharedPreferences("aurelia_translate_v1", 0)
        // Only change the persisted on/off toggle on an explicit switch (never when lyrics are still loading).
        if (targetLang == "off") {
            prefs.edit().putBoolean("on", false).apply()
            com.aurelia.player.widget.WidgetState.translatedLine = ""
            runCatching { com.aurelia.player.widget.AureliaWidgetProvider.updateAll(getApplication()) }
            translationJob?.cancel()
            translateToken++
            _translatedLyrics.value = emptyList()
            _translatingLyrics.value = false
            return
        }
        prefs.edit().putBoolean("on", true).putString("lang", targetLang).apply()
        val srcLines = if (_lyricsLines.value.isNotEmpty()) {
            _lyricsLines.value.map { it.text }
        } else {
            _plainLyrics.value?.lines()?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
        }
        // Avoid cancelling an already-running translation for the same track & language when lyrics haven't changed.
        if (translationJob?.isActive == true && _translatingLyrics.value && srcLines.isNotEmpty() && _translatedLyrics.value.isEmpty()) {
            return
        }
        translationJob?.cancel()
        val token = ++translateToken
        _translatedLyrics.value = emptyList()
        if (srcLines.isEmpty()) {
            _translatingLyrics.value = true
            return
        }
        translationJob = viewModelScope.launch {
            _translatingLyrics.value = true
            var result = internetMusicService.translateLyrics(track.id, srcLines, targetLang)
            if (result.isEmpty() && token == translateToken) {
                kotlinx.coroutines.delay(900)
                result = internetMusicService.translateLyrics(track.id, srcLines, targetLang)
            }
            if (token == translateToken && _currentTrack.value?.id == track.id) {
                if (result.isNotEmpty()) _translatedLyrics.value = result
                _translatingLyrics.value = false
                val curLine = com.aurelia.player.widget.WidgetState.lyricLine.trim()
                val idx = srcLines.indexOfFirst { it.trim().equals(curLine, ignoreCase = true) }
                com.aurelia.player.widget.WidgetState.translatedLine =
                    if (idx in result.indices) result[idx] else result.firstOrNull { it.isNotBlank() }.orEmpty()
                runCatching { com.aurelia.player.widget.AureliaWidgetProvider.updateAll(getApplication()) }
            }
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
            val tr = getApplication<Application>().getSharedPreferences("aurelia_translate_v1", 0)
            if (tr.getBoolean("on", false)) translateCurrentLyrics(AureliaUiPrefs.lyricsTranslateLang)
        }
    }

    fun togglePlayPause() { controller?.let { if (it.isPlaying) it.pause() else it.play() } }
    fun next() { controller?.let { it.seekToNextMediaItem(); it.prepare(); it.play() } }
    fun previous() { controller?.let { it.seekToPreviousMediaItem(); it.prepare(); it.play() } }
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
        AureliaToast.show("Removed from queue")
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

    private fun markNext(item: androidx.media3.common.MediaItem, stamp: Long) = item.buildUpon().setMediaMetadata(
        item.mediaMetadata.buildUpon().setExtras(android.os.Bundle().apply { putLong("playNext", stamp) }).build()
    ).build()

    fun enqueue(track: Track, next: Boolean) {
        val mc = controller ?: return
        if (mc.mediaItemCount == 0) { playTrack(track, listOf(track)); return }
        val at = if (next) mc.currentMediaItemIndex + 1 else mc.mediaItemCount
        mc.addMediaItem(at, if (next) markNext(toMediaItem(track), System.currentTimeMillis()) else toMediaItem(track))
        _queue.value = _queue.value.toMutableList().apply { add(at.coerceIn(0, size), track) }
        AureliaToast.show(if (next) "Playing next: ${track.title}" else "Added to queue")
    }

    fun enqueueMultiple(tracksToAdd: List<Track>, next: Boolean = false) {
        if (tracksToAdd.isEmpty()) return
        val mc = controller ?: return
        AureliaToast.show(if (next) "Playing ${tracksToAdd.size} songs next" else "Added ${tracksToAdd.size} songs to queue")
        if (mc.mediaItemCount == 0) { playTrack(tracksToAdd.first(), tracksToAdd); return }
        val at = if (next) mc.currentMediaItemIndex + 1 else mc.mediaItemCount
        val stamp = System.currentTimeMillis()
        mc.addMediaItems(at, tracksToAdd.map { if (next) markNext(toMediaItem(it), stamp) else toMediaItem(it) })
        _queue.value = _queue.value.toMutableList().apply { addAll(at.coerceIn(0, size), tracksToAdd) }
    }

    fun addToPlaylist(pl: PlaylistEntity, track: Track) = viewModelScope.launch {
        AureliaToast.show("Added to ${pl.name}")
        val ids = pl.trackIdsCsv.split(",").filter { it.isNotBlank() }
        playlistDao.insert(pl.copy(trackIdsCsv = (ids + track.id.toString()).distinct().joinToString(",")))
    }

    /** Adds the 50 newest songs to the playlist that already holds most of that artist, else that genre. */
    private fun fileNewSongs(): String {
        val byId = _rawTracks.value.associateBy { it.id }
        val lists = playlists.value.map { p -> p to p.trackIdsCsv.split(",").mapNotNull { byId[it.toLongOrNull()] } }
        val used = lists.flatMap { it.second }.map { it.id }.toSet()
        val picks = _rawTracks.value.sortedByDescending { it.dateAdded }.take(50).filter { it.id !in used }.mapNotNull { t ->
            fun best(match: (Track) -> Boolean) = lists.map { it.first to it.second.count(match) }
                .filter { it.second > 0 }.maxByOrNull { it.second }?.first
            val target = best { it.artist.equals(t.artist, true) }
                ?: if (MetadataEnricher.isGenericGenre(t.genre)) null else best { it.genre.equals(t.genre, true) }
            target?.let { it to t }
        }.groupBy({ it.first }, { it.second })
        picks.forEach { (list, songs) -> addMultipleToPlaylist(list, songs) }
        return if (picks.isEmpty()) "No new songs matched your existing playlists."
        else picks.entries.joinToString("\n", "Updated:\n") { "• ${it.key.name}: +${it.value.size}" }
    }

    /** Copies another playlist into this one, skipping repeats of the same song; the source is kept. */
    fun mergePlaylists(target: PlaylistEntity, source: PlaylistEntity) {
        val byId = _rawTracks.value.associateBy { it.id }
        fun songs(p: PlaylistEntity) = p.trackIdsCsv.split(",").mapNotNull { byId[it.toLongOrNull()] }
        val seen = songs(target).map { songKey(it) }.toMutableSet()
        addMultipleToPlaylist(target, songs(source).filter { seen.add(songKey(it)) })
    }

    fun addMultipleToPlaylist(pl: PlaylistEntity, tracksToAdd: List<Track>) = viewModelScope.launch {
        AureliaToast.show("Added ${tracksToAdd.size} songs to ${pl.name}")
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
        AureliaToast.show("Playlist updated")
        playlistDao.insert(pl.copy(name = name.trim(), description = description.trim()))
    }

    fun createPlaylist(name: String, ids: List<Long> = emptyList(), category: String = "user", desc: String = "") {
        if (name.isBlank()) return
        playlists.value.firstOrNull { it.name.equals(name.trim(), true) }?.let { existing ->
            val have = existing.trackIdsCsv.split(",").toSet()
            val byId = _rawTracks.value.associateBy { it.id }
            addMultipleToPlaylist(existing, ids.distinct().filter { it.toString() !in have }.mapNotNull { byId[it] })
            return
        }
        AureliaToast.show("Playlist \"${name.trim()}\" saved (${ids.size} songs)")
        viewModelScope.launch {
            playlistDao.insert(
                PlaylistEntity(name = name.trim(), description = desc, category = category, trackIdsCsv = ids.joinToString(","))
            )
        }
    }

    fun deletePlaylist(pl: PlaylistEntity) = viewModelScope.launch {
        playlistDao.delete(pl)
        AureliaToast.show("Deleted ${pl.name}")
    }

    fun clearAiHistory() {
        _aiMessages.value = listOf(
            AiMessage(
                isUser = false,
                text = "Conversation cleared. Ask me anything about music, your library, mood mixes, or EQ tuning."
            )
        )
    }

    private fun runAiAction(action: org.json.JSONObject) {
        val query = action.optString("query").trim()
        val found = if (query.isEmpty()) emptyList() else allTracks.value.filter {
            "${it.title} ${it.artist} ${it.album} ${it.genre}".contains(query, true)
        }.ifEmpty { allTracks.value.filter { query.contains(it.title, true) || query.contains(it.artist, true) } }
        when (action.optString("type")) {
            "play" -> if (found.isNotEmpty()) playTrack(found.first(), found, replace = true)
            "shuffle" -> found.ifEmpty { allTracks.value }.shuffled().let { if (it.isNotEmpty()) playTrack(it.first(), it, replace = true) }
            "queue" -> enqueueMultiple(found, false)
            "pause" -> controller?.pause()
            "resume" -> controller?.play()
            "next" -> next()
            "sleep" -> startSleepTimer(action.optInt("minutes", 30).coerceIn(1, 240), false, true)
            "favorite" -> found.filter { !it.isFavorite }.take(50).forEach { toggleFavorite(it) }
            "download" -> com.aurelia.player.media.YtDlpDownloadManager.downloadSong(getApplication(), "", query)
        }
    }

    fun askAi(question: String) {
        if (question.isBlank() || _aiThinking.value) return
        _aiMessages.value = _aiMessages.value + AiMessage(isUser = true, text = question.trim())
        // Filing new songs into existing playlists is done on the phone, so it works when Gemini is busy.
        if (question.contains("update", true) && question.contains("playlist", true) && question.contains("new", true)) {
            _aiMessages.value = _aiMessages.value + AiMessage(isUser = false, text = fileNewSongs())
            return
        }
        _aiThinking.value = true
        viewModelScope.launch {
            val reply = geminiService.ask(
                apiKey = geminiApiKey.value,
                model = geminiModel.value,
                question = question + "\n\n(App rules: if a number of songs is asked, give that many. For charts or greatest-of-all-time lists, " +
                    "put every song of the list in onlineSongs, including ones in the library; the app matches them. " +
                    "Existing playlists: " + playlists.value.joinToString("; ") { it.name } +
                    ". To update one, use its exact name in createPlaylist and do not invent a new one.)",
                tracks = _rawTracks.value,
                currentTrack = _currentTrack.value
            )
            val validIds = _rawTracks.value.map { it.id }.toSet()
            val autoDraft = reply.autoCreatePlaylist
            val owned = if (autoDraft == null) emptyList() else reply.onlineSongs.mapNotNull { findLocalMatch(it.artist, it.title)?.id }
            val verifiedIds = (autoDraft?.trackIds?.filter { it in validIds }.orEmpty() + owned).distinct()
            reply.actions.forEach { runAiAction(it) }
            val outside = reply.onlineSongs.filter { findLocalMatch(it.artist, it.title) == null }
            if (outside.isNotEmpty()) aiOnlineMix = com.aurelia.player.media.OnlineMix(
                autoDraft?.name ?: "AI DJ picks to download", outside)
            val finalText = if (autoDraft != null && (verifiedIds.isNotEmpty() || outside.isNotEmpty())) {
                savePending(autoDraft.name, outside)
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
}
