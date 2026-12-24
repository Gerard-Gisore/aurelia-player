package com.aurelia.player.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aurelia.player.media.AudioDownloadFormat
import com.aurelia.player.media.DownloadStatus
import com.aurelia.player.media.DownloadTask
import com.aurelia.player.ui.glass.*
import kotlin.math.roundToInt

/** Transparent optical Liquid Glass in-app YouTube Music Downloads sheet. */
@Composable
fun AureliaDownloadsSheet(
    viewModel: PlayerViewModel,
    onClose: () -> Unit
) {
    val tasks by viewModel.downloadTasks.collectAsState()
    val engineStatus by viewModel.ytDlpEngineStatus.collectAsState()
    val updating by viewModel.ytDlpUpdating.collectAsState()
    val accent = LocalAdaptiveAccent.current
    var urlInput by remember { mutableStateOf("") }
    var dragY by remember { mutableFloatStateOf(0f) }
    val smoothY by animateFloatAsState(dragY, spring(stiffness = Spring.StiffnessMediumLow), label = "dlDrag")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99040A16))
            .offset { IntOffset(0, smoothY.roundToInt().coerceAtLeast(0)) }
    ) {
        LiquidGlassPanel(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            cornerRadius = 30.dp,
            contentPadding = PaddingValues(14.dp),
            tier = GlassTier.PROMINENT
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { dragY = 0f },
                            onVerticalDrag = { _, d -> dragY = (dragY + d).coerceAtLeast(0f) },
                            onDragEnd = {
                                if (dragY > 140f) onClose()
                                dragY = 0f
                            },
                            onDragCancel = { dragY = 0f }
                        )
                    }
                    .clickable(onClick = onClose)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .width(46.dp)
                        .height(4.5.dp)
                        .clip(CircleShape)
                        .background(AureliaPalette.inkPrimary.copy(alpha = 0.42f))
                )
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Downloads", color = AureliaPalette.inkPrimary, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
                    Text(engineStatus, color = AureliaPalette.inkSecondary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LiquidGlassCapsule(selected = false, onClick = { if (!updating) viewModel.updateYtDlpEngine(true) }) {
                        Text(if (updating) "Updating…" else "Update", color = AureliaPalette.inkPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (tasks.isNotEmpty()) {
                        LiquidGlassCapsule(selected = false, onClick = { viewModel.clearFinishedDownloads() }) {
                            Text("Clear", color = AureliaPalette.inkSecondary, fontSize = 11.5.sp)
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    placeholder = { Text("Paste YouTube Music URL or song name…", color = AureliaPalette.inkTertiary, fontSize = 12.5.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accent,
                        unfocusedBorderColor = AureliaPalette.divider,
                        focusedTextColor = AureliaPalette.inkPrimary,
                        unfocusedTextColor = AureliaPalette.inkPrimary
                    ),
                    modifier = Modifier.weight(1f)
                )
                LiquidGlassButton(
                    onClick = {
                        val q = urlInput.trim()
                        if (q.isNotBlank()) {
                            if (q.startsWith("http://") || q.startsWith("https://")) {
                                viewModel.downloadUrlInApp(q)
                            } else {
                                viewModel.downloadSongInApp("", q)
                            }
                            urlInput = ""
                        }
                    },
                    size = 46.dp,
                    highlighted = true
                ) {
                    Icon(Icons.Rounded.Download, "Download", tint = Color(0xFF0A1729), modifier = Modifier.size(21.dp))
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                "Format: ${AudioDownloadFormat.values().firstOrNull { it.name == AureliaUiPrefs.dlFormat }?.label ?: "Original"} • Saved to Music/${AureliaUiPrefs.dlFolderName}",
                color = AureliaPalette.inkTertiary,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(8.dp))
            LiquidGlassDivider()
            Spacer(Modifier.height(8.dp))

            if (tasks.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.CloudDownload, null, tint = accent.copy(alpha = 0.7f), modifier = Modifier.size(44.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("No downloads yet", color = AureliaPalette.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("Tap any missing song or paste a YouTube Music link above.", color = AureliaPalette.inkSecondary, fontSize = 12.sp)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(tasks, key = { it.id }) { task ->
                        DownloadTaskRow(
                            task = task,
                            accent = accent,
                            onCancel = { viewModel.cancelDownload(task.id) },
                            onRetry = { viewModel.retryDownload(task.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadTaskRow(
    task: DownloadTask,
    accent: Color,
    onCancel: () -> Unit,
    onRetry: () -> Unit
) {
    LiquidGlassPanel(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(12.dp),
        tier = GlassTier.SUBTLE
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(
                imageVector = when (task.status) {
                    DownloadStatus.COMPLETED -> Icons.Rounded.CheckCircle
                    DownloadStatus.FAILED -> Icons.Rounded.ErrorOutline
                    DownloadStatus.CANCELLED -> Icons.Rounded.Cancel
                    else -> Icons.Rounded.Downloading
                },
                contentDescription = null,
                tint = when (task.status) {
                    DownloadStatus.COMPLETED -> Color(0xFF4ADE80)
                    DownloadStatus.FAILED -> Color(0xFFF87171)
                    else -> accent
                },
                modifier = Modifier.size(22.dp)
            )
            Column(Modifier.weight(1f)) {
                Text(task.title, color = AureliaPalette.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${task.artist} • ${task.format.label} • ${task.status.name.lowercase().replaceFirstChar { it.uppercase() }}",
                    color = AureliaPalette.inkSecondary,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
            when (task.status) {
                DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED, DownloadStatus.CONVERTING -> {
                    IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, "Cancel", tint = AureliaPalette.inkSecondary, modifier = Modifier.size(18.dp))
                    }
                }
                DownloadStatus.FAILED, DownloadStatus.CANCELLED -> {
                    IconButton(onClick = onRetry, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Refresh, "Retry", tint = accent, modifier = Modifier.size(18.dp))
                    }
                }
                else -> {}
            }
        }
        if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.CONVERTING) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { (task.progressPct / 100f).coerceIn(0f, 1f) },
                color = accent,
                trackColor = AureliaPalette.inkPrimary.copy(alpha = 0.14f),
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape)
            )
            if (task.speedText.isNotBlank() || task.etaText.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text("${task.speedText} ${if (task.etaText.isNotBlank()) "• ETA ${task.etaText}" else ""}".trim(), color = AureliaPalette.inkTertiary, fontSize = 10.5.sp)
            }
        }
        if (!task.errorLog.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(task.errorLog, color = Color(0xFFFCA5A5), fontSize = 10.5.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}
