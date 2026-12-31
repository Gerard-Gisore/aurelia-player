package com.aurelia.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.aurelia.player.data.PlaylistEntity
import com.aurelia.player.data.Track
import com.aurelia.player.ui.components.LiquidGlassCard
import com.aurelia.player.ui.components.liquidTouchRipple

/**
 * 3D refractive Liquid Glass Playlists screen for AureliaLockActivity.
 * Tapping a playlist opens its detail sheet with Play All, Shuffle, Play Next, and Add to Queue
 * (never immediately hijacks playback on a single accidental tap).
 */
@Composable
fun LockPlaylistsScreen(
    viewModel: PlayerViewModel,
    playlists: List<PlaylistEntity>,
    allTracks: List<Track>,
    onClose: () -> Unit
) {
    val byId = remember(allTracks) { allTracks.associateBy { it.id } }
    var openedPlaylist by remember { mutableStateOf<PlaylistEntity?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AureliaPalette.backgroundBase)
            .statusBarsPadding()
    ) {
        val currentList = openedPlaylist
        if (currentList == null) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Playlists",
                        color = AureliaPalette.inkPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    LiquidGlassCard(
                        modifier = Modifier.liquidTouchRipple(onClick = onClose),
                        cornerRadius = 16.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.Close, "Close", tint = AureliaPalette.inkPrimary, modifier = Modifier.size(16.dp))
                            Text("Player", color = AureliaPalette.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 96.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(playlists, key = { "${it.id}_${it.name}" }) { list ->
                        val songs = remember(list.trackIdsCsv, byId) {
                            list.trackIdsCsv.split(",").mapNotNull { byId[it.toLongOrNull()] }
                        }
                        LiquidGlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .liquidTouchRipple(onClick = { openedPlaylist = list }),
                            cornerRadius = 20.dp
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0x286FA8FF)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.QueueMusic,
                                        null,
                                        tint = AureliaPalette.inkPrimary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        list.name,
                                        color = AureliaPalette.inkPrimary,
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${songs.size} song${if (songs.size == 1) "" else "s"}",
                                        color = AureliaPalette.inkSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                                Icon(
                                    Icons.Rounded.ChevronRight,
                                    "Open playlist",
                                    tint = AureliaPalette.inkSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        } else {
            val songs = remember(currentList.trackIdsCsv, byId) {
                currentList.trackIdsCsv.split(",").mapNotNull { byId[it.toLongOrNull()] }
            }
            SongListScreen(
                viewModel = viewModel,
                name = currentList.name,
                list = songs,
                onClose = { openedPlaylist = null },
                description = currentList.description,
                categoryBadge = currentList.category,
                playlistEntity = currentList
            )
        }
    }
}

/**
 * 3D Liquid Glass Sleep Timer dialog rendered inside AureliaLockActivity when sleepSheetRequest is true.
 */
@Composable
fun LockSleepTimerDialog(
    sleepMinutes: Int,
    onStartTimer: (Int) -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf(10, 15, 30, 45, 60, 90)
    Dialog(onDismissRequest = onDismiss) {
        LiquidGlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 26.dp) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.NightsStay, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(20.dp))
                        Text("Sleep Timer", color = AureliaPalette.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    Icon(
                        Icons.Rounded.Close,
                        "Close",
                        tint = AureliaPalette.inkSecondary,
                        modifier = Modifier.size(20.dp).clickable { onDismiss() }
                    )
                }

                if (sleepMinutes > 0) {
                    Text(
                        "Currently stopping in $sleepMinutes min",
                        color = AureliaPalette.inkSecondary,
                        fontSize = 12.5.sp
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.chunked(3).forEach { row ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { min ->
                                LiquidGlassCard(
                                    modifier = Modifier
                                        .weight(1f)
                                        .liquidTouchRipple(onClick = {
                                            onStartTimer(min)
                                            onDismiss()
                                        }),
                                    cornerRadius = 14.dp
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("${min}m", color = AureliaPalette.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                if (sleepMinutes > 0) {
                    LiquidGlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidTouchRipple(onClick = {
                                onCancel()
                                onDismiss()
                            }),
                        cornerRadius = 16.dp
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Turn Off Timer", color = Color(0xFFFF6B6B), fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                        }
                    }
                }
            }
        }
    }
}
