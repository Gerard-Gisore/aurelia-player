package com.aurelia.player.ui

import androidx.compose.animation.animateContentSize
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
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aurelia.player.data.PlaylistEntity
import coil.compose.AsyncImage
import com.aurelia.player.data.Track
import com.aurelia.player.media.MetadataEnricher
import com.aurelia.player.media.RelatedArtistItem
import androidx.compose.ui.layout.ContentScale
import com.aurelia.player.ui.glass.GlassTier
import com.aurelia.player.ui.glass.LiquidGlassButton
import com.aurelia.player.ui.glass.LiquidGlassCapsule
import com.aurelia.player.ui.glass.LiquidGlassDivider
import com.aurelia.player.ui.glass.LiquidGlassPanel
import com.aurelia.player.ui.glass.LiquidGlassSectionHeader
import com.aurelia.player.ui.glass.LocalAdaptiveAccent

/**
 * Full-screen Playlist / Daily Mix / Smart Mix experience.
 * Completely replaces the old oversized plain-text dialog.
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
    val current by viewModel.currentTrack.collectAsState()
    val accent = LocalAdaptiveAccent.current
    var filterQuery by remember { mutableStateOf("") }
    var showSearch by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }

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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AureliaPalette.backgroundBase)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            accent.copy(alpha = if (lightMode) 0.22f else 0.30f),
                            Color.Transparent,
                            Color.Transparent
                        )
                    )
                )
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().systemBarsPadding(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
            ) {
                item {
                    // Top Action Bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        LiquidGlassButton(onClick = onClose, size = 40.dp) {
                            Icon(Icons.Rounded.ArrowBack, "Back", tint = AureliaPalette.inkPrimary, modifier = Modifier.size(20.dp))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            LiquidGlassButton(onClick = { showSearch = !showSearch }, size = 40.dp, highlighted = showSearch) {
                                Icon(
                                    if (showSearch) Icons.Rounded.Close else Icons.Rounded.Search,
                                    "Filter",
                                    tint = if (showSearch) Color(0xFF0A1A33) else AureliaPalette.inkPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            Box {
                                LiquidGlassButton(onClick = { showMenu = true }, size = 40.dp) {
                                    Icon(Icons.Rounded.MoreVert, "More", tint = AureliaPalette.inkPrimary, modifier = Modifier.size(19.dp))
                                }
                                DropdownMenu(
                                    expanded = showMenu,
                                    onDismissRequest = { showMenu = false },
                                    containerColor = AureliaPalette.elevatedSheet
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Add all to queue", color = AureliaPalette.inkPrimary) },
                                        leadingIcon = { Icon(Icons.Rounded.PlaylistPlay, null, tint = AureliaPalette.inkPrimary) },
                                        onClick = {
                                            viewModel.enqueueMultiple(displayed, next = false)
                                            showMenu = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Play all next", color = AureliaPalette.inkPrimary) },
                                        leadingIcon = { Icon(Icons.Rounded.QueueMusic, null, tint = AureliaPalette.inkPrimary) },
                                        onClick = {
                                            viewModel.enqueueMultiple(displayed, next = true)
                                            showMenu = false
                                        }
                                    )
                                    if (playlistEntity != null) {
                                        DropdownMenuItem(
                                            text = { Text("Edit playlist", color = AureliaPalette.inkPrimary) },
                                            leadingIcon = { Icon(Icons.Rounded.Edit, null, tint = AureliaPalette.inkPrimary) },
                                            onClick = { showMenu = false; showEditDialog = true }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Delete playlist", color = AureliaPalette.favorite) },
                                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = AureliaPalette.favorite) },
                                            onClick = {
                                                viewModel.deletePlaylist(playlistEntity)
                                                showMenu = false
                                                onClose()
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    // Hero Header Card with 2x2 Artwork Collage
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ArtworkCollage(
                            tracks = list,
                            corner = 26,
                            modifier = Modifier.size(190.dp)
                        )
                        Spacer(Modifier.height(16.dp))
                        if (!categoryBadge.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = if (lightMode) 0.16f else 0.24f))
                                    .padding(horizontal = 10.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = categoryBadge.uppercase(),
                                    color = accent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                        Text(
                            text = name,
                            color = AureliaPalette.inkPrimary,
                            fontSize = 25.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "${list.size} ${if (list.size == 1) "track" else "tracks"} • $totalMin min",
                            color = AureliaPalette.inkSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        if (description.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = description,
                                color = AureliaPalette.inkTertiary,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    // Primary Playback Actions Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LiquidGlassCapsule(
                            selected = true,
                            onClick = {
                                displayed.firstOrNull()?.let { viewModel.playTrack(it, displayed); onClose() }
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) {
                            Spacer(Modifier.weight(1f))
                            Icon(Icons.Rounded.PlayArrow, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(20.dp))
                            Text("Play", color = AureliaPalette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.weight(1f))
                        }
                        LiquidGlassCapsule(
                            selected = false,
                            onClick = {
                                val s = displayed.shuffled()
                                s.firstOrNull()?.let { viewModel.playTrack(it, s); onClose() }
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) {
                            Spacer(Modifier.weight(1f))
                            Icon(Icons.Rounded.Shuffle, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(18.dp))
                            Text("Shuffle", color = AureliaPalette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.weight(1f))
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

                    Spacer(Modifier.height(18.dp))
                }

                if (displayed.isEmpty()) {
                    item {
                        LiquidGlassPanel(
                            modifier = Modifier.fillMaxWidth(),
                            tier = GlassTier.SUBTLE,
                            contentPadding = PaddingValues(24.dp)
                        ) {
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
                            onClick = { viewModel.playTrack(track, displayed) },
                            onSwipeAction = { handleSwipe(track, it) },
                            onMenuClick = { menuTrack = track }
                        )
                        if (idx < displayed.lastIndex) {
                            LiquidGlassDivider(Modifier.padding(start = 70.dp, end = 12.dp))
                        }
                    }
                }

                item { Spacer(Modifier.height(36.dp)) }
            }
        }
    }
}

/**
 * Dedicated Album Detail Screen with cover art, release info, expandable description,
 * artist jump link, and numbered track listing.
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
    val accent = LocalAdaptiveAccent.current
    val first = tracks.firstOrNull()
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AureliaPalette.backgroundBase)
                .background(
                    Brush.verticalGradient(
                        listOf(accent.copy(alpha = if (lightMode) 0.24f else 0.34f), Color.Transparent)
                    )
                )
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().systemBarsPadding(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
            ) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        LiquidGlassButton(onClick = onClose, size = 40.dp) {
                            Icon(Icons.Rounded.ArrowBack, "Back", tint = AureliaPalette.inkPrimary, modifier = Modifier.size(20.dp))
                        }
                        LiquidGlassCapsule(selected = false, onClick = { viewModel.enqueueMultiple(tracks, false) }) {
                            Icon(Icons.Rounded.PlaylistPlay, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(16.dp))
                            Text("Queue All", color = AureliaPalette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (first != null) {
                            TrackArt(first, size = 200, corner = 26, elevation = 16)
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = albumName,
                            color = AureliaPalette.inkPrimary,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center
                        )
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
                    }

                    Spacer(Modifier.height(18.dp))

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LiquidGlassCapsule(
                            selected = true,
                            onClick = { first?.let { viewModel.playTrack(it, tracks) } },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) {
                            Spacer(Modifier.weight(1f))
                            Icon(Icons.Rounded.PlayArrow, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(20.dp))
                            Text("Play Album", color = AureliaPalette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.weight(1f))
                        }
                        LiquidGlassCapsule(
                            selected = false,
                            onClick = { tracks.shuffled().firstOrNull()?.let { viewModel.playTrack(it, tracks.shuffled()) } },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) {
                            Spacer(Modifier.weight(1f))
                            Icon(Icons.Rounded.Shuffle, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(18.dp))
                            Text("Shuffle", color = AureliaPalette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.weight(1f))
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    // Album Description Card (Expandable)
                    if (!loadingAbout && !aboutText.isNullOrBlank() && !aboutText!!.startsWith("No verified Wikipedia")) {
                        LiquidGlassPanel(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize()
                                .clickable { bioExpanded = !bioExpanded },
                            cornerRadius = 20.dp,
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
                            Text("Source: Wikipedia", color = AureliaPalette.inkTertiary, fontSize = 10.5.sp)
                        }
                        Spacer(Modifier.height(18.dp))
                    }

                    LiquidGlassSectionHeader("Tracklist")
                    Spacer(Modifier.height(8.dp))
                }

                itemsIndexed(tracks, key = { idx, t -> "alb_${idx}_${t.id}" }) { idx, track ->
                    TrackRowItem(
                        track = track,
                        isCurrent = track.id == current?.id,
                        showAlbum = false,
                        trackNumber = idx + 1,
                        onClick = { viewModel.playTrack(track, tracks) },
                        onMenuClick = { menuTrack = track }
                    )
                    if (idx < tracks.lastIndex) LiquidGlassDivider(Modifier.padding(start = 42.dp, end = 12.dp))
                }
                item { Spacer(Modifier.height(36.dp)) }
            }
        }
    }
}

/**
 * Dedicated Artist Profile Screen with hero artwork, genres, expandable biography,
 * popular tracks, discography/albums, and related artists from the library.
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
    val current by viewModel.currentTrack.collectAsState()
    val accent = LocalAdaptiveAccent.current
    val artistTracks = remember(allTracks, artistName) { allTracks.filter { it.artist == artistName } }
    val popularTracks = remember(artistTracks) { artistTracks.sortedByDescending { it.playCount }.take(8) }
    val albums = remember(artistTracks) { artistTracks.groupBy { it.album }.entries.sortedByDescending { it.value.firstOrNull()?.year ?: 0 } }
    val genres = remember(artistTracks) {
        artistTracks.map { it.genre }.filter { !MetadataEnricher.isGenericGenre(it) }.distinct().take(4)
    }
    var relatedArtists by remember(artistName) { mutableStateOf<List<RelatedArtistItem>>(emptyList()) }
    var bioText by remember(artistName) { mutableStateOf<String?>(null) }
    var bioExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(artistName) {
        bioText = viewModel.about("$artistName musician")
    }
    LaunchedEffect(artistName) {
        relatedArtists = viewModel.fetchRelatedArtists(artistName)
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AureliaPalette.backgroundBase)
                .background(
                    Brush.verticalGradient(
                        listOf(accent.copy(alpha = if (lightMode) 0.24f else 0.34f), Color.Transparent)
                    )
                )
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().systemBarsPadding(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
            ) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        LiquidGlassButton(onClick = onClose, size = 40.dp) {
                            Icon(Icons.Rounded.ArrowBack, "Back", tint = AureliaPalette.inkPrimary, modifier = Modifier.size(20.dp))
                        }
                    }
                    Spacer(Modifier.height(14.dp))

                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        ResponsiveTrackArt(
                            track = artistTracks.firstOrNull(),
                            isCircular = true,
                            modifier = Modifier.size(164.dp)
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = artistName,
                            color = AureliaPalette.inkPrimary,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "${albums.size} ${if (albums.size == 1) "album" else "albums"} • ${artistTracks.size} tracks",
                            color = AureliaPalette.inkSecondary,
                            fontSize = 13.sp
                        )
                        if (genres.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                genres.forEach { g ->
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(accent.copy(alpha = if (lightMode) 0.14f else 0.22f))
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(g, color = accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LiquidGlassCapsule(
                            selected = true,
                            onClick = { artistTracks.firstOrNull()?.let { viewModel.playTrack(it, artistTracks) } },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) {
                            Spacer(Modifier.weight(1f))
                            Icon(Icons.Rounded.PlayArrow, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(20.dp))
                            Text("Play", color = AureliaPalette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.weight(1f))
                        }
                        LiquidGlassCapsule(
                            selected = false,
                            onClick = { val s = artistTracks.shuffled(); s.firstOrNull()?.let { viewModel.playTrack(it, s) } },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) {
                            Spacer(Modifier.weight(1f))
                            Icon(Icons.Rounded.Shuffle, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(18.dp))
                            Text("Shuffle", color = AureliaPalette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.weight(1f))
                        }
                    }

                    Spacer(Modifier.height(20.dp))

                    // Biography Card
                    val showBio = !bioText.isNullOrBlank() && !bioText!!.startsWith("No verified Wikipedia")
                    if (showBio) {
                        LiquidGlassPanel(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize()
                                .clickable { bioExpanded = !bioExpanded },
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
                            Text("Source: Wikipedia", color = AureliaPalette.inkTertiary, fontSize = 10.5.sp)
                        }
                        Spacer(Modifier.height(20.dp))
                    }

                    // Popular Tracks Header
                    LiquidGlassSectionHeader("Popular Tracks")
                    Spacer(Modifier.height(8.dp))
                }

                itemsIndexed(popularTracks, key = { idx, t -> "pop_${idx}_${t.id}" }) { idx, t ->
                    TrackRowItem(
                        track = t,
                        isCurrent = t.id == current?.id,
                        onClick = { viewModel.playTrack(t, artistTracks) },
                        onMenuClick = { menuTrack = t }
                    )
                    if (idx < popularTracks.lastIndex) LiquidGlassDivider(Modifier.padding(start = 70.dp, end = 12.dp))
                }

                if (albums.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(22.dp))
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

                if (relatedArtists.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(22.dp))
                        LiquidGlassSectionHeader("Related Artists")
                        Spacer(Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(relatedArtists, key = { "rel_${it.name}" }) { rel ->
                                LiquidGlassPanel(
                                    modifier = Modifier
                                        .width(124.dp)
                                        .clickable(enabled = rel.inLibrary) { onOpenArtist(rel.name) },
                                    cornerRadius = 18.dp,
                                    contentPadding = PaddingValues(10.dp),
                                    tier = GlassTier.SURFACE
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        if (!rel.pictureUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = rel.pictureUrl,
                                                contentDescription = rel.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.size(72.dp).clip(CircleShape)
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .size(72.dp)
                                                    .clip(CircleShape)
                                                    .background(accent.copy(alpha = 0.25f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    rel.name.take(1).uppercase(),
                                                    color = AureliaPalette.inkPrimary,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 22.sp
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            rel.name,
                                            color = AureliaPalette.inkPrimary,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center
                                        )
                                        Text(
                                            if (rel.inLibrary) "In Library" else "Similar Artist",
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
 * Full Song Information & File Metadata Sheet (replaces tiny unscrollable overlay box).
 */
@Composable
fun SongInfoSheet(
    track: Track,
    viewModel: PlayerViewModel,
    onClose: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit
) {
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AureliaPalette.backgroundBase)
                .background(
                    Brush.verticalGradient(
                        listOf(accent.copy(alpha = if (lightMode) 0.18f else 0.25f), Color.Transparent)
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 12.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    LiquidGlassButton(onClick = onClose, size = 40.dp) {
                        Icon(Icons.Rounded.ArrowBack, "Back", tint = AureliaPalette.inkPrimary, modifier = Modifier.size(20.dp))
                    }
                    Text("Song Information", color = AureliaPalette.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    LiquidGlassButton(onClick = {
                        viewModel.enrichTrack(track, force = true)
                        viewModel.loadLyricsFor(track, forceRefresh = true)
                    }, size = 40.dp) {
                        Icon(Icons.Rounded.Refresh, "Refresh metadata & lyrics", tint = AureliaPalette.inkPrimary, modifier = Modifier.size(19.dp))
                    }
                }

                Spacer(Modifier.height(18.dp))

                LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 24.dp, tier = GlassTier.SURFACE) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        TrackArt(track, size = 84, corner = 18)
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

                Spacer(Modifier.height(16.dp))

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

/** Clean glass fallback AboutPage keeping existing API signature for compatibility. */
@Composable
fun AboutPage(name: String, query: String, viewModel: PlayerViewModel, onClose: () -> Unit) {
    var text by remember(query) { mutableStateOf("Loading verified details…") }
    LaunchedEffect(query) { text = viewModel.about(query) }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(AureliaPalette.backgroundBase)
                .systemBarsPadding()
                .padding(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LiquidGlassButton(onClick = onClose, size = 40.dp) {
                    Icon(Icons.Rounded.ArrowBack, "Back", tint = AureliaPalette.inkPrimary)
                }
                Text(name, color = AureliaPalette.inkPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(16.dp))
            LiquidGlassPanel(
                modifier = Modifier.fillMaxWidth().weight(1f),
                cornerRadius = 22.dp,
                tier = GlassTier.SUBTLE
            ) {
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
