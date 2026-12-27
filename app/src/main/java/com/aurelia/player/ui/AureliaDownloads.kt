package com.aurelia.player.ui

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aurelia.player.media.*
import com.aurelia.player.ui.glass.GlassTier
import com.aurelia.player.ui.glass.LiquidGlassCapsule
import com.aurelia.player.ui.glass.LiquidGlassPanel
import kotlinx.coroutines.launch

@Composable
private fun Chip(text: String, selected: Boolean = false, onClick: () -> Unit) {
    LiquidGlassCapsule(selected = selected, onClick = onClick) {
        Text(text, color = AureliaPalette.inkPrimary, fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsSheet(viewModel: PlayerViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val tasks by viewModel.downloadTasks.collectAsState()
    var link by remember { mutableStateOf("") }
    var logFor by remember { mutableStateOf<String?>(null) }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SheetBox(viewModel, onDismiss) {
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                BottomSheetDefaults.DragHandle()
            }
            Text("Downloads", color = AureliaPalette.inkPrimary, fontSize = 22.sp, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold)
            OutlinedTextField(
                value = link, onValueChange = { link = it }, singleLine = true,
                label = { Text("Paste a YouTube / YT Music link") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Chip("Download link", selected = true) {
                if (YtDlpDownloadManager.downloadUrl(context, link)) link = ""
                else com.aurelia.player.ui.AureliaToast.show("That isn't a YouTube link")
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(tasks, key = { it.id }) { t ->
                    Column(Modifier.fillMaxWidth()) {
                        Text(t.label, color = AureliaPalette.inkPrimary, fontSize = 13.sp,
                            fontWeight = FontWeight.Bold, maxLines = 1)
                        val eta = if (t.status == DownloadStatus.DOWNLOADING && t.etaSeconds > 0) " · ${t.etaSeconds}s left" else ""
                        Text("${t.status.name.lowercase()} · ${t.percent.toInt()}% ${t.speed}$eta",
                            color = AureliaPalette.inkSecondary, fontSize = 11.5.sp)
                        if (t.status == DownloadStatus.FAILED) Text(
                            t.log.lineSequence().lastOrNull { it.contains("ERROR") || it.startsWith("Saving failed") }
                                ?: t.log.trim().takeLast(200),
                            color = AureliaPalette.inkPrimary, fontSize = 11.sp, maxLines = 4)
                        LinearProgressIndicator(progress = { t.percent / 100f }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            when (t.status) {
                                DownloadStatus.PAUSED -> Chip("Resume") { YtDlpDownloadManager.resume(context, t.id) }
                                DownloadStatus.FAILED -> Chip("Retry") { YtDlpDownloadManager.resume(context, t.id) }
                                DownloadStatus.DONE -> Unit
                                else -> Chip("Pause") { YtDlpDownloadManager.pause(t.id) }
                            }
                            Chip(if (t.status == DownloadStatus.DONE) "Clear" else "Cancel") {
                                YtDlpDownloadManager.cancel(context, t.id)
                            }
                            Chip("Log") { logFor = if (logFor == t.id) null else t.id }
                        }
                        if (logFor == t.id) androidx.compose.foundation.text.selection.SelectionContainer {
                            Text(t.log.takeLast(1500), color = AureliaPalette.inkSecondary, fontSize = 10.sp)
                        }
                    }
                }
            }
        }
    }
}
}

@Composable
fun DownloadSettingsPanel(viewModel: PlayerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { DownloadPrefs(context) }
    var format by remember { mutableStateOf(prefs.format) }
    var metadata by remember { mutableStateOf(prefs.metadata) }
    var thumbnail by remember { mutableStateOf(prefs.thumbnail) }
    var archive by remember { mutableStateOf(prefs.useArchive) }
    var external by remember { mutableStateOf(prefs.external) }
    var args by remember { mutableStateOf(prefs.extraArgs) }
    var folder by remember { mutableStateOf(prefs.folderUri) }
    var hasCookies by remember { mutableStateOf(YtDlpDownloadManager.cookiesFile(context).exists()) }
    var version by remember { mutableStateOf("checking…") }
    var busy by remember { mutableStateOf(false) }
    var showSheet by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { version = "yt-dlp ${YtDlpDownloadManager.version(context)}" }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            prefs.folderUri = uri.toString()
            folder = uri.toString()
        }
    }
    val cookiePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.openInputStream(uri)!!.use { input ->
                YtDlpDownloadManager.cookiesFile(context).outputStream().use { input.copyTo(it) }
            }
            hasCookies = true
        }
    }
    if (showSheet) DownloadsSheet(viewModel) { showSheet = false }

    LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, tier = GlassTier.SURFACE) {
        Text("Downloads & yt-dlp", color = AureliaPalette.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Chip("Open Downloads", selected = true) { showSheet = true }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AudioFormat.entries.forEach { f -> Chip(f.label, format == f) { format = f; prefs.format = f } }
        }
        Spacer(Modifier.height(8.dp))
        Chip("Embed metadata: ${if (metadata) "on" else "off"}", metadata) { metadata = !metadata; prefs.metadata = metadata }
        Chip("Embed cover art: ${if (thumbnail) "on" else "off"}", thumbnail) { thumbnail = !thumbnail; prefs.thumbnail = thumbnail }
        Chip("Skip duplicates: ${if (archive) "on" else "off"}", archive) { archive = !archive; prefs.useArchive = archive }
        Chip("Use YTDLnis / Seal instead: ${if (external) "on" else "off"}", external) { external = !external; prefs.external = external }
        Spacer(Modifier.height(8.dp))
        Text("Folder: ${folder?.let { android.net.Uri.parse(it).lastPathSegment } ?: "Music/Aurelia"}",
            color = AureliaPalette.inkSecondary, fontSize = 11.5.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Pick folder") { folderPicker.launch(null) }
            Chip("Default") { prefs.folderUri = null; folder = null }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(if (hasCookies) "Replace cookies.txt" else "Import cookies.txt") { cookiePicker.launch("text/*") }
            if (hasCookies) Chip("Remove") { YtDlpDownloadManager.cookiesFile(context).delete(); hasCookies = false }
        }
        OutlinedTextField(
            value = args, onValueChange = { args = it; prefs.extraArgs = it },
            label = { Text("Extra yt-dlp flags") }, modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Text(if (busy) "Updating…" else version, color = AureliaPalette.inkSecondary, fontSize = 11.5.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Update (Stable)" to false, "Nightly" to true).forEach { (label, nightly) ->
                Chip(label) {
                    if (!busy) scope.launch {
                        busy = true
                        version = YtDlpDownloadManager.update(context, nightly)
                        busy = false
                    }
                }
            }
        }
    }
}
