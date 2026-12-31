package com.aurelia.player.ui

import com.aurelia.player.ui.glass.liquid3d
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.aurelia.player.data.GlassProfile
import com.aurelia.player.data.PlaylistEntity
import com.aurelia.player.data.Track
import com.aurelia.player.media.EmbeddedArtRequest
import com.aurelia.player.media.ExternalArtistProfile
import com.aurelia.player.media.InternetMusicService
import com.aurelia.player.media.MetadataEnricher
import com.aurelia.player.media.OnlinePlaylistItem
import com.aurelia.player.media.OnlineTrackItem
import com.aurelia.player.media.RelatedArtistItem
import com.aurelia.player.ui.glass.GlassTier
import com.aurelia.player.ui.glass.LiquidGlassButton
import com.aurelia.player.ui.glass.LiquidGlassCapsule
import com.aurelia.player.ui.glass.LiquidGlassDivider
import com.aurelia.player.ui.glass.LiquidGlassPanel
import com.aurelia.player.ui.glass.LiquidGlassSectionHeader
import com.aurelia.player.ui.glass.LocalAdaptiveAccent
import com.aurelia.player.ui.glass.LocalGlassProfile
import java.io.File

/** Sleek centered swipe-down handle replacing bulky back arrows. */
@Composable
private fun SwipeGrabHandle(onClose: () -> Unit) {
    var dragY by remember { mutableFloatStateOf(0f) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { dragY = 0f },
                    onVerticalDrag = { _, d -> dragY += d },
                    onDragEnd = {
                        if (dragY > 56f) onClose()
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
            modifier = Modifier
                .width(44.dp)
                .height(4.5.dp)
                .clip(CircleShape)
                .background(AureliaPalette.inkPrimary.copy(alpha = 0.36f))
        )
    }
}

/** Shared optical backdrop for every detail screen (album art or custom wallpaper + blur). */
@Composable
private fun DetailGlassBackdrop(
    albumTrack: Track? = null,
    remoteArtUrl: String? = null,
    preferAlbumArt: Boolean = false
) {
    val accent = LocalAdaptiveAccent.current
    val profile = LocalGlassProfile.current
    val customPath = AureliaUiPrefs.customBgPath
    val customFile = remember(customPath) { customPath?.let { File(it) }?.takeIf { it.exists() } }
    val blurAmt = AureliaUiPrefs.bgBlurDp.coerceIn(0f, 48f).dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        accent.copy(alpha = if (lightMode) 0.24f else 0.34f),
                        AureliaPalette.backgroundMid,
                        AureliaPalette.backgroundBase
                    )
                )
            )
    ) {
        val useArt = preferAlbumArt && (albumTrack != null || !remoteArtUrl.isNullOrBlank())
        when {
            useArt && profile != GlassProfile.PERFORMANCE -> {
                AsyncImage(
                    model = if (!remoteArtUrl.isNullOrBlank()) remoteArtUrl else EmbeddedArtRequest(albumTrack!!.uri),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur((blurAmt + 26.dp).coerceAtMost(72.dp))
                        .graphicsLayer { alpha = if (lightMode) 0.42f else 0.56f }
                )
            }
            customFile != null -> {
                AsyncImage(
                    model = customFile,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (blurAmt > 0.dp && profile != GlassProfile.PERFORMANCE) Modifier.blur(blurAmt) else Modifier)
                        .graphicsLayer { alpha = if (lightMode) 0.85f else 0.78f }
                )
            }
            albumTrack != null && profile != GlassProfile.PERFORMANCE -> {
                AsyncImage(
                    model = EmbeddedArtRequest(albumTrack.uri),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur((blurAmt + 26.dp).coerceAtMost(78.dp))
                        .graphicsLayer { alpha = if (lightMode) 0.28f else 0.38f }
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            if (lightMode) Color.White.copy(alpha = 0.20f) else Color(0xFF050A16).copy(alpha = 0.26f),
                            if (lightMode) Color.White.copy(alpha = 0.42f) else Color(0xFF050A16).copy(alpha = 0.52f)
                        )
                    )
                )
        )
    }
}

/**
 * Full-screen Playlist / Daily Mix / Smart Mix experience with Optical Liquid Glass & swipe-down dismiss.
 */
@Composable
fun SongListScreen(
    viewModel: PlayerViewModel,
    name: String,
    list: List<Track>,
    onClose: () -> Unit,
    description: String = "",
    categoryBadge: String? = null,
    playlistEntity: PlaylistEntity? = null
) {
    val exportContext = androidx.compose.ui.platform.LocalContext.current
    val current by viewModel.currentTrack.collectAsState()
    val accent = LocalAdaptiveAccent.current
    var filterQuery by remember { mutableStateOf("") }
    var showSearch by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var expandedId by remember { mutableStateOf(0L) }

    val displayed = remember(list, filterQuery) {
        if (filterQuery.isBlank()) list
        else list.filter {
            it.title.contains(filterQuery, true) ||
                it.artist.contains(filterQuery, true) ||
                it.album.contains(filterQuery, true)
        }
    }
    val totalMin = remember(list) { list.sumOf { it.durationMs } / 60_000L }

    fun handleSwipe(t: Track, action: SwipeTrackAction) {
        when (action) {
            SwipeTrackAction.PLAY_NEXT -> viewModel.enqueue(t, true)
            SwipeTrackAction.ADD_QUEUE -> viewModel.enqueue(t, false)
            SwipeTrackAction.FAVORITE -> viewModel.toggleFavorite(t)
            SwipeTrackAction.NONE -> Unit
        }
    }

    if (showEditDialog && playlistEntity != null) {
        PlaylistEditSheet(
            initialName = playlistEntity.name,
            initialDescription = playlistEntity.description,
            confirmLabel = "Save Changes",
            onDismiss = { showEditDialog = false },
            onConfirm = { newName, newDesc ->
                viewModel.updatePlaylist(playlistEntity, newName, newDesc)
                showEditDialog = false
            }
        )
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SheetBox(viewModel, onClose) {
            DetailGlassBackdrop(albumTrack = list.firstOrNull(), preferAlbumArt = false)
            val songListState = androidx.compose.foundation.lazy.rememberLazyListState()
            val searchScope = rememberCoroutineScope()
            LazyColumn(
                state = songListState,
                modifier = Modifier.fillMaxSize().systemBarsPadding(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
            ) {
                item {
                    SwipeGrabHandle(onClose)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            LiquidGlassButton(onClick = { showSearch = !showSearch }, size = 38.dp, highlighted = showSearch) {
                                Icon(
                                    if (showSearch) Icons.Rounded.Close else Icons.Rounded.Search,
                                    "Filter",
                                    tint = if (showSearch) (if (lightMode) Color.White else Color(0xFF0A1A33)) else AureliaPalette.inkPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Box {
                                LiquidGlassButton(onClick = { showMenu = true }, size = 38.dp) {
                                    Icon(Icons.Rounded.MoreVert, "More", tint = AureliaPalette.inkPrimary, modifier = Modifier.size(18.dp))
                                }
                                DropdownMenu(
                                    expanded = showMenu,
                                    onDismissRequest = { showMenu = false },
                                    shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.4.dp, androidx.compose.ui.graphics.Brush.linearGradient(
                                        listOf(Color.White.copy(alpha = 0.75f), Color(0x22FFFFFF), LocalAdaptiveAccent.current))),
                                    containerColor = if (lightMode) Color(0xF2DCEBFF) else Color(0xEE17367A),
                                    modifier = Modifier.liquid3d(22.dp, LocalAdaptiveAccent.current, lightMode, 0.8f, 0f)
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Add all to queue", color = AureliaPalette.inkPrimary) },
                                        leadingIcon = { Icon(Icons.Rounded.PlaylistPlay, null, tint = AureliaPalette.inkPrimary) },
                                        onClick = { viewModel.enqueueMultiple(displayed, next = false); showMenu = false }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Play all next", color = AureliaPalette.inkPrimary) },
                                        leadingIcon = { Icon(Icons.Rounded.QueueMusic, null, tint = AureliaPalette.inkPrimary) },
                                        onClick = { viewModel.enqueueMultiple(displayed, next = true); showMenu = false }
                                    )
                                    if (playlistEntity != null) {
                                        viewModel.playlists.collectAsState().value.filter { it.id != playlistEntity.id }.forEach { other ->
                                            DropdownMenuItem(
                                                text = { Text("Merge in: ${other.name}", color = AureliaPalette.inkPrimary) },
                                                onClick = { viewModel.mergePlaylists(playlistEntity, other); showMenu = false }
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text("Edit playlist", color = AureliaPalette.inkPrimary) },
                                            leadingIcon = { Icon(Icons.Rounded.Edit, null, tint = AureliaPalette.inkPrimary) },
                                            onClick = { showMenu = false; showEditDialog = true }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Export playlist", color = AureliaPalette.inkPrimary) },
                                            onClick = { exportPlaylist(exportContext, playlistEntity.name, list); showMenu = false }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Delete playlist", color = AureliaPalette.favorite) },
                                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = AureliaPalette.favorite) },
                                            onClick = { viewModel.deletePlaylist(playlistEntity); showMenu = false; onClose() }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    LiquidGlassPanel(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 40.dp,
                        contentPadding = PaddingValues(18.dp),
                        tier = GlassTier.PROMINENT
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            ArtworkCollage(tracks = list, corner = 24, modifier = Modifier.size(174.dp))
                            Spacer(Modifier.height(14.dp))
                            if (!categoryBadge.isNullOrBlank()) {
                                LiquidGlassCapsule(selected = true, onClick = {}, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 3.dp)) {
                                    Text(categoryBadge.uppercase(), color = AureliaPalette.inkPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                                }
                                Spacer(Modifier.height(6.dp))
                            }
                            Text(
                                text = name,
                                color = AureliaPalette.inkPrimary,
                                fontSize = 23.sp,
                                fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "${list.size} ${if (list.size == 1) "track" else "tracks"} • $totalMin min",
                                color = AureliaPalette.inkSecondary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                            if (description.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = description,
                                    color = AureliaPalette.inkTertiary,
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                LiquidGlassCapsule(
                                    selected = true,
                                    onClick = { displayed.firstOrNull()?.let { viewModel.playTrack(it, displayed, replace = true) } },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(vertical = 11.dp)
                                ) {
                                    Spacer(Modifier.weight(1f))
                                    Icon(Icons.Rounded.PlayArrow, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(20.dp))
                                    Text("Play", color = AureliaPalette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.weight(1f))
                                }
                                LiquidGlassCapsule(
                                    selected = false,
                                    onClick = { val s = displayed.shuffled(); s.firstOrNull()?.let { viewModel.playTrack(it, s, replace = true) } },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(vertical = 11.dp)
                                ) {
                                    Spacer(Modifier.weight(1f))
                                    Icon(Icons.Rounded.Shuffle, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(18.dp))
                                    Text("Shuffle", color = AureliaPalette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    if (showSearch) {
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = filterQuery,
                            onValueChange = { filterQuery = it },
                            placeholder = { Text("Filter tracks in this list…", color = AureliaPalette.inkTertiary) },
                            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = AureliaPalette.inkSecondary) },
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = accent,
                                unfocusedBorderColor = AureliaPalette.divider,
                                focusedTextColor = AureliaPalette.inkPrimary,
                                unfocusedTextColor = AureliaPalette.inkPrimary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                }

                item { SectionAbout(viewModel, list) }
                if (displayed.isEmpty()) {
                    item {
                        LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), tier = GlassTier.SUBTLE, contentPadding = PaddingValues(24.dp)) {
                            Text(
                                text = if (filterQuery.isBlank()) "No tracks in this playlist yet." else "No tracks match \"$filterQuery\".",
                                color = AureliaPalette.inkSecondary,
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                } else {
                    itemsIndexed(displayed, key = { idx, t -> "sl_${idx}_${t.id}" }) { idx, track ->
                        TrackRowItem(
                            track = track,
                            isCurrent = track.id == current?.id,
                            onClick = { if (expandedId != track.id) expandedId = track.id else viewModel.playTrack(track, displayed) },
                            onSwipeAction = { handleSwipe(track, it) },
                            onMenuClick = { menuTrack = track }
                        )
                        androidx.compose.animation.AnimatedVisibility(visible = expandedId == track.id) {
                            RowActions(viewModel, track) { viewModel.playTrack(track, displayed) }
                        }
                        if (idx < displayed.lastIndex) LiquidGlassDivider(Modifier.padding(start = 70.dp, end = 12.dp))
                    }
                }
                if (playlistEntity != null) item { PendingSongs(viewModel, playlistEntity.name) }
                item { SectionExtras(viewModel, list) }
                item { Spacer(Modifier.height(36.dp)) }
            }
            if (songListState.firstVisibleItemIndex > 0 && songListState.lastScrolledBackward) {
                Box(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 12.dp)) {
                    LiquidGlassCapsule(selected = true, onClick = {
                        showSearch = true
                        searchScope.launch { songListState.animateScrollToItem(0) }
                    }) { Text("Search this list", color = AureliaPalette.inkPrimary, fontWeight = FontWeight.Bold) }
                }
            }
            if (playlistEntity != null) {
                var adding by remember { mutableStateOf(false) }
                if (adding) AddSongsSheet(viewModel, playlistEntity) { adding = false }
                Box(Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
                    LiquidGlassCapsule(selected = true, onClick = { adding = true }) {
                        Text("+ Add songs", color = AureliaPalette.inkPrimary, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/**
 * Online Playlist Viewer for the Home "Internet" section (local play or yt-dlp download).
 */
@Composable
fun OnlinePlaylistScreen(
    playlist: OnlinePlaylistItem,
    viewModel: PlayerViewModel,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val accent = LocalAdaptiveAccent.current
    var tracks by remember(playlist.id) { mutableStateOf<List<OnlineTrackItem>>(emptyList()) }
    var loading by remember(playlist.id) { mutableStateOf(true) }

    LaunchedEffect(playlist.id) {
        loading = true
        tracks = viewModel.fetchOnlinePlaylistTracks(playlist.id)
        loading = false
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SheetBox(viewModel, onClose) {
            DetailGlassBackdrop(remoteArtUrl = playlist.artworkUrl, preferAlbumArt = true)
            LazyColumn(
                modifier = Modifier.fillMaxSize().systemBarsPadding(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    SwipeGrabHandle(onClose)
                    Spacer(Modifier.height(8.dp))
                    LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 26.dp, tier = GlassTier.SURFACE) {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            if (!playlist.artworkUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = playlist.artworkUrl,
                                    contentDescription = playlist.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(168.dp).clip(RoundedCornerShape(22.dp))
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(playlist.title, color = AureliaPalette.inkPrimary, fontSize = 22.sp, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                            Text("${playlist.subtitle} • ${playlist.trackCount} tracks", color = AureliaPalette.inkSecondary, fontSize = 12.5.sp)
                            Text("Tap a song to play locally or download via yt-dlp", color = AureliaPalette.inkTertiary, fontSize = 11.sp)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                if (loading) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = accent)
                        }
                    }
                } else {
                    itemsIndexed(tracks, key = { idx, t -> "opl_${idx}_${t.id}" }) { _, ot ->
                        val local = viewModel.findLocalMatch(ot.artist, ot.title)
                        OnlineTrackGlassRow(
                            item = ot,
                            inLibrary = local != null,
                            onClick = {
                                if (local != null) menuTrack = local
                                else InternetMusicService.openInYtDlp(context, ot.artist, ot.title)
                            }
                        )
                    }
                }
                item { Spacer(Modifier.height(36.dp)) }
            }
        }
    }
}

/**
 * Shared glass row for online / similar / external artist tracks.
 */
@Composable
fun OnlineTrackGlassRow(
    item: OnlineTrackItem,
    inLibrary: Boolean,
    onClick: () -> Unit
) {
    val spotifyContext = androidx.compose.ui.platform.LocalContext.current
    fun openSpotify() {
        val link = android.net.Uri.parse("https://open.spotify.com/search/" + android.net.Uri.encode("${item.artist} ${item.title}"))
        // Ask the Spotify app to play this exact title and artist; search is only the fallback.
        val play = android.content.Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .setPackage("com.spotify.music")
            .putExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS, android.provider.MediaStore.Audio.Media.ENTRY_CONTENT_TYPE)
            .putExtra(android.provider.MediaStore.EXTRA_MEDIA_TITLE, item.title)
            .putExtra(android.provider.MediaStore.EXTRA_MEDIA_ARTIST, item.artist)
            .putExtra(android.app.SearchManager.QUERY, "${item.title} ${item.artist}")
        runCatching { spotifyContext.startActivity(play) }.onFailure {
            runCatching { spotifyContext.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, link)) }
        }
    }
    val downloads by com.aurelia.player.media.YtDlpDownloadManager.tasks.collectAsState()
    val task = downloads.firstOrNull { it.label == "${item.artist} - ${item.title}" }
    val busy = task != null && task.status != com.aurelia.player.media.DownloadStatus.FAILED &&
        task.status != com.aurelia.player.media.DownloadStatus.DONE
    val accent = LocalAdaptiveAccent.current
    LiquidGlassPanel(
        // Tapping the row only listens; downloading happens from the download button alone.
        modifier = Modifier.fillMaxWidth().clickable { if (inLibrary) onClick() else openSpotify() },
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(10.dp),
        tier = GlassTier.SUBTLE
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!item.artworkUrl.isNullOrBlank()) {
                AsyncImage(
                    model = item.artworkUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                )
            } else {
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(accent.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = AureliaPalette.inkPrimary)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(item.title, color = AureliaPalette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${item.artist}${if (inLibrary) " • In Library" else " • Tap to listen"}",
                    color = if (inLibrary) accent else AureliaPalette.inkSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            LiquidGlassButton(onClick = onClick, size = 34.dp) {
                Icon(
                    if (inLibrary) Icons.Rounded.PlayArrow else Icons.Rounded.Download,
                    if (inLibrary) "Play" else "Download via yt-dlp",
                    tint = AureliaPalette.inkPrimary,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
        if (!inLibrary) {
            var previewInApp by remember(item.id) { mutableStateOf(false) }
            Text("♫ Preview in app", color = readableAccent(Color(0xFF5CE08A)), fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { previewInApp = true }.padding(vertical = 4.dp))
            if (previewInApp) {
                InAppMediaDialog(
                    item = item,
                    initialVideoMode = false,
                    onDismiss = { previewInApp = false }
                )
            }
        }
        if (task != null && !inLibrary) {
            Text("${task.status.name.lowercase()} ${task.percent.toInt()}%", color = AureliaPalette.inkSecondary, fontSize = 11.sp)
            androidx.compose.material3.LinearProgressIndicator(progress = { task.percent / 100f }, modifier = Modifier.fillMaxWidth())
        }
    }
}

/**
 * Dedicated Album Detail Screen using the ALBUM COVER as the live blurred Liquid Glass background!
 */
@Composable
fun AlbumDetailScreen(
    albumName: String,
    tracks: List<Track>,
    viewModel: PlayerViewModel,
    onClose: () -> Unit,
    onOpenArtist: (String) -> Unit
) {
    val current by viewModel.currentTrack.collectAsState()
    val enrichedMap by viewModel.enrichedMeta.collectAsState()
    val accent = LocalAdaptiveAccent.current
    val first = tracks.firstOrNull()
    val remoteArt = first?.let { enrichedMap[it.id]?.artworkUrl }
    val artistName = first?.artist ?: "Unknown Artist"
    val year = tracks.map { it.year }.firstOrNull { it > 0 } ?: 0
    val genre = tracks.map { it.genre }.firstOrNull { !MetadataEnricher.isGenericGenre(it) }
    val totalMin = tracks.sumOf { it.durationMs } / 60_000L

    var aboutText by remember(albumName, artistName) { mutableStateOf<String?>(null) }
    var loadingAbout by remember(albumName, artistName) { mutableStateOf(true) }
    var bioExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(albumName, artistName) {
        loadingAbout = true
        aboutText = viewModel.about("$albumName | $artistName album")
        loadingAbout = false
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SheetBox(viewModel, onClose) {
            // Album cover used as the background inside the Album section!
            DetailGlassBackdrop(albumTrack = first, remoteArtUrl = remoteArt, preferAlbumArt = true)
            LazyColumn(
                modifier = Modifier.fillMaxSize().systemBarsPadding(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
            ) {
                item {
                    SwipeGrabHandle(onClose)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        LiquidGlassCapsule(selected = false, onClick = { viewModel.enqueueMultiple(tracks, false) }) {
                            Icon(Icons.Rounded.PlaylistPlay, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(16.dp))
                            Text("Queue All", color = AureliaPalette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 40.dp, tier = GlassTier.PROMINENT) {
                        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            if (!remoteArt.isNullOrBlank()) {
                                AsyncImage(
                                    model = remoteArt,
                                    contentDescription = albumName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(192.dp).clip(RoundedCornerShape(24.dp))
                                )
                            } else if (first != null) {
                                TrackArt(first, size = 192, corner = 24, elevation = 14)
                            }
                            Spacer(Modifier.height(14.dp))
                            Text(albumName, color = AureliaPalette.inkPrimary, fontSize = 23.sp, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "$artistName  ›",
                                color = accent,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onOpenArtist(artistName) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                            val metaParts = buildList {
                                if (year > 0) add(year.toString())
                                if (!genre.isNullOrBlank()) add(genre)
                                add("${tracks.size} tracks")
                                add("$totalMin min")
                            }.joinToString(" • ")
                            Text(metaParts, color = AureliaPalette.inkTertiary, fontSize = 12.sp)
                            Spacer(Modifier.height(14.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                LiquidGlassCapsule(
                                    selected = true,
                                    onClick = { first?.let { viewModel.playTrack(it, tracks, replace = true) } },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(vertical = 11.dp)
                                ) {
                                    Spacer(Modifier.weight(1f))
                                    Icon(Icons.Rounded.PlayArrow, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(20.dp))
                                    Text("Play Album", color = AureliaPalette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.weight(1f))
                                }
                                LiquidGlassCapsule(
                                    selected = false,
                                    onClick = { val s = tracks.shuffled(); s.firstOrNull()?.let { viewModel.playTrack(it, s, replace = true) } },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(vertical = 11.dp)
                                ) {
                                    Spacer(Modifier.weight(1f))
                                    Icon(Icons.Rounded.Shuffle, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(18.dp))
                                    Text("Shuffle", color = AureliaPalette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    if (!loadingAbout && !aboutText.isNullOrBlank() && !aboutText!!.startsWith("No verified Wikipedia")) {
                        LiquidGlassPanel(
                            modifier = Modifier.fillMaxWidth().animateContentSize().clickable { bioExpanded = !bioExpanded },
                            cornerRadius = 22.dp,
                            tier = GlassTier.SUBTLE
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("About this Album", color = AureliaPalette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text(if (bioExpanded) "Show less" else "Read more", color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = aboutText!!.replace("\n\nSource: Wikipedia", ""),
                                color = AureliaPalette.inkSecondary,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                maxLines = if (bioExpanded) Int.MAX_VALUE else 4,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(6.dp))
                            Text("Source: Wikipedia (saved offline)", color = AureliaPalette.inkTertiary, fontSize = 10.5.sp)
                        }
                        Spacer(Modifier.height(16.dp))
                    }

                    LiquidGlassSectionHeader("Tracklist")
                    Spacer(Modifier.height(8.dp))
                }

                itemsIndexed(tracks, key = { idx, t -> "alb_${idx}_${t.id}" }) { idx, track ->
                    LiquidGlassPanel(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        cornerRadius = 18.dp,
                        contentPadding = PaddingValues(4.dp),
                        tier = GlassTier.SUBTLE
                    ) {
                        TrackRowItem(
                            track = track,
                            isCurrent = track.id == current?.id,
                            showAlbum = false,
                            trackNumber = idx + 1,
                            onClick = { if (revealedSong != track.id) revealedSong = track.id else viewModel.playTrack(track, tracks) },
                            onMenuClick = { menuTrack = track }
                        )
                        if (revealedSong == track.id) RowActions(viewModel, track) { viewModel.playTrack(track, tracks) }
                    }
                }
                item { Spacer(Modifier.height(18.dp)); RelatedAlbumsRow(artistName, viewModel) }
                item { Spacer(Modifier.height(12.dp)); SectionExtras(viewModel, tracks) }
                item { Spacer(Modifier.height(36.dp)) }
            }
        }
    }
}

/**
 * Dedicated Artist Profile Screen — works for BOTH local library artists AND external similar artists!
 */
@Composable
fun ArtistDetailScreen(
    artistName: String,
    allTracks: List<Track>,
    viewModel: PlayerViewModel,
    onClose: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit
) {
    val context = LocalContext.current
    val current by viewModel.currentTrack.collectAsState()
    val accent = LocalAdaptiveAccent.current
    val artistTracks = remember(allTracks, artistName) { allTracks.filter { it.artist == artistName } }
    val popularTracks = remember(artistTracks) { artistTracks.sortedByDescending { it.playCount }.take(8) }
    val albums = remember(artistTracks) { artistTracks.groupBy { it.album }.entries.sortedByDescending { it.value.firstOrNull()?.year ?: 0 } }
    val genres = remember(artistTracks) {
        artistTracks.map { it.genre }.filter { !MetadataEnricher.isGenericGenre(it) }.distinct().take(4)
    }

    var relatedArtists by remember(artistName) { mutableStateOf<List<RelatedArtistItem>>(emptyList()) }
    var externalProfile by remember(artistName) { mutableStateOf<ExternalArtistProfile?>(null) }
    var bioText by remember(artistName) { mutableStateOf<String?>(null) }
    var bioExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(artistName) { bioText = viewModel.about("$artistName musician") }
    val photoContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    var savedPhoto by remember(artistName) { mutableStateOf<String?>(null) }
    LaunchedEffect(artistName) {
        savedPhoto = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.aurelia.player.media.ArtStore.artistPhoto(photoContext, artistName)?.absolutePath
        }
    }
    LaunchedEffect(artistName) { relatedArtists = viewModel.fetchRelatedArtists(artistName) }
    LaunchedEffect(artistName) { externalProfile = viewModel.fetchExternalArtistProfile(artistName) }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SheetBox(viewModel, onClose) {
            DetailGlassBackdrop(
                albumTrack = artistTracks.firstOrNull(),
                remoteArtUrl = savedPhoto ?: externalProfile?.pictureUrl,
                preferAlbumArt = false
            )
            LazyColumn(
                modifier = Modifier.fillMaxSize().systemBarsPadding(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
            ) {
                item {
                    SwipeGrabHandle(onClose)
                    Spacer(Modifier.height(8.dp))

                    LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 40.dp, tier = GlassTier.PROMINENT) {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(148.dp).clip(CircleShape)) {
                                ResponsiveTrackArt(track = artistTracks.firstOrNull(), isCircular = true, modifier = Modifier.fillMaxSize())
                                ArtistPhoto(artistName, Modifier.fillMaxSize())
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(artistName, color = AureliaPalette.inkPrimary, fontSize = 26.sp, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (artistTracks.isNotEmpty()) "${albums.size} ${if (albums.size == 1) "album" else "albums"} • ${artistTracks.size} tracks in library"
                                       else "Recommended Online Artist",
                                color = AureliaPalette.inkSecondary,
                                fontSize = 12.5.sp
                            )
                            if (genres.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    genres.forEach { g ->
                                        LiquidGlassCapsule(
                                            selected = true,
                                            onClick = {
                                                val gTracks = allTracks.filter { it.genre.equals(g, ignoreCase = true) }
                                                onClose()
                                                openedList = g to gTracks
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 3.dp)
                                        ) {
                                            Text(g, color = AureliaPalette.inkPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                            if (artistTracks.isNotEmpty()) {
                                Spacer(Modifier.height(14.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    LiquidGlassCapsule(
                                        selected = true,
                                        onClick = { artistTracks.firstOrNull()?.let { viewModel.playTrack(it, artistTracks, replace = true) } },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(vertical = 11.dp)
                                    ) {
                                        Spacer(Modifier.weight(1f))
                                        Icon(Icons.Rounded.PlayArrow, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(20.dp))
                                        Text("Play", color = AureliaPalette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.weight(1f))
                                    }
                                    LiquidGlassCapsule(
                                        selected = false,
                                        onClick = { val s = artistTracks.shuffled(); s.firstOrNull()?.let { viewModel.playTrack(it, s, replace = true) } },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(vertical = 11.dp)
                                    ) {
                                        Spacer(Modifier.weight(1f))
                                        Icon(Icons.Rounded.Shuffle, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(18.dp))
                                        Text("Shuffle", color = AureliaPalette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    val showBio = !bioText.isNullOrBlank() && !bioText!!.startsWith("No verified Wikipedia")
                    if (showBio) {
                        LiquidGlassPanel(
                            modifier = Modifier.fillMaxWidth().animateContentSize().clickable { bioExpanded = !bioExpanded },
                            cornerRadius = 22.dp,
                            tier = GlassTier.SUBTLE
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Biography", color = AureliaPalette.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                Text(if (bioExpanded) "Less" else "Read more", color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = bioText!!.replace("\n\nSource: Wikipedia", ""),
                                color = AureliaPalette.inkSecondary,
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp,
                                maxLines = if (bioExpanded) Int.MAX_VALUE else 5,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(6.dp))
                            Text("Source: Wikipedia (saved offline)", color = AureliaPalette.inkTertiary, fontSize = 10.5.sp)
                        }
                        Spacer(Modifier.height(18.dp))
                    }
                }

                if (popularTracks.isNotEmpty()) {
                    item {
                        LiquidGlassSectionHeader("In Your Library")
                        Spacer(Modifier.height(8.dp))
                    }
                    itemsIndexed(popularTracks, key = { idx, t -> "pop_${idx}_${t.id}" }) { idx, t ->
                        LiquidGlassPanel(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            cornerRadius = 18.dp,
                            contentPadding = PaddingValues(4.dp),
                            tier = GlassTier.SUBTLE
                        ) {
                            TrackRowItem(
                                track = t,
                                isCurrent = t.id == current?.id,
                                onClick = { if (revealedSong != t.id) revealedSong = t.id else viewModel.playTrack(t, artistTracks) },
                                onMenuClick = { menuTrack = t }
                            )
                            if (revealedSong == t.id) RowActions(viewModel, t) { viewModel.playTrack(t, artistTracks) }
                        }
                    }
                }

                val topOnline = externalProfile?.topSongs.orEmpty()
                if (topOnline.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(18.dp))
                        LiquidGlassSectionHeader("Top Recommended Songs")
                        Spacer(Modifier.height(8.dp))
                    }
                    itemsIndexed(topOnline, key = { idx, t -> "top_${idx}_${t.id}" }) { _, ot ->
                        val local = viewModel.findLocalMatch(ot.artist, ot.title)
                        Box(Modifier.padding(vertical = 3.dp)) {
                            OnlineTrackGlassRow(
                                item = ot,
                                inLibrary = local != null,
                                onClick = {
                                    if (local != null) menuTrack = local
                                    else InternetMusicService.openInYtDlp(context, ot.artist, ot.title)
                                }
                            )
                        }
                    }
                }

                if (albums.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(20.dp))
                        LiquidGlassSectionHeader("Discography")
                        Spacer(Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(albums, key = { "disc_${it.key}" }) { (albName, albTracks) ->
                                AlbumGridCard(
                                    albumTitle = albName,
                                    artist = artistName,
                                    year = albTracks.firstOrNull { it.year > 0 }?.year ?: 0,
                                    trackCount = albTracks.size,
                                    sampleTrack = albTracks.first(),
                                    onClick = { onOpenAlbum(albName) },
                                    modifier = Modifier.width(148.dp)
                                )
                            }
                        }
                    }
                }

                item {
                    val online by viewModel.isOnline.collectAsState()
                    Spacer(Modifier.height(18.dp))
                    if (!online) LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), tier = GlassTier.SURFACE) {
                        Text("Connect to the internet to view this artist's recommended top songs.", color = AureliaPalette.inkPrimary, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    RelatedAlbumsRow(artistName, viewModel)
                }
                if (relatedArtists.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(20.dp))
                        LiquidGlassSectionHeader("Similar Artists")
                        Spacer(Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(relatedArtists, key = { "rel_${it.name}" }) { rel ->
                                LiquidGlassPanel(
                                    modifier = Modifier
                                        .width(124.dp)
                                        .clickable { onOpenArtist(rel.name) },
                                    cornerRadius = 18.dp,
                                    contentPadding = PaddingValues(10.dp),
                                    tier = GlassTier.SURFACE
                                ) {
                                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Box(
                                            Modifier.size(72.dp).clip(CircleShape).background(accent.copy(alpha = 0.25f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(rel.name.take(1).uppercase(), color = AureliaPalette.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                                            ArtistPhoto(rel.name, Modifier.fillMaxSize())
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Text(rel.name, color = AureliaPalette.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                                        Text(
                                            if (rel.inLibrary) "In Library" else "Explore Songs",
                                            color = if (rel.inLibrary) accent else AureliaPalette.inkTertiary,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(36.dp)) }
            }
        }
    }
}

/**
 * Full Song Information, File Metadata & Similar Songs Sheet (Optical Liquid Glass + album bg + yt-dlp).
 */
@Composable
fun SongInfoSheet(
    track: Track,
    viewModel: PlayerViewModel,
    onClose: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit
) {
    val context = LocalContext.current
    val accent = LocalAdaptiveAccent.current
    val enrichedMap by viewModel.enrichedMeta.collectAsState()
    val enrichedForTrack = enrichedMap[track.id]
    var details by remember(track.id) { mutableStateOf<TrackFileDetails?>(null) }

    LaunchedEffect(track.id, enrichedForTrack) {
        details = viewModel.extractFullMetadata(track)
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SheetBox(viewModel, onClose) {
            DetailGlassBackdrop(albumTrack = track, remoteArtUrl = enrichedForTrack?.artworkUrl, preferAlbumArt = true)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 6.dp)
            ) {
                SwipeGrabHandle(onClose)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Song Information", color = AureliaPalette.inkPrimary, fontSize = 19.sp, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold)
                    LiquidGlassButton(onClick = {
                        viewModel.enrichTrack(track, force = true)
                        viewModel.loadLyricsFor(track, forceRefresh = true)
                    }, size = 38.dp) {
                        Icon(Icons.Rounded.Refresh, "Refresh metadata & lyrics", tint = AureliaPalette.inkPrimary, modifier = Modifier.size(18.dp))
                    }
                }

                Spacer(Modifier.height(14.dp))

                LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 24.dp, tier = GlassTier.SURFACE) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (!enrichedForTrack?.artworkUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = enrichedForTrack?.artworkUrl,
                                contentDescription = track.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(84.dp).clip(RoundedCornerShape(18.dp))
                            )
                        } else {
                            TrackArt(track, size = 84, corner = 18)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(track.title, color = AureliaPalette.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                            Spacer(Modifier.height(2.dp))
                            Text(track.artist, color = accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                                modifier = Modifier.clickable { onOpenArtist(track.artist) })
                            Text(track.album, color = AureliaPalette.inkSecondary, fontSize = 12.5.sp, maxLines = 1,
                                modifier = Modifier.clickable { onOpenAlbum(track.album) })
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                val d = details
                LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, tier = GlassTier.SUBTLE) {
                    MetaRow("Title", track.title)
                    MetaRow("Artist", track.artist)
                    MetaRow("Album", track.album)
                    d?.albumArtist?.let { MetaRow("Album Artist", it) }
                    d?.composer?.let { MetaRow("Composer", it) }
                    MetaRow("Genre", d?.genre?.ifBlank { track.genre } ?: track.genre)
                    MetaRow("Release Year", if ((d?.year ?: track.year) > 0) (d?.year ?: track.year).toString() else "Not embedded")
                    d?.trackNumber?.let { MetaRow("Track #", it) }
                    MetaRow("Duration", formatDuration(track.durationMs))
                    MetaRow("Lyrics Status", when {
                        d == null -> "Checking…"
                        d.hasEmbeddedLyrics -> "Embedded in file"
                        !d.lyricsSource.isNullOrBlank() -> "Available (${d.lyricsSource})"
                        else -> "No embedded lyrics detected"
                    })
                }

                Spacer(Modifier.height(14.dp))

                LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, tier = GlassTier.SUBTLE) {
                    Text("Audio File", color = AureliaPalette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    MetaRow("Format", track.mimeType)
                    d?.bitrateKbps?.let { MetaRow("Bitrate", "$it kbps") }
                    d?.sampleRateHz?.let { MetaRow("Sample Rate", "${it / 1000.0} kHz") }
                    MetaRow("File Size", "%.2f MB".format(track.sizeBytes / 1048576.0))
                    MetaRow("Folder", track.folder)
                    MetaRow("Play Count", "${track.playCount} plays")
                }

                var editing by remember { mutableStateOf(false) }
                if (editing) TagEditorSheet(viewModel, track) { editing = false }
                Spacer(Modifier.height(12.dp))
                LiquidGlassCapsule(selected = false, onClick = { editing = true }) {
                    Text("Edit tags", color = AureliaPalette.inkPrimary, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LiquidGlassCapsule(
                        selected = false,
                        onClick = { onOpenArtist(track.artist) },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 11.dp)
                    ) {
                        Spacer(Modifier.weight(1f))
                        Icon(Icons.Rounded.Info, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(16.dp))
                        Text("Artist Bio", color = AureliaPalette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                    }
                    LiquidGlassCapsule(
                        selected = false,
                        onClick = { onOpenAlbum(track.album) },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 11.dp)
                    ) {
                        Spacer(Modifier.weight(1f))
                        Text("Open Album", color = AureliaPalette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(30.dp))
            }
        }
    }
}

@Composable
private fun MetaRow(label: String, value: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, color = AureliaPalette.inkTertiary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        Text(value.ifBlank { "—" }, color = AureliaPalette.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
    }
    LiquidGlassDivider()
}

@Composable
fun AboutPage(name: String, query: String, viewModel: PlayerViewModel, onClose: () -> Unit) {
    var text by remember(query) { mutableStateOf("Loading verified details…") }
    LaunchedEffect(query) { text = viewModel.about(query) }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SheetBox(viewModel, onClose) {
            DetailGlassBackdrop()
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(18.dp)) {
                SwipeGrabHandle(onClose)
                Spacer(Modifier.height(6.dp))
                Text(name, color = AureliaPalette.inkPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(14.dp))
                LiquidGlassPanel(modifier = Modifier.fillMaxWidth().weight(1f), cornerRadius = 22.dp, tier = GlassTier.SUBTLE) {
                    Text(
                        text = text,
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        color = AureliaPalette.inkSecondary,
                        fontSize = 15.sp,
                        lineHeight = 23.sp
                    )
                }
            }
        }
    }
}
