package com.aurelia.player.media

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class DownloadStatus { QUEUED, DOWNLOADING, CONVERTING, PAUSED, DONE, FAILED }

enum class AudioFormat(val label: String) {
    ORIGINAL("Original"), M4A("M4A"), OPUS("Opus"), FLAC("FLAC"), MP3("MP3 320k")
}

data class DownloadTask(
    val id: String,
    val label: String,
    val url: String,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val percent: Float = 0f,
    val speed: String = "",
    val etaSeconds: Long = 0,
    val log: String = ""
)

class DownloadPrefs(context: Context) {
    private val p = context.getSharedPreferences("aurelia_downloads", Context.MODE_PRIVATE)
    var format: AudioFormat
        get() = runCatching { AudioFormat.valueOf(p.getString("format", "ORIGINAL")!!) }.getOrDefault(AudioFormat.ORIGINAL)
        set(v) { p.edit().putString("format", v.name).apply() }
    var metadata: Boolean
        get() = p.getBoolean("metadata", true)
        set(v) { p.edit().putBoolean("metadata", v).apply() }
    var thumbnail: Boolean
        get() = p.getBoolean("thumbnail", true)
        set(v) { p.edit().putBoolean("thumbnail", v).apply() }
    var useArchive: Boolean
        get() = p.getBoolean("archive", true)
        set(v) { p.edit().putBoolean("archive", v).apply() }
    var external: Boolean
        get() = p.getBoolean("external", false)
        set(v) { p.edit().putBoolean("external", v).apply() }
    var extraArgs: String
        get() = p.getString("args", "").orEmpty()
        set(v) { p.edit().putString("args", v).apply() }
    var folderUri: String?
        get() = p.getString("folder", null)
        set(v) { p.edit().putString("folder", v).apply() }
}

object YtDlpDownloadManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initLock = Mutex()
    @Volatile private var ready = false
    private val slots = Semaphore(2)
    private val jobs = ConcurrentHashMap<String, Job>()

    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = _tasks

    /** MediaStore ids (or -1) of newly saved songs. */
    private val _completed = MutableSharedFlow<Long>(extraBufferCapacity = 64)
    val completed: SharedFlow<Long> = _completed

    fun cookiesFile(context: Context) = File(context.filesDir, "ytdlp_cookies.txt")
    private fun archiveFile(context: Context) = File(context.filesDir, "ytdlp_archive.txt")
    private fun staging(context: Context, id: String) = File(context.filesDir, "ytdlp_staging/$id")

    /** Lazy, off the main thread, and retried on the next call if it fails. */
    private suspend fun ensureReady(context: Context) = initLock.withLock {
        if (!ready) {
            YoutubeDL.getInstance().init(context)
            FFmpeg.getInstance().init(context)
            ready = true
        }
    }

    fun warmUp(context: Context) {
        val app = context.applicationContext
        scope.launch { runCatching { ensureReady(app) } }
    }

    fun downloadSong(context: Context, artist: String, title: String) {
        val query = listOf(artist, title).filter { it.isNotBlank() }.joinToString(" - ")
        val cleanQ = query.replace(Regex("\\[.*?\\]"), " ").replace(Regex("\\(.*?\\)"), " ").replace(Regex("\\s+"), " ").trim()
        val url = "ytsearch1:${cleanQ.ifBlank { query }} audio"
        enqueue(context, url, query)
    }

    /** Returns false when the text holds no YouTube link. */
    fun downloadUrl(context: Context, text: String): Boolean {
        val url = Regex("https?://\\S+").find(text)?.value ?: return false
        val host = Uri.parse(url).host.orEmpty()
        if (host != "youtu.be" && host != "youtube.com" && !host.endsWith(".youtube.com")) return false
        enqueue(context, url, url)
        return true
    }

    private fun enqueue(context: Context, url: String, label: String) {
        if (_tasks.value.any { it.url == url && it.status != DownloadStatus.DONE && it.status != DownloadStatus.FAILED }) return
        val task = DownloadTask(UUID.randomUUID().toString(), label, url)
        _tasks.update { listOf(task) + it }
        start(context.applicationContext, task.id)
    }

    private fun edit(id: String, change: (DownloadTask) -> DownloadTask) =
        _tasks.update { list -> list.map { if (it.id == id) change(it) else it } }

    private fun start(app: Context, id: String) {
        val previous = jobs[id]
        jobs[id] = scope.launch {
            previous?.join()
            slots.withPermit { run(app, id) }
        }
        runCatching { ContextCompat.startForegroundService(app, Intent(app, AureliaDownloadService::class.java)) }
    }

    fun resume(context: Context, id: String) {
        edit(id) { it.copy(status = DownloadStatus.QUEUED, log = "") }
        start(context.applicationContext, id)
    }

    fun pause(id: String) {
        edit(id) { it.copy(status = DownloadStatus.PAUSED, speed = "") }
        stopProcess(id)
    }

    fun cancel(context: Context, id: String) {
        val app = context.applicationContext
        val job = jobs.remove(id)
        _tasks.update { list -> list.filterNot { it.id == id } }
        stopProcess(id)
        scope.launch {
            job?.join()
            staging(app, id).deleteRecursively()
        }
    }

    fun pauseAll() = _tasks.value
        .filter { it.status != DownloadStatus.DONE && it.status != DownloadStatus.FAILED }
        .forEach { pause(it.id) }

    private fun stopProcess(id: String) {
        // Waiting jobs exit on the status check; a running one ends when its process dies.
        runCatching { YoutubeDL.getInstance().destroyProcessById(id) }
    }

    private suspend fun run(app: Context, id: String) {
        val task = _tasks.value.firstOrNull { it.id == id } ?: return
        if (task.status != DownloadStatus.QUEUED) return
        val dir = staging(app, id).apply { mkdirs() }
        val done = File(dir, "done.txt").apply { delete() }
        val archive = File(dir, "archive.txt")
        var error: String? = null
        var coverFile: File? = null
        try {
            edit(id) { it.copy(status = DownloadStatus.DOWNLOADING) }
            ensureReady(app)
            val prefs = DownloadPrefs(app)
            if (prefs.useArchive && archiveFile(app).exists()) archiveFile(app).copyTo(archive, overwrite = true)
            // Paused or cancelled while initialising.
            if (_tasks.value.firstOrNull { it.id == id }?.status != DownloadStatus.DOWNLOADING) return
            autoUpdate(app, force = false)
            val isSearchTask = task.url.contains("/search?") || task.url.startsWith("ytsearch")
            // Match the song and read the catalogue at the same time.
            val (singer, song) = AuthenticMetadataFetcher.splitArtistTitle(task.label)
            val (match, authMeta) = coroutineScope {
                val found = async { if (isSearchTask) TrackResolver.find(app, singer, song) else null }
                val meta = async {
                    if (!isSearchTask || !prefs.metadata) null
                    else AuthenticMetadataFetcher.fetch("", task.label)
                        ?.takeIf { TrackMatcher.sameSong(task.label, it.artist, it.title) }
                }
                found.await() to meta.await()
            }
            if (isSearchTask) edit(id) { it.copy(log = it.log + "\n" + (match?.label ?: "No confident match, taking the first search result")) }
            val tags = if (authMeta != null) {
                buildMap {
                    if (authMeta.title.isNotBlank()) put("title", authMeta.title)
                    if (authMeta.artist.isNotBlank()) {
                        put("artist", authMeta.artist)
                        put("album_artist", authMeta.artist)
                    }
                    if (authMeta.album.isNotBlank()) put("album", authMeta.album)
                    if (authMeta.genre.isNotBlank()) put("genre", authMeta.genre)
                    if (authMeta.year.isNotBlank()) put("date", authMeta.year)
                    if (authMeta.trackNumber > 0) put("track", authMeta.trackNumber.toString())
                }
            } else if (isSearchTask && prefs.metadata) {
                ArtStore.songTags(task.label)
            } else emptyMap()
            coverFile = if (isSearchTask && prefs.thumbnail) {
                authMeta?.let { AuthenticMetadataFetcher.downloadCoverToCache(app, it.artworkUrl, task.id) }
                    ?: CoverArt.fromArchive(app, authMeta?.artist ?: singer, authMeta?.title ?: song)
            } else null
            var target = match?.url ?: task.url
            for (attempt in 0..1) {
                try {
                    execute(id, buildRequest(app, prefs, target, dir, done, archive).also { request ->
                        tags.forEach { (field, value) ->
                            // The empty placeholder makes yt-dlp read the value as text, not as a field name.
                            val text = value.replace("\\", "").replace("%", "%%").replace(":", "\\:")
                            request.addCommands(listOf("--parse-metadata", "%(aurelia_none|)s$text:%(meta_$field)s"))
                        }
                    })
                    // A search that silently found nothing gets a second try on plain YouTube.
                    if (attempt == 1 || done.exists() || !target.contains("/search?")) break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    val state = _tasks.value.firstOrNull { it.id == id }?.status
                    if (attempt == 1 || state == null || state == DownloadStatus.PAUSED || state == DownloadStatus.QUEUED) throw e
                    edit(id) { it.copy(log = (it.log + "\nRetrying with the newest yt-dlp\n" + e.message).takeLast(4000)) }
                    autoUpdate(app, force = true)
                    continue // keep the song-only search for the retry
                }
                if (target.contains("/search?")) target = "ytsearch1:${task.label} official audio"
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = e.message ?: e.javaClass.simpleName
        }

        val status = _tasks.value.firstOrNull { it.id == id }?.status ?: return
        if (status == DownloadStatus.PAUSED || status == DownloadStatus.QUEUED) return

        // Publish whatever finished, even if other playlist entries failed.
        try {
            // Each line: path, artist, title.
            val rows = if (done.exists()) done.readLines().map { it.split('\t') }.distinctBy { it[0] } else emptyList()
            val files = rows.map { File(it[0]) }.filter { it.isFile }
            val prefsNow = DownloadPrefs(app)
            val isSearch = task.url.startsWith("ytsearch")
            rows.forEach { row ->
                val file = File(row[0])
                if (!file.isFile) return@forEach
                var cover = coverFile
                var extra = emptyMap<String, String>()
                // Pasted links and playlists are looked up file by file.
                if (!isSearch && row.size >= 3) {
                    val meta = AuthenticMetadataFetcher.fetch(row[1], row[2])
                        ?.takeIf { TrackMatcher.sameSong("${row[1]} ${row[2]}", it.artist, it.title) }
                    if (prefsNow.thumbnail) {
                        cover = meta?.let { AuthenticMetadataFetcher.downloadCoverToCache(app, it.artworkUrl, row[0]) }
                            ?: CoverArt.fromArchive(app, row[1], row[2])
                    }
                    if (prefsNow.metadata && meta != null) extra = buildMap {
                        put("album", meta.album)
                        put("genre", meta.genre)
                        put("date", meta.year)
                        if (meta.trackNumber > 0) put("track", meta.trackNumber.toString())
                    }
                }
                val finalFile = CoverArt.embed(app, file, cover, extra)
                _completed.emit(publish(app, finalFile))
                finalFile.delete()
            }
            if (files.isNotEmpty() && DownloadPrefs(app).useArchive && archive.exists()) {
                // Merge so parallel downloads don't overwrite each other's entries.
                synchronized(this) {
                    val main = archiveFile(app)
                    val old = if (main.exists()) main.readLines() else emptyList()
                    main.writeText((old + archive.readLines()).distinct().joinToString("\n", postfix = "\n"))
                }
            }
            if (error == null && files.isEmpty() && !DownloadPrefs(app).useArchive) error = "No song found"
            if (error == null && files.isEmpty()) edit(id) { it.copy(log = it.log + "\nNothing new: already downloaded, or no match.") }
        } catch (e: Exception) {
            error = "Saving failed: ${e.message}"
        }
        edit(id) {
            if (error == null) it.copy(status = DownloadStatus.DONE, percent = 100f, speed = "")
            else it.copy(status = DownloadStatus.FAILED, speed = "", log = (it.log + "\n" + error).takeLast(4000))
        }
        if (error == null) dir.deleteRecursively()
    }

    private fun execute(id: String, request: YoutubeDLRequest) {
        YoutubeDL.getInstance().execute(request, id) { progress, eta, line ->
            val converting = listOf("[ExtractAudio]", "[Metadata]", "[EmbedThumbnail]", "[ThumbnailsConvertor]")
                .any { line.startsWith(it) }
            edit(id) {
                if (it.status == DownloadStatus.PAUSED) it else it.copy(
                    status = if (converting) DownloadStatus.CONVERTING else DownloadStatus.DOWNLOADING,
                    percent = progress.coerceIn(0f, 100f),
                    etaSeconds = eta,
                    speed = Regex("at\\s+(\\S+/s)").find(line)?.groupValues?.get(1) ?: it.speed,
                    log = (it.log + "\n" + line).takeLast(4000)
                )
            }
        }
    }

    /** YouTube changes often, so the bundled yt-dlp is refreshed daily, or nightly after a failure. */
    private fun autoUpdate(app: Context, force: Boolean) {
        val p = app.getSharedPreferences("aurelia_downloads", Context.MODE_PRIVATE)
        if (!force && System.currentTimeMillis() - p.getLong("updated", 0) < 86_400_000L) return
        runCatching {
            YoutubeDL.getInstance().updateYoutubeDL(app,
                if (force) YoutubeDL.UpdateChannel._NIGHTLY else YoutubeDL.UpdateChannel._STABLE)
            p.edit().putLong("updated", System.currentTimeMillis()).apply()
        }
    }

    private fun buildRequest(
        app: Context, prefs: DownloadPrefs, url: String, dir: File, done: File, archive: File
    ) = YoutubeDLRequest(url).apply {
        addOption("-o", "${dir.absolutePath}/%(title).120B [%(id)s].%(ext)s")
        addCommands(listOf("--replace-in-metadata", "title", "(?i)\\s*[(\\[][^)\\]]*(official|music video|lyric|audio|hd|4k|visualizer)[^)\\]]*[)\\]]", ""))
        addOption("--newline")
        addOption("--ignore-errors")
        // Some mobile networks have broken IPv6 routes to YouTube.
        addOption("--force-ipv4")
        addOption("--socket-timeout", "30")
        addOption("--retries", "10")
        addOption("--fragment-retries", "10")
        addOption("-x")
        // Cuts skits, intros and outros that are not part of the song, so lyrics stay in time.
        addOption("--sponsorblock-remove", "music_offtopic")
        val f = prefs.format
        if (f == AudioFormat.M4A) {
            addOption("-f", "ba[ext=m4a]/ba/b")
            addOption("-S", "hasaud,aext:m4a,abr")
        } else {
            addOption("-f", "ba/b")
            addOption("-S", "hasaud,acodec:opus,aext:m4a,abr")
        }
        addOption("--audio-format", when (f) {
            AudioFormat.ORIGINAL -> "best"
            AudioFormat.M4A -> "m4a"
            AudioFormat.OPUS -> "opus"
            AudioFormat.FLAC -> "flac"
            AudioFormat.MP3 -> "mp3"
        })
        if (f == AudioFormat.MP3) addOption("--audio-quality", "320K")
        when {
            url.contains("/search?") || url.startsWith("ytsearch") -> addOption("--playlist-items", "1")
            // A watch link means that one track, even if it carries a list= parameter.
            url.contains("v=") || url.contains("youtu.be/") -> addOption("--no-playlist")
        }
        if (prefs.metadata) {
            addOption("--embed-metadata")
            addCommands(listOf("--parse-metadata", ":(?P<playlist_title>)"))
            addCommands(listOf("--parse-metadata", ":(?P<meta_album>)"))
            addCommands(listOf("--replace-in-metadata", "uploader", " - Topic$", ""))
            // yt-dlp would otherwise write the video keywords into the genre tag.
            addCommands(listOf("--parse-metadata", ":(?P<meta_genre>)"))
            if (url.startsWith("ytsearch")) addCommands(listOf("--parse-metadata", ":(?P<meta_album>)"))
            listOf(
                "%(track,title)s:%(meta_title)s",
                "%(artists.0,artist,uploader)s:%(meta_artist)s",
                "%(album,playlist_title|)s:%(meta_album)s",
                "%(release_year,upload_date>%Y|)s:%(meta_date)s",
                "%(track_number,playlist_index|)s:%(meta_track)s"
            ).forEach { addCommands(listOf("--parse-metadata", it)) }
        }
        // Video thumbnails are never embedded: covers come from music catalogues only (CoverArt).
        if (prefs.useArchive) addOption("--download-archive", archive.absolutePath)
        cookiesFile(app).takeIf { it.exists() }?.let { addOption("--cookies", it.absolutePath) }
        addCommands(Regex("\"([^\"]*)\"|'([^']*)'|(\\S+)").findAll(prefs.extraArgs)
            .map { m -> m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }.orEmpty() }.toList())
        addCommands(listOf("--print-to-file", "after_move:%(filepath)s\t%(artists.0,artist,uploader)s\t%(track,title)s", done.absolutePath))
    }

    /** Copies a finished file from private staging into shared storage and indexes it. */
    private suspend fun publish(app: Context, file: File): Long {
        val ext = file.extension.lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: if (ext == "opus") "audio/ogg" else "audio/mp4"
        val resolver = app.contentResolver
        fun copyTo(uri: Uri) = resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }

        val tree = DownloadPrefs(app).folderUri?.let(Uri::parse)
        val path: String?
        if (tree != null) {
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val doc = DocumentsContract.createDocument(resolver, parent, mime, file.name)
                ?: error("Can't write to the chosen folder")
            copyTo(doc)
            val docId = DocumentsContract.getDocumentId(doc)
            val root = if (docId.startsWith("primary:")) Environment.getExternalStorageDirectory().absolutePath
                else "/storage/" + docId.substringBefore(':')
            path = "$root/${docId.substringAfter(':')}"
        } else if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Music/Aurelia")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: error("MediaStore refused the file")
            try {
                copyTo(uri)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            path = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        } else {
            @Suppress("DEPRECATION")
            val music = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Aurelia")
            music.mkdirs()
            path = file.copyTo(File(music, file.name), overwrite = true).absolutePath
        }
        if (path == null) return -1L
        return withTimeoutOrNull(10_000) {
            suspendCancellableCoroutine<Long> { cont ->
                MediaScannerConnection.scanFile(app, arrayOf(path), arrayOf(mime)) { _, uri ->
                    if (cont.isActive) cont.resumeWith(Result.success(uri?.lastPathSegment?.toLongOrNull() ?: -1L))
                }
            }
        } ?: -1L
    }

    /** Lists a YouTube chart playlist without downloading anything. */
    suspend fun chart(context: Context, playlist: String): List<OnlineTrackItem> = withContext(Dispatchers.IO) {
        runCatching {
            ensureReady(context.applicationContext)
            val request = YoutubeDLRequest("https://www.youtube.com/playlist?list=$playlist")
                .addOption("--flat-playlist").addOption("--playlist-end", 25).addOption("-J")
            val entries = org.json.JSONObject(YoutubeDL.getInstance().execute(request, null, null).out).getJSONArray("entries")
            (0 until entries.length()).mapNotNull { i ->
                val e = entries.getJSONObject(i)
                val id = e.optString("id")
                val raw = e.optString("title").replace(Regex("(?i)\\s*[(\\[][^)\\]]*(video|audio|visualizer|lyric)[^)\\]]*[)\\]]"), "")
                if (id.isBlank() || raw.startsWith("[")) return@mapNotNull null
                val split = raw.split(" - ", limit = 2)
                val artist = if (split.size == 2) split[0] else e.optString("uploader", e.optString("channel")).removeSuffix(" - Topic")
                OnlineTrackItem("yt_$id", split.last().trim(), artist.trim(), artworkUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg")
            }
        }.getOrDefault(emptyList())
    }

    suspend fun version(context: Context): String = withContext(Dispatchers.IO) {
        runCatching {
            ensureReady(context.applicationContext)
            YoutubeDL.getInstance().execute(YoutubeDLRequest(emptyList<String>()).addOption("--version"), null, null).out.trim()
        }.getOrElse { "unavailable (${it.message?.take(80)})" }
    }

    suspend fun update(context: Context, nightly: Boolean): String = withContext(Dispatchers.IO) {
        runCatching {
            val app = context.applicationContext
            ensureReady(app)
            val channel = if (nightly) YoutubeDL.UpdateChannel._NIGHTLY else YoutubeDL.UpdateChannel._STABLE
            YoutubeDL.getInstance().updateYoutubeDL(app, channel)
            "yt-dlp ${version(app)}"
        }.getOrElse { "Update failed: ${it.message?.take(120)}" }
    }
}
