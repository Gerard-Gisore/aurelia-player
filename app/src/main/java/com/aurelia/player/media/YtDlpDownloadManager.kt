package com.aurelia.player.media

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import androidx.core.app.NotificationCompat
import com.aurelia.player.MainActivity
import com.aurelia.player.ui.AureliaUiPrefs
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

enum class DownloadStatus { QUEUED, DOWNLOADING, CONVERTING, COMPLETED, FAILED, CANCELLED }

enum class AudioDownloadFormat(val label: String, val note: String) {
    ORIGINAL("Original", "Best source stream (Opus/M4A) — untouched, no re-encode"),
    M4A("M4A (AAC)", "Wide compatibility AAC container"),
    OPUS("Opus", "Compact modern audio format"),
    FLAC("FLAC", "Lossless container (does not add quality beyond lossy source)"),
    MP3_320("MP3 320k", "Transcoded MP3 for legacy players")
}

data class DownloadTask(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val artist: String,
    val url: String,
    val format: AudioDownloadFormat = AudioDownloadFormat.ORIGINAL,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val progressPct: Float = 0f,
    val speedText: String = "",
    val etaText: String = "",
    val outputPath: String? = null,
    val errorLog: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Full in-app YouTube Music / YouTube downloader powered by youtubedl-android (yt-dlp + FFmpeg).
 * Safely initializes off the main thread, persists queue history, emits live progress,
 * posts actionable notifications, and triggers MediaStore scan upon completion.
 */
@Singleton
class YtDlpDownloadManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs by lazy { context.getSharedPreferences("aurelia_downloads_v1", Context.MODE_PRIVATE) }

    private val _tasks = MutableStateFlow<List<DownloadTask>>(loadTasks())
    val tasks: StateFlow<List<DownloadTask>> = _tasks

    private val _engineReady = MutableStateFlow(false)
    val engineReady: StateFlow<Boolean> = _engineReady

    private val _engineStatus = MutableStateFlow("Not initialized")
    val engineStatus: StateFlow<String> = _engineStatus

    private val _updatingEngine = MutableStateFlow(false)
    val updatingEngine: StateFlow<Boolean> = _updatingEngine

    private val _ytDlpVersion = MutableStateFlow(prefs.getString("ytdlp_version", "Bundled").orEmpty())
    val ytDlpVersion: StateFlow<String> = _ytDlpVersion

    @Volatile
    private var initAttempted = false

    private val channelId = "aurelia_downloads_updates"
    private val notifMgr by lazy { context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager }

    init {
        ensureNotificationChannel()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                channelId,
                "Downloads & Updates",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "In-app YouTube Music download progress and Aurelia update notifications"
            }
            notifMgr.createNotificationChannel(ch)
        }
    }

    fun getOutputDir(): File {
        val folderName = AureliaUiPrefs.dlFolderName.ifBlank { "Aurelia" }
        val base = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
        return File(base, folderName).apply { if (!exists()) mkdirs() }
    }

    suspend fun ensureInitialized(): Boolean = withContext(Dispatchers.IO) {
        if (_engineReady.value) return@withContext true
        if (initAttempted && _engineStatus.value.startsWith("Init failed")) return@withContext false
        initAttempted = true
        _engineStatus.value = "Preparing yt-dlp & FFmpeg…"
        runCatching {
            YoutubeDL.getInstance().init(context)
            runCatching { FFmpeg.getInstance().init(context) }
            val ver = runCatching { YoutubeDL.getInstance().version(context) }.getOrNull()
            if (!ver.isNullOrBlank()) {
                _ytDlpVersion.value = ver
                prefs.edit().putString("ytdlp_version", ver).apply()
            }
            _engineReady.value = true
            _engineStatus.value = "Ready (${_ytDlpVersion.value})"
            true
        }.getOrElse { e ->
            _engineReady.value = false
            _engineStatus.value = "Init failed: ${e.message ?: "Unknown error"}"
            false
        }
    }

    fun enqueueSong(
        artist: String,
        title: String,
        directUrl: String? = null,
        onCompleteScan: (() -> Unit)? = null
    ): DownloadTask {
        val cleanQuery = "$artist - $title".trim().removePrefix("- ").trim()
        val targetUrl = when {
            !directUrl.isNullOrBlank() -> directUrl.trim()
            else -> "ytsearch1:$cleanQuery"
        }
        val fmt = runCatching { AudioDownloadFormat.valueOf(AureliaUiPrefs.dlFormat) }
            .getOrDefault(AudioDownloadFormat.ORIGINAL)

        val task = DownloadTask(
            title = title.ifBlank { cleanQuery.ifBlank { "Track" } },
            artist = artist.ifBlank { "YouTube Music" },
            url = targetUrl,
            format = fmt,
            status = DownloadStatus.QUEUED
        )
        _tasks.value = listOf(task) + _tasks.value.take(60)
        persistTasks()
        scope.launch { runDownload(task, onCompleteScan) }
        return task
    }

    fun enqueueUrl(rawUrl: String, onCompleteScan: (() -> Unit)? = null): DownloadTask {
        val trimmed = rawUrl.trim()
        return enqueueSong(
            artist = "YouTube Music",
            title = trimmed.take(48),
            directUrl = trimmed,
            onCompleteScan = onCompleteScan
        )
    }

    fun retryTask(taskId: String, onCompleteScan: (() -> Unit)? = null) {
        val existing = _tasks.value.firstOrNull { it.id == taskId } ?: return
        val reset = existing.copy(status = DownloadStatus.QUEUED, progressPct = 0f, errorLog = null, speedText = "", etaText = "")
        updateTask(reset)
        scope.launch { runDownload(reset, onCompleteScan) }
    }

    fun cancelTask(taskId: String) {
        runCatching { YoutubeDL.getInstance().destroyProcessById(taskId) }
        _tasks.value.firstOrNull { it.id == taskId }?.let {
            updateTask(it.copy(status = DownloadStatus.CANCELLED, speedText = "", etaText = ""))
        }
    }

    fun clearFinished() {
        _tasks.value = _tasks.value.filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.CONVERTING }
        persistTasks()
    }

    suspend fun updateYtDlp(nightly: Boolean = true): Result<String> = withContext(Dispatchers.IO) {
        if (!ensureInitialized()) return@withContext Result.failure(Exception(_engineStatus.value))
        _updatingEngine.value = true
        val res = runCatching {
            val channel = if (nightly) YoutubeDL.UpdateChannel.NIGHTLY else YoutubeDL.UpdateChannel.STABLE
            val status = YoutubeDL.getInstance().updateYoutubeDL(context, channel)
            val newVer = runCatching { YoutubeDL.getInstance().version(context) }.getOrNull().orEmpty()
            if (newVer.isNotBlank()) {
                _ytDlpVersion.value = newVer
                prefs.edit().putString("ytdlp_version", newVer).apply()
            }
            val msg = "yt-dlp ${status?.name ?: "OK"} (${_ytDlpVersion.value})"
            _engineStatus.value = msg
            postActionableNotification(
                notifId = 4102,
                title = "yt-dlp Updated",
                body = msg,
                targetScreen = "downloads"
            )
            msg
        }
        _updatingEngine.value = false
        res
    }

    private suspend fun runDownload(initial: DownloadTask, onCompleteScan: (() -> Unit)?) {
        if (!ensureInitialized()) {
            updateTask(initial.copy(status = DownloadStatus.FAILED, errorLog = _engineStatus.value))
            postActionableNotification(
                notifId = initial.id.hashCode(),
                title = "Download failed: ${initial.title}",
                body = _engineStatus.value,
                targetScreen = "downloads"
            )
            return
        }

        updateTask(initial.copy(status = DownloadStatus.DOWNLOADING, progressPct = 0f))
        val outDir = getOutputDir()
        val archiveFile = File(outDir, ".aurelia_archive.txt")

        val req = YoutubeDLRequest(initial.url).apply {
            addOption("--no-mtime")
            addOption("--newline")
            addOption("--download-archive", archiveFile.absolutePath)
            addOption("-P", outDir.absolutePath)
            addOption("-o", "%(artist,uploader).40B - %(title).120B.%(ext)s")
            addOption("-f", "ba/b")
            addOption("-S", "hasaud,acodec:opus,aext:m4a,abr")

            when (initial.format) {
                AudioDownloadFormat.ORIGINAL -> {
                    // Keep best untouched source audio stream (zero unnecessary lossy re-encode)
                }
                AudioDownloadFormat.M4A -> {
                    addOption("-x")
                    addOption("--audio-format", "m4a")
                }
                AudioDownloadFormat.OPUS -> {
                    addOption("-x")
                    addOption("--audio-format", "opus")
                }
                AudioDownloadFormat.FLAC -> {
                    addOption("-x")
                    addOption("--audio-format", "flac")
                }
                AudioDownloadFormat.MP3_320 -> {
                    addOption("-x")
                    addOption("--audio-format", "mp3")
                    addOption("--audio-quality", "320K")
                }
            }

            if (AureliaUiPrefs.dlEmbedMeta) {
                addOption("--embed-metadata")
            }
            if (AureliaUiPrefs.dlEmbedThumb) {
                addOption("--embed-thumbnail")
                addOption("--convert-thumbnails", "png")
            }

            val cookies = AureliaUiPrefs.dlCookiesPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 10 }
            if (cookies != null) {
                addOption("--cookies", cookies.absolutePath)
            }

            val extra = AureliaUiPrefs.dlCustomArgs.trim()
            if (extra.isNotBlank()) {
                extra.split(Regex("\\s+")).filter { it.isNotBlank() }.forEach { token ->
                    addOption(token)
                }
            }
        }

        val notifId = initial.id.hashCode()
        postProgressNotification(notifId, initial.title, "Starting download…", 0, true)

        runCatching {
            val response = YoutubeDL.getInstance().execute(req, initial.id) { progress, etaInSeconds, line ->
                val pct = progress.coerceIn(0f, 100f)
                val etaStr = if (etaInSeconds > 0) "${etaInSeconds}s" else ""
                val converting = line?.contains("[ExtractAudio]") == true || line?.contains("[EmbedThumbnail]") == true
                val status = if (converting) DownloadStatus.CONVERTING else DownloadStatus.DOWNLOADING
                updateTask(
                    initial.copy(
                        status = status,
                        progressPct = pct,
                        etaText = etaStr,
                        speedText = if (converting) "Embedding metadata…" else "${pct.toInt()}%"
                    )
                )
                postProgressNotification(
                    notifId,
                    initial.title,
                    if (converting) "Embedding metadata & cover art…" else "${pct.toInt()}% ${if (etaStr.isNotBlank()) "• ETA $etaStr" else ""}",
                    pct.toInt(),
                    false
                )
            }

            // Scan newly saved files into MediaStore so Aurelia Library sees them immediately
            val files = outDir.listFiles()?.filter { it.isFile && it.extension.lowercase() in setOf("opus", "m4a", "mp3", "flac", "ogg", "webm", "wav") }
                ?.sortedByDescending { it.lastModified() }
                ?.take(3)
                .orEmpty()
            if (files.isNotEmpty()) {
                MediaScannerConnection.scanFile(
                    context,
                    files.map { it.absolutePath }.toTypedArray(),
                    null
                ) { _, _ -> onCompleteScan?.invoke() }
            } else {
                onCompleteScan?.invoke()
            }

            val savedPath = files.firstOrNull()?.absolutePath
            updateTask(
                initial.copy(
                    status = DownloadStatus.COMPLETED,
                    progressPct = 100f,
                    outputPath = savedPath,
                    speedText = "Done",
                    etaText = ""
                )
            )
            postActionableNotification(
                notifId = notifId,
                title = "Downloaded: ${initial.title}",
                body = "Tap to view in Aurelia Downloads & Library",
                targetScreen = "downloads"
            )
            response
        }.onFailure { e ->
            val current = _tasks.value.firstOrNull { it.id == initial.id }
            if (current?.status == DownloadStatus.CANCELLED) return@onFailure
            val msg = e.message?.take(400) ?: "yt-dlp failed"
            updateTask(
                initial.copy(
                    status = DownloadStatus.FAILED,
                    errorLog = msg,
                    speedText = "",
                    etaText = ""
                )
            )
            postActionableNotification(
                notifId = notifId,
                title = "Download failed: ${initial.title}",
                body = msg.take(90),
                targetScreen = "downloads"
            )
        }
    }

    /** Actionable notification that opens the exact requested screen inside Aurelia when tapped. */
    fun postActionableNotification(notifId: Int, title: String, body: String, targetScreen: String) {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("aurelia_target_screen", targetScreen)
        }
        val pi = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { notifMgr.notify(notifId, n) }
    }

    private fun postProgressNotification(notifId: Int, title: String, text: String, progress: Int, indeterminate: Boolean) {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("aurelia_target_screen", "downloads")
        }
        val pi = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, indeterminate)
            .setContentIntent(pi)
            .build()
        runCatching { notifMgr.notify(notifId, n) }
    }

    private fun updateTask(updated: DownloadTask) {
        _tasks.value = _tasks.value.map { if (it.id == updated.id) updated else it }
        persistTasks()
    }

    private fun persistTasks() {
        val arr = JSONArray()
        _tasks.value.take(50).forEach { t ->
            arr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("artist", t.artist)
                    .put("url", t.url)
                    .put("fmt", t.format.name)
                    .put("status", t.status.name)
                    .put("pct", t.progressPct.toDouble())
                    .put("out", t.outputPath.orEmpty())
                    .put("err", t.errorLog.orEmpty())
                    .put("ts", t.createdAt)
            )
        }
        prefs.edit().putString("history", arr.toString()).apply()
    }

    private fun loadTasks(): List<DownloadTask> = runCatching {
        val arr = JSONArray(prefs.getString("history", "[]").orEmpty())
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val savedStatus = runCatching { DownloadStatus.valueOf(o.optString("status")) }.getOrDefault(DownloadStatus.FAILED)
            val finalStatus = if (savedStatus == DownloadStatus.DOWNLOADING || savedStatus == DownloadStatus.CONVERTING || savedStatus == DownloadStatus.QUEUED) {
                DownloadStatus.CANCELLED
            } else savedStatus
            DownloadTask(
                id = o.optString("id"),
                title = o.optString("title"),
                artist = o.optString("artist"),
                url = o.optString("url"),
                format = runCatching { AudioDownloadFormat.valueOf(o.optString("fmt")) }.getOrDefault(AudioDownloadFormat.ORIGINAL),
                status = finalStatus,
                progressPct = o.optDouble("pct", 0.0).toFloat(),
                outputPath = o.optString("out").ifBlank { null },
                errorLog = o.optString("err").ifBlank { null },
                createdAt = o.optLong("ts", 0L)
            )
        }
    }.getOrDefault(emptyList())
}
