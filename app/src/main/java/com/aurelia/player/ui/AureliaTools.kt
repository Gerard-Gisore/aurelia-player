package com.aurelia.player.ui

import android.media.MediaScannerConnection
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aurelia.player.data.Track
import com.aurelia.player.ui.glass.GlassTier
import com.aurelia.player.ui.glass.LiquidGlassCapsule
import com.aurelia.player.ui.glass.LiquidGlassPanel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Set by a long press on a Home card. */
var actionTrack by mutableStateOf<Track?>(null)

@Composable
private fun Button(text: String, onClick: () -> Unit) = LiquidGlassCapsule(selected = false, onClick = onClick) {
    Text(text, color = AureliaPalette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun BackupPanel(viewModel: PlayerViewModel) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) scope.launch {
            val result = runCatching {
                val json = viewModel.backupJson()
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toByteArray()) } }
            }
            AureliaToast.show(if (result.isSuccess) "Backup saved" else "Backup failed")
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val message = runCatching {
                val raw = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
                }
                viewModel.restoreBackup(raw)
            }.getOrDefault("That isn't a valid Aurelia backup")
            AureliaToast.show(message)
        }
    }
    LiquidGlassPanel(Modifier.fillMaxWidth(), cornerRadius = 22.dp, tier = GlassTier.SURFACE) {
        Text("Backup & restore", color = AureliaPalette.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text("Playlists, favorites, play stats, lyrics and app preferences. Music files and API keys are not included.",
            color = AureliaPalette.inkSecondary, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button("Back up") {
                save.launch("aurelia-backup-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".json")
            }
            Button("Restore") { open.launch(arrayOf("*/*")) }
        }
        val auto = context.getSharedPreferences("aurelia_backup", 0)
        var days by remember { mutableIntStateOf(auto.getInt("days", 0)) }
        var keep by remember { mutableIntStateOf(auto.getInt("keep", 5)) }
        Spacer(Modifier.height(8.dp))
        Text("Automatic backup (when the app opens)", color = AureliaPalette.inkPrimary, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Off" to 0, "Daily" to 1, "Weekly" to 7, "Monthly" to 30).forEach { (label, value) ->
                Button(if (days == value) "✓ $label" else label) { days = value; auto.edit().putInt("days", value).apply() }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(3, 5, 10).forEach { n ->
                Button(if (keep == n) "✓ Keep $n" else "Keep $n") { keep = n; auto.edit().putInt("keep", n).apply() }
            }
        }
    }
}

private val TAGGABLE = setOf("mp3", "m4a", "flac", "ogg", "wav")

@Composable
fun TagEditorSheet(viewModel: PlayerViewModel, track: Track, onClose: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(track.title) }
    var artist by remember { mutableStateOf(track.artist) }
    var album by remember { mutableStateOf(track.album) }
    var genre by remember { mutableStateOf(track.genre) }
    var year by remember { mutableStateOf(track.year.toString().takeIf { it != "0" }.orEmpty()) }
    var saving by remember { mutableStateOf(false) }

    fun write() {
        saving = true
        viewModel.saveTagEdit(track.id, title, artist, album, genre, year)
        scope.launch {
            val message = withContext(Dispatchers.IO) {
                val uri = Uri.parse(track.uri)
                val resolver = context.contentResolver
                var path: String? = null
                var file = ""
                resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATA), null, null, null)
                    ?.use { if (it.moveToFirst()) { file = it.getString(0); path = it.getString(1) } }
                val ext = file.substringAfterLast('.', "").lowercase()
                if (ext !in TAGGABLE) return@withContext "Tags can't be edited in .$ext files"
                val original = File(context.cacheDir, "tag_original.$ext")
                val edited = File(context.cacheDir, "tag_edit.$ext")
                fun copyBack(from: File) = resolver.openOutputStream(uri, "wt")!!.use { out -> from.inputStream().use { it.copyTo(out) } }
                try {
                    resolver.openInputStream(uri)!!.use { input -> original.outputStream().use { input.copyTo(it) } }
                    original.copyTo(edited, overwrite = true)
                    org.jaudiotagger.tag.TagOptionSingleton.getInstance().isAndroid = true
                    val audio = AudioFileIO.read(edited)
                    val tag = audio.tagOrCreateAndSetDefault
                    listOf(FieldKey.TITLE to title, FieldKey.ARTIST to artist, FieldKey.ALBUM to album,
                        FieldKey.GENRE to genre, FieldKey.YEAR to year).forEach { (key, value) ->
                        if (value.isBlank()) tag.deleteField(key) else tag.setField(key, value.trim())
                    }
                    audio.commit()
                    check(AudioFileIO.read(edited).tag?.getFirst(FieldKey.TITLE).orEmpty() == title.trim()) { "new tags did not stick" }
                    try {
                        copyBack(edited)
                    } catch (e: Exception) {
                        copyBack(original) // never leave a half-written song
                        throw e
                    }
                    path?.let { MediaScannerConnection.scanFile(context, arrayOf(it), null, null) }
                    "Tags saved"
                } catch (e: Throwable) {
                    "Couldn't save tags: ${e.message?.take(80)}"
                } finally {
                    edited.delete()
                    original.delete()
                }
            }
            AureliaToast.show(if (message == "Tags saved") message else "Updated in Aurelia only. $message")
            kotlinx.coroutines.delay(1200)
            viewModel.scanLibrary()
            onClose()
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == android.app.Activity.RESULT_OK) write()
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        LiquidGlassPanel(Modifier.widthIn(max = 560.dp).fillMaxWidth(0.94f).swipeDownToClose(onClose), cornerRadius = 28.dp, tier = GlassTier.FLOATING) {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Edit tags", color = AureliaPalette.inkPrimary, fontSize = 20.sp, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold)
                OutlinedTextField(title, { title = it }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(artist, { artist = it }, label = { Text("Artist") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(album, { album = it }, label = { Text("Album") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(genre, { genre = it }, label = { Text("Genre") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(year, { year = it.filter(Char::isDigit).take(4) }, label = { Text("Year") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(if (saving) "Saving…" else "Save") {
                        if (saving) return@Button
                        if (android.os.Build.VERSION.SDK_INT >= 30) runCatching {
                            val request = MediaStore.createWriteRequest(context.contentResolver, listOf(Uri.parse(track.uri)))
                            permission.launch(IntentSenderRequest.Builder(request.intentSender).build())
                        }.onFailure { AureliaToast.show("Can't edit this file") }
                        else write()
                    }
                }
            }
        }
    }
}
