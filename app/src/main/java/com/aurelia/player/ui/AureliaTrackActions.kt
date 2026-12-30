package com.aurelia.player.ui

import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.aurelia.player.data.PlaylistEntity
import com.aurelia.player.data.Track
import com.aurelia.player.ui.glass.GlassTier
import com.aurelia.player.ui.glass.LiquidGlassCapsule
import com.aurelia.player.ui.glass.LiquidGlassDivider
import com.aurelia.player.ui.glass.LiquidGlassPanel
import com.aurelia.player.ui.glass.LocalAdaptiveAccent

data class OpenedPlaylistData(
    val name: String,
    val tracks: List<Track>,
    val description: String = "",
    val categoryBadge: String? = null,
    val playlistEntity: PlaylistEntity? = null
)

var menuTrack by mutableStateOf<Track?>(null)
var openedList by mutableStateOf<Pair<String, List<Track>>?>(null)
var openedPlaylistMeta by mutableStateOf<OpenedPlaylistData?>(null)
var openedAlbum by mutableStateOf<String?>(null)
var openedArtist by mutableStateOf<String?>(null)
var openedSongInfo by mutableStateOf<Track?>(null)

/** Swipe left for the next song, right for the previous one. */
fun Modifier.swipeSkip(viewModel: PlayerViewModel): Modifier = pointerInput(Unit) {
    var total = 0f
    detectHorizontalDragGestures(
        onDragStart = { total = 0f },
        onDragEnd = {
            if (total < -110f) viewModel.next()
            else if (total > 110f) viewModel.previous()
        }
    ) { _, amount -> total += amount }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackMenu(viewModel: PlayerViewModel) {
    val allTracks by viewModel.allTracks.collectAsState()
    val accent = LocalAdaptiveAccent.current

    // Dedicated full-screen views driven by global state
    // Page history: closing a detail page returns to the one before it, not straight to the tab.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val history = mutableListOf<List<Any?>>()
        var last = listOf<Any?>(null, null, null, null)
        androidx.compose.runtime.snapshotFlow { listOf<Any?>(openedPlaylistMeta, openedList, openedAlbum, openedArtist) }.collect { now ->
            if (now == last) return@collect
            val closing = now.indices.all { now[it] == null || now[it] == last[it] }
            if (closing && history.isNotEmpty()) {
                last = history.removeAt(history.lastIndex)
                @Suppress("UNCHECKED_CAST")
                run {
                    openedPlaylistMeta = last[0] as OpenedPlaylistData?
                    openedList = last[1] as Pair<String, List<Track>>?
                    openedAlbum = last[2] as String?
                    openedArtist = last[3] as String?
                }
            } else {
                if (!closing && last.any { it != null }) history.add(last)
                last = now
            }
        }
    }
    openedPlaylistMeta?.let { meta ->
        SongListScreen(
            viewModel = viewModel,
            name = meta.name,
            list = meta.tracks,
            description = meta.description,
            categoryBadge = meta.categoryBadge,
            playlistEntity = meta.playlistEntity,
            onClose = { openedPlaylistMeta = null }
        )
    }
    openedList?.let { (name, list) ->
        SongListScreen(viewModel = viewModel, name = name, list = list, onClose = { openedList = null })
    }
    openedAlbum?.let { alb ->
        val albTracks = remember(allTracks, alb) { allTracks.filter { it.album == alb } }
        AlbumDetailScreen(
            albumName = alb,
            tracks = albTracks,
            viewModel = viewModel,
            onClose = { openedAlbum = null },
            onOpenArtist = { artist -> openedAlbum = null; openedArtist = artist }
        )
    }
    openedArtist?.let { art ->
        ArtistDetailScreen(
            artistName = art,
            allTracks = allTracks,
            viewModel = viewModel,
            onClose = { openedArtist = null },
            onOpenAlbum = { album -> openedArtist = null; openedAlbum = album },
            onOpenArtist = { nextArt -> openedArtist = nextArt }
        )
    }
    openedSongInfo?.let { infoTrack ->
        SongInfoSheet(
            track = infoTrack,
            viewModel = viewModel,
            onClose = { openedSongInfo = null },
            onOpenAlbum = { alb -> openedSongInfo = null; openedAlbum = alb },
            onOpenArtist = { art -> openedSongInfo = null; openedArtist = art }
        )
    }

    val delete = rememberDeleteFromDevice(viewModel)
    val track = menuTrack ?: return
    val playlists by viewModel.playlists.collectAsState()
    var showCreatePlaylist by remember { mutableStateOf(false) }

    if (showCreatePlaylist) {
        PlaylistEditSheet(
            initialName = "${track.title} Mix",
            initialDescription = "Started from ${track.artist}",
            confirmLabel = "Create & Add",
            onDismiss = { showCreatePlaylist = false },
            onConfirm = { name, desc ->
                viewModel.createPlaylist(name, listOf(track.id), "user", desc)
                showCreatePlaylist = false
                menuTrack = null
            }
        )
    }

    fun done(action: () -> Unit) {
        action()
        menuTrack = null
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { menuTrack = null },
        sheetState = sheetState,
        containerColor = Color.Transparent,
        scrimColor = Color(0x88040914),
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
    ) {
        LiquidGlassPanel(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
                .padding(bottom = 14.dp),
            cornerRadius = 30.dp,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            tier = GlassTier.PROMINENT
        ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
                .verticalScroll(rememberScrollState())
        ) {
            // Track preview header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
            ) {
                TrackArt(track, size = 54, corner = 14)
                Column(Modifier.weight(1f)) {
                    Text(
                        track.title,
                        color = AureliaPalette.inkPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${track.artist} • ${track.album}",
                        color = AureliaPalette.inkSecondary,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            LiquidGlassDivider()
            Spacer(Modifier.height(6.dp))

            SheetActionRow(Icons.Rounded.PlayArrow, "Play now") { done { val q = viewModel.queue.value; if (q.any { it.id == track.id }) viewModel.playTrack(track, q) else viewModel.playTrack(track) } }
            SheetActionRow(Icons.Rounded.PlaylistPlay, "Play next") { done { viewModel.enqueue(track, true); AureliaNotices.success("Playing next: ${track.title}") } }
            SheetActionRow(Icons.Rounded.QueueMusic, "Add to queue") { done { viewModel.enqueue(track, false); AureliaNotices.success("Added to queue: ${track.title}") } }
            Spacer(Modifier.height(8.dp))
            SkipDurationSettingCard()
            Spacer(Modifier.height(6.dp))
            SheetActionRow(
                if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                if (track.isFavorite) "Remove from favorites" else "Add to favorites",
                tint = if (track.isFavorite) AureliaPalette.favorite else AureliaPalette.inkPrimary
            ) { done { viewModel.toggleFavorite(track) } }
            SheetActionRow(Icons.Rounded.Close, "Delete from device") { delete(track) }
            SheetActionRow(Icons.Rounded.Info, "Song information & metadata") { done { openedSongInfo = track } }
            SheetActionRow(Icons.Rounded.Person, "Go to artist") { done { openedArtist = track.artist } }
            SheetActionRow(Icons.Rounded.Album, "Go to album") { done { openedAlbum = track.album } }

            Spacer(Modifier.height(8.dp))
            LiquidGlassDivider()
            Spacer(Modifier.height(10.dp))

            Text(
                "Add to Playlist",
                color = AureliaPalette.inkTertiary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
            )
            SheetActionRow(Icons.Rounded.Add, "New playlist with this song", tint = accent) {
                showCreatePlaylist = true
            }
            playlists.forEach { pl ->
                SheetActionRow(Icons.Rounded.PlaylistAdd, pl.name) {
                    done { viewModel.addToPlaylist(pl, track) }
                }
            }
        }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color = AureliaPalette.inkPrimary,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(21.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Clean glass modal for creating or editing a playlist. */
@Composable
fun PlaylistEditSheet(
    initialName: String,
    initialDescription: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String, description: String) -> Unit
) {
    val accent = LocalAdaptiveAccent.current
    var name by remember { mutableStateOf(initialName) }
    var desc by remember { mutableStateOf(initialDescription) }

    Dialog(onDismissRequest = onDismiss) {
        LiquidGlassPanel(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 26.dp,
            contentPadding = PaddingValues(20.dp),
            tier = GlassTier.PROMINENT
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    if (confirmLabel.contains("Create")) "New Playlist" else "Edit Playlist",
                    color = AureliaPalette.inkPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Icon(Icons.Rounded.Close, "Close", tint = AureliaPalette.inkSecondary, modifier = Modifier.size(20.dp).clickable(onClick = onDismiss))
            }
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Playlist name", color = AureliaPalette.inkSecondary) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accent,
                    unfocusedBorderColor = AureliaPalette.divider,
                    focusedTextColor = AureliaPalette.inkPrimary,
                    unfocusedTextColor = AureliaPalette.inkPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = desc,
                onValueChange = { desc = it },
                label = { Text("Description (optional)", color = AureliaPalette.inkSecondary) },
                maxLines = 3,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accent,
                    unfocusedBorderColor = AureliaPalette.divider,
                    focusedTextColor = AureliaPalette.inkPrimary,
                    unfocusedTextColor = AureliaPalette.inkPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                LiquidGlassCapsule(selected = false, onClick = onDismiss) {
                    Text("Cancel", color = AureliaPalette.inkSecondary, fontSize = 13.sp)
                }
                Spacer(Modifier.width(8.dp))
                LiquidGlassCapsule(
                    selected = true,
                    onClick = { if (name.isNotBlank()) onConfirm(name.trim(), desc.trim()) }
                ) {
                    Text(confirmLabel, color = AureliaPalette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** The song whose options are open; a second tap on it plays. */
var revealedSong by mutableStateOf(0L)
