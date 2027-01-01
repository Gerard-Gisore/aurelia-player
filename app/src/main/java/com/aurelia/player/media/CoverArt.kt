package com.aurelia.player.media

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer

/** Album artwork: MusicBrainz / Cover Art Archive lookup, and embedding with the bundled FFmpeg. */
object CoverArt {

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8000
        readTimeout = 10000
        setRequestProperty("User-Agent", "AureliaPlayer/3.91 (https://github.com/Gerard-Gisore/aurelia-player)")
    }

    suspend fun fromArchive(context: Context, artist: String, title: String): File? = withContext(Dispatchers.IO) {
        if (artist.isBlank() || title.isBlank()) return@withContext null
        runCatching {
            fun quoted(s: String) = "\"" + s.replace("\\", " ").replace("\"", " ") + "\""
            val query = URLEncoder.encode("recording:${quoted(title)} AND artist:${quoted(artist)}", "UTF-8")
            val body = open("https://musicbrainz.org/ws/2/recording?query=$query&fmt=json&limit=5")
                .inputStream.bufferedReader().use { it.readText() }
            val recordings = JSONObject(body).getJSONArray("recordings")
            val ids = mutableListOf<String>()
            for (i in 0 until recordings.length()) {
                val releases = recordings.getJSONObject(i).optJSONArray("releases") ?: continue
                for (j in 0 until releases.length()) {
                    val r = releases.getJSONObject(j)
                    val group = r.optJSONObject("release-group")
                    // Official releases only, and no compilations, live sets or remix discs.
                    if (r.optString("status") == "Official" && group?.has("secondary-types") != true) ids += r.getString("id")
                }
            }
            val out = File(context.cacheDir, "caa_${"$artist|$title".hashCode()}.jpg")
            ids.distinct().take(3).firstNotNullOfOrNull { id ->
                runCatching {
                    open("https://coverartarchive.org/release/$id/front-500").inputStream.use { input ->
                        out.outputStream().use { input.copyTo(it) }
                    }
                    out.takeIf { it.length() > 1024 }
                }.getOrNull()
            }
        }.getOrNull()
    }

    /** FLAC picture block, which is how Ogg Opus files carry artwork. */
    private fun pictureBlock(jpeg: ByteArray): ByteArray {
        val mime = "image/jpeg".toByteArray()
        return ByteBuffer.allocate(32 + mime.size + jpeg.size)
            .putInt(3).putInt(mime.size).put(mime).putInt(0)
            .putInt(0).putInt(0).putInt(0).putInt(0)
            .putInt(jpeg.size).put(jpeg).array()
    }

    /** Returns a tagged copy, or the untouched file when FFmpeg cannot write it. */
    fun embed(context: Context, audio: File, cover: File?, tags: Map<String, String>): File {
        val ext = audio.extension.lowercase()
        val ogg = ext == "opus" || ext == "ogg"
        if (ext !in listOf("opus", "ogg", "m4a", "mp4", "mp3", "flac") || (cover == null && tags.isEmpty())) return audio
        val out = File(audio.parentFile, "tagged_${audio.name}")
        var picture: File? = null
        return runCatching {
            val binary = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so").absolutePath
            val packages = File(context.noBackupFilesDir, "youtubedl-android/packages")
            fun ffmpeg(args: List<String>): Boolean {
                val builder = ProcessBuilder(listOf(binary, "-y", "-loglevel", "error") + args).redirectErrorStream(true)
                builder.environment()["LD_LIBRARY_PATH"] =
                    listOf("python", "ffmpeg", "aria2c").joinToString(":") { File(packages, "$it/usr/lib").absolutePath }
                val process = builder.start()
                process.inputStream.use { it.readBytes() }
                return process.waitFor() == 0
            }
            val cmd = mutableListOf("-i", audio.absolutePath)
            if (cover != null && ogg) {
                val block = android.util.Base64.encodeToString(pictureBlock(cover.readBytes()), android.util.Base64.NO_WRAP)
                // Passed as a file because the text is too long for a command line. "=" must be escaped.
                picture = File(audio.parentFile, "picture.txt")
                // Start from the file's own tags, or adding the picture would wipe title and artist.
                check(ffmpeg(listOf("-i", audio.absolutePath, "-map_metadata", "0:s:a:0", "-f", "ffmetadata", picture!!.absolutePath)))
                picture!!.appendText("METADATA_BLOCK_PICTURE=" + block.replace("=", "\\=") + "\n")
                cmd += listOf("-f", "ffmetadata", "-i", picture!!.absolutePath, "-map", "0:a", "-map_metadata:s:a", "1:g")
            } else if (cover != null) {
                cmd += listOf("-i", cover.absolutePath, "-map", "0:a", "-map", "1:v:0", "-disposition:v:0", "attached_pic")
            } else {
                cmd += listOf("-map", "0")
            }
            cmd += listOf("-c", "copy")
            val flag = if (ogg) "-metadata:s:a:0" else "-metadata"
            tags.filterValues { it.isNotBlank() }.forEach { (k, v) -> cmd += listOf(flag, "$k=$v") }
            if (ext == "mp3") cmd += listOf("-id3v2_version", "3")
            cmd += out.absolutePath

            if (ffmpeg(cmd) && out.length() > audio.length() / 2) {
                audio.delete()
                out
            } else {
                out.delete()
                audio
            }
        }.getOrElse { out.delete(); audio }.also { picture?.delete() }
    }
}
