package com.aurelia.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.aurelia.player.data.GlassProfile
import com.aurelia.player.data.SortOrder
import com.aurelia.player.data.Track
import com.aurelia.player.media.EmbeddedArtRequest
import com.aurelia.player.ui.glass.*
import kotlinx.coroutines.delay
import kotlin.math.max

enum class AppTab(val label: String) {
    HOME("Home"),
    LIBRARY("Library"),
    EQ("EQ"),
    AI("AI DJ"),
    SETTINGS("Settings")
}

private fun formatMs(ms: Long): String {
    val s = max(0L, ms / 1000L)
    return "%d:%02d".format(s / 60L, s % 60L)
}

@Composable
fun AureliaRoot(viewModel: PlayerViewModel) {
    val profile by viewModel.glassProfile.collectAsState()
    val accent by viewModel.adaptiveAccent.collectAsState()
    val currentTrack by viewModel.currentTrack.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val pos by viewModel.positionMs.collectAsState()
    val dur by viewModel.durationMs.collectAsState()

    var showSplash by remember { mutableStateOf(true) }
    var activeTab by remember { mutableStateOf(AppTab.HOME) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var libraryJumpFilter by remember { mutableStateOf<Pair<String, String>?>(null) }

    LaunchedEffect(Unit) {
        delay(1250)
        showSplash = false
    }

    BackHandler(enabled = showQueue || showNowPlaying) {
        if (showQueue) showQueue = false else showNowPlaying = false
    }

    CompositionLocalProvider(
        LocalGlassProfile provides profile,
        LocalAdaptiveAccent provides accent
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF061024))) {
            AmbientBackdrop(currentTrack = currentTrack, accent = accent, profile = profile)

            Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                Box(modifier = Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = activeTab,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                        label = "tabSwitch"
                    ) { tab ->
                        when (tab) {
                            AppTab.HOME -> HomeScreen(viewModel) { showNowPlaying = true }
                            AppTab.LIBRARY -> LibraryScreen(
                                viewModel = viewModel,
                                externalJump = libraryJumpFilter,
                                onConsumeJump = { libraryJumpFilter = null },
                                onOpenPlayer = { showNowPlaying = true }
                            )
                            AppTab.EQ -> EqualizerScreen(viewModel)
                            AppTab.AI -> AiDjScreen(viewModel) { showNowPlaying = true }
                            AppTab.SETTINGS -> SettingsScreen(viewModel)
                        }
                    }
                }

                currentTrack?.let { track ->
                    MiniPlayerBar(
                        track = track,
                        isPlaying = isPlaying,
                        progress = if (dur > 0) pos.toFloat() / dur.toFloat() else 0f,
                        onExpand = { showNowPlaying = true },
                        onToggle = { viewModel.togglePlayPause() },
                        onNext = { viewModel.next() },
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }

                FloatingGlassNav(
                    activeTab = activeTab,
                    onSelect = { activeTab = it },
                    modifier = Modifier.padding(horizontal = 14.dp).navigationBarsPadding().padding(bottom = 8.dp)
                )
            }

            AnimatedVisibility(
                visible = showNowPlaying && currentTrack != null,
                enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(tween(220)),
                exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(tween(180))
            ) {
                currentTrack?.let { track ->
                    NowPlayingSheet(
                        track = track,
                        viewModel = viewModel,
                        onClose = { showNowPlaying = false },
                        onOpenQueue = { showQueue = true },
                        onJumpToArtist = { artist ->
                            showNowPlaying = false
                            activeTab = AppTab.LIBRARY
                            libraryJumpFilter = "Artists" to artist
                        },
                        onJumpToAlbum = { album ->
                            showNowPlaying = false
                            activeTab = AppTab.LIBRARY
                            libraryJumpFilter = "Albums" to album
                        }
                    )
                }
            }

            AnimatedVisibility(
                visible = showQueue,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(tween(200)),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(tween(160))
            ) {
                QueueSheet(viewModel = viewModel, onClose = { showQueue = false })
            }

            // Luminous Liquid Glass Splash Screen
            AnimatedVisibility(
                visible = showSplash,
                exit = fadeOut(tween(420))
            ) {
                GlassSplashOverlay(accent = accent)
            }
        }
    }
}

@Composable
private fun GlassSplashOverlay(accent: Color) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF0A2454), Color(0xFF174E9E), Color(0xFF060E20))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        LiquidGlassPanel(
            cornerRadius = 38.dp,
            contentPadding = PaddingValues(horizontal = 42.dp, vertical = 34.dp),
            luminousBoost = 1.25f
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Color.White.copy(0.95f), accent))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.GraphicEq, null, tint = Color(0xFF0A1D42), modifier = Modifier.size(40.dp))
                }
                Spacer(Modifier.height(16.dp))
                Text("Aurelia", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                Text("LIQUID GLASS AUDIO", color = Color.White.copy(0.75f), fontSize = 11.sp, letterSpacing = 2.4.sp)
            }
        }
    }
}

@Composable
private fun AmbientBackdrop(currentTrack: Track?, accent: Color, profile: GlassProfile) {
    val bgBrush = Brush.linearGradient(
        listOf(
            accent.copy(alpha = 0.55f),
            Color(0xFF123670),
            Color(0xFF07122B)
        )
    )
    Box(modifier = Modifier.fillMaxSize().background(bgBrush)) {
        if (currentTrack != null && profile != GlassProfile.PERFORMANCE) {
            AsyncImage(
                model = EmbeddedArtRequest(currentTrack.uri),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(70.dp).graphicsLayer { alpha = 0.52f }
            )
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color(0x44091B40), Color(0x8808142E), Color(0xCC050C1D)))
                )
            )
        }
    }
}

@Composable
private fun FloatingGlassNav(activeTab: AppTab, onSelect: (AppTab) -> Unit, modifier: Modifier = Modifier) {
    LiquidGlassPanel(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 30.dp,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            AppTab.entries.forEach { tab ->
                val selected = tab == activeTab
                val icon = when (tab) {
                    AppTab.HOME -> Icons.Rounded.Home
                    AppTab.LIBRARY -> Icons.Rounded.LibraryMusic
                    AppTab.EQ -> Icons.Rounded.GraphicEq
                    AppTab.AI -> Icons.Rounded.AutoAwesome
                    AppTab.SETTINGS -> Icons.Rounded.Tune
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (selected) Color.White.copy(alpha = 0.24f) else Color.Transparent)
                        .clickable { onSelect(tab) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(icon, tab.label, tint = if (selected) Color.White else Color.White.copy(0.66f), modifier = Modifier.size(21.dp))
                    Text(tab.label, fontSize = 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = if (selected) Color.White else Color.White.copy(0.66f))
                }
            }
        }
    }
}

@Composable
private fun TrackArt(track: Track, size: Int, corner: Int = 14) {
    Box(
        modifier = Modifier.size(size.dp).clip(RoundedCornerShape(corner.dp)).background(Color.White.copy(0.12f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Rounded.MusicNote, null, tint = Color.White.copy(0.75f), modifier = Modifier.size((size * 0.42f).dp))
        AsyncImage(
            model = EmbeddedArtRequest(track.uri),
            contentDescription = track.album,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun MiniPlayerBar(
    track: Track,
    isPlaying: Boolean,
    progress: Float,
    onExpand: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidGlassPanel(
        modifier = modifier.fillMaxWidth().clickable { onExpand() },
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(10.dp),
        luminousBoost = 1.15f
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TrackArt(track, size = 44, corner = 12)
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${track.artist} • ${track.mimeType}", color = Color.White.copy(0.78f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            LiquidGlassButton(onClick = onToggle, size = 38.dp) {
                Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Color.White)
            }
            LiquidGlassButton(onClick = onNext, size = 36.dp) {
                Icon(Icons.Rounded.SkipNext, null, tint = Color.White)
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Color.White.copy(0.24f))) {
            Box(modifier = Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(Color.White))
        }
    }
}

@Composable
private fun HomeScreen(viewModel: PlayerViewModel, onOpenPlayer: () -> Unit) {
    val tracks by viewModel.tracks.collectAsState()
    val recent = remember(tracks) { tracks.sortedByDescending { it.lastPlayedAt }.take(12) }
    val mostPlayed = remember(tracks) { tracks.sortedByDescending { it.playCount }.take(15) }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Column {
                Text("Aurelia", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                Text("${tracks.size} local tracks • Liquid Glass Audio", color = Color.White.copy(0.76f), fontSize = 13.sp)
            }
        }

        if (recent.isNotEmpty()) {
            item {
                Text("Recently Played & Added", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(recent, key = { "rec_${it.id}" }) { t ->
                        LiquidGlassPanel(
                            modifier = Modifier.width(142.dp).clickable { viewModel.playTrack(t, tracks); onOpenPlayer() },
                            cornerRadius = 22.dp,
                            contentPadding = PaddingValues(10.dp)
                        ) {
                            TrackArt(t, size = 122, corner = 16)
                            Spacer(Modifier.height(8.dp))
                            Text(t.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(t.artist, color = Color.White.copy(0.72f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        item { Text("Library Highlights", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        items(mostPlayed.ifEmpty { tracks.take(20) }, key = { "mp_${it.id}" }) { t ->
            TrackRowItem(t, onClick = { viewModel.playTrack(t, tracks); onOpenPlayer() })
        }
    }
}

@Composable
private fun LibraryScreen(
    viewModel: PlayerViewModel,
    externalJump: Pair<String, String>?,
    onConsumeJump: () -> Unit,
    onOpenPlayer: () -> Unit
) {
    val tracks by viewModel.tracks.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val query by viewModel.searchQuery.collectAsState()
    val sort by viewModel.sortOrder.collectAsState()
    var filter by remember { mutableStateOf("Songs") }
    var selectedGroup by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(externalJump) {
        externalJump?.let { (tab, group) ->
            filter = tab
            selectedGroup = group
            onConsumeJump()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { viewModel.setSearchQuery(it) },
                placeholder = { Text("Search songs, artists, albums...", color = Color.White.copy(0.65f)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Color.White.copy(0.8f)) },
                singleLine = true,
                shape = RoundedCornerShape(22.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.White,
                    unfocusedBorderColor = Color.White.copy(0.38f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedContainerColor = Color.White.copy(0.16f),
                    unfocusedContainerColor = Color.White.copy(0.10f)
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("Songs", "Albums", "Artists", "Genres", "Folders", "Playlists", "Favorites")) { label ->
                    LiquidGlassCapsule(
                        selected = filter == label,
                        onClick = { filter = label; selectedGroup = null }
                    ) {
                        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                item {
                    LiquidGlassCapsule(
                        selected = false,
                        onClick = {
                            val vals = SortOrder.entries
                            viewModel.setSortOrder(vals[(vals.indexOf(sort) + 1) % vals.size])
                        }
                    ) {
                        Icon(Icons.Rounded.Sort, null, tint = Color.White, modifier = Modifier.size(14.dp))
                        Text(sort.label, color = Color.White, fontSize = 12.sp)
                    }
                }
            }
        }

        if (selectedGroup != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { selectedGroup = null }
                ) {
                    Icon(Icons.Rounded.ArrowBack, null, tint = Color.White)
                    Spacer(Modifier.width(6.dp))
                    Text(selectedGroup!!, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
                val groupTracks = tracks.filter {
                    when (filter) {
                        "Albums" -> it.album == selectedGroup
                        "Artists" -> it.artist == selectedGroup
                        "Genres" -> it.genre == selectedGroup
                        "Folders" -> it.folder == selectedGroup
                        else -> true
                    }
                }
                LiquidGlassCapsule(selected = true, onClick = {
                    if (groupTracks.isNotEmpty()) { viewModel.playTrack(groupTracks.first(), groupTracks); onOpenPlayer() }
                }) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(15.dp))
                    Text("Play All", color = Color.White, fontSize = 12.sp)
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when {
                filter == "Playlists" -> {
                    if (playlists.isEmpty()) {
                        item {
                            LiquidGlassPanel(modifier = Modifier.fillMaxWidth()) {
                                Text("No smart playlists yet", color = Color.White, fontWeight = FontWeight.Bold)
                                Text("Open AI DJ and tap Auto-Organize to generate Genre & Mood playlists automatically.", color = Color.White.copy(0.75f), fontSize = 13.sp)
                            }
                        }
                    } else {
                        items(playlists, key = { "pl_${it.id}" }) { pl ->
                            val ids = pl.trackIdsCsv.split(",").mapNotNull { it.toLongOrNull() }.toSet()
                            val plTracks = tracks.filter { it.id in ids }
                            LiquidGlassPanel(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    if (plTracks.isNotEmpty()) { viewModel.playTrack(plTracks.first(), plTracks); onOpenPlayer() }
                                },
                                cornerRadius = 18.dp,
                                contentPadding = PaddingValues(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.QueueMusic, null, tint = Color.White, modifier = Modifier.size(28.dp))
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(pl.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text("${plTracks.size} tracks • ${pl.category.uppercase()}", color = Color.White.copy(0.72f), fontSize = 12.sp)
                                    }
                                    IconButton(onClick = { viewModel.deletePlaylist(pl) }) {
                                        Icon(Icons.Rounded.DeleteOutline, null, tint = Color.White.copy(0.7f))
                                    }
                                }
                            }
                        }
                    }
                }
                selectedGroup == null && filter in listOf("Albums", "Artists", "Genres", "Folders") -> {
                    val grouped = tracks.groupBy {
                        when (filter) {
                            "Albums" -> it.album
                            "Artists" -> it.artist
                            "Genres" -> it.genre
                            else -> it.folder
                        }
                    }.entries.sortedByDescending { it.value.size }

                    items(grouped, key = { "grp_${it.key}" }) { (name, items) ->
                        LiquidGlassPanel(
                            modifier = Modifier.fillMaxWidth().clickable { selectedGroup = name },
                            cornerRadius = 18.dp,
                            contentPadding = PaddingValues(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                TrackArt(items.first(), size = 48, corner = 12)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${items.size} tracks", color = Color.White.copy(0.72f), fontSize = 12.sp)
                                }
                                Icon(Icons.Rounded.ChevronRight, null, tint = Color.White.copy(0.7f))
                            }
                        }
                    }
                }
                else -> {
                    val displayed = tracks.filter {
                        when {
                            filter == "Favorites" -> it.isFavorite
                            selectedGroup != null && filter == "Albums" -> it.album == selectedGroup
                            selectedGroup != null && filter == "Artists" -> it.artist == selectedGroup
                            selectedGroup != null && filter == "Genres" -> it.genre == selectedGroup
                            selectedGroup != null && filter == "Folders" -> it.folder == selectedGroup
                            else -> true
                        }
                    }
                    items(displayed, key = { it.id }) { t ->
                        TrackRowItem(t, onClick = { viewModel.playTrack(t, displayed); onOpenPlayer() })
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackRowItem(track: Track, onClick: () -> Unit) {
    LiquidGlassPanel(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TrackArt(track, size = 48, corner = 12)
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${track.artist} • ${track.album}", color = Color.White.copy(0.72f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(formatMs(track.durationMs), color = Color.White.copy(0.68f), fontSize = 11.sp)
        }
    }
}

@Composable
private fun NowPlayingSheet(
    track: Track,
    viewModel: PlayerViewModel,
    onClose: () -> Unit,
    onOpenQueue: () -> Unit,
    onJumpToArtist: (String) -> Unit,
    onJumpToAlbum: (String) -> Unit
) {
    val isPlaying by viewModel.isPlaying.collectAsState()
    val pos by viewModel.positionMs.collectAsState()
    val dur by viewModel.durationMs.collectAsState()
    val shuffle by viewModel.shuffleEnabled.collectAsState()
    val accent = LocalAdaptiveAccent.current
    val lyrics by viewModel.lyricsLines.collectAsState()
    val plainLyrics by viewModel.plainLyrics.collectAsState()
    val visBands by viewModel.visualizerBands.collectAsState()
    var showLyrics by remember { mutableStateOf(false) }
    var showMeta by remember { mutableStateOf(false) }
    val lyricListState = rememberLazyListState()
    var dragAccum by remember { mutableFloatStateOf(0f) }

    val activeLyricIdx = remember(lyrics, pos) {
        if (lyrics.isEmpty()) -1 else lyrics.indexOfLast { pos >= it.timeMs }.coerceAtLeast(0)
    }

    // TRUE AUTO-SCROLL SYNCED LYRICS
    LaunchedEffect(activeLyricIdx, showLyrics) {
        if (showLyrics && activeLyricIdx >= 0 && lyrics.isNotEmpty()) {
            lyricListState.animateScrollToItem(index = max(0, activeLyricIdx - 2))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF061024))
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { dragAccum = 0f },
                    onVerticalDrag = { _, delta -> dragAccum += delta },
                    onDragEnd = {
                        if (dragAccum > 140f) onClose()          // Poweramp Pull-Down to exit!
                        else if (dragAccum < -140f) onOpenQueue() // Poweramp Pull-Up to Queue!
                    }
                )
            }
    ) {
        AmbientBackdrop(currentTrack = track, accent = accent, profile = LocalGlassProfile.current)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Pull handle indicator
            Box(modifier = Modifier.width(42.dp).height(4.dp).clip(CircleShape).background(Color.White.copy(0.45f)))
            Spacer(Modifier.height(10.dp))

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                LiquidGlassButton(onClick = onClose, size = 40.dp) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Close", tint = Color.White)
                }
                Text(
                    text = track.album,
                    color = Color.White.copy(0.85f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp).clickable { onJumpToAlbum(track.album) }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiquidGlassButton(onClick = { showMeta = true }, size = 40.dp) {
                        Icon(Icons.Rounded.Info, "Metadata", tint = Color.White, modifier = Modifier.size(19.dp))
                    }
                    LiquidGlassButton(onClick = { showLyrics = !showLyrics }, size = 40.dp, highlighted = showLyrics) {
                        Icon(if (showLyrics) Icons.Rounded.Album else Icons.Rounded.Lyrics, "Lyrics", tint = if (showLyrics) Color(0xFF0A1B3D) else Color.White)
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            if (showLyrics) {
                LiquidGlassPanel(
                    modifier = Modifier.fillMaxWidth().weight(6f),
                    cornerRadius = 28.dp,
                    luminousBoost = 1.1f
                ) {
                    LazyColumn(
                        state = lyricListState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(vertical = 28.dp, horizontal = 8.dp)
                    ) {
                        if (lyrics.isNotEmpty()) {
                            items(lyrics.size, key = { "ly_$it" }) { i ->
                                val active = i == activeLyricIdx
                                Text(
                                    text = lyrics[i].text,
                                    color = if (active) Color.White else Color.White.copy(alpha = 0.42f),
                                    fontSize = if (active) 23.sp else 17.sp,
                                    fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    modifier = Modifier.clickable { viewModel.seekTo(lyrics[i].timeMs) }
                                )
                            }
                        } else if (!plainLyrics.isNullOrBlank()) {
                            item { Text(plainLyrics!!, color = Color.White.copy(0.9f), fontSize = 16.sp, lineHeight = 26.sp) }
                        } else {
                            item { Text("No synced lyrics found for this track yet.", color = Color.White.copy(0.75f)) }
                        }
                    }
                }
            } else {
                // Luminous optical glass card matching reference 1000021076.png!
                LiquidGlassPanel(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 32.dp,
                    contentPadding = PaddingValues(20.dp),
                    luminousBoost = 1.2f
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        TrackArt(track, size = 104, corner = 20)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(track.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = track.artist,
                                color = Color.White.copy(0.84f),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable { onJumpToArtist(track.artist) }
                            )
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    // Real audio FFT visualizer
                    Row(
                        modifier = Modifier.fillMaxWidth().height(26.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        visBands.take(24).forEach { v ->
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height((3f + v * 22f).dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.45f + v * 0.55f))
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatMs(pos), color = Color.White.copy(0.9f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Text("-${formatMs(max(0L, dur - pos))}", color = Color.White.copy(0.9f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                    Slider(
                        value = if (dur > 0) (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else 0f,
                        onValueChange = { viewModel.seekTo((it * dur).toLong()) },
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White,
                            inactiveTrackColor = Color.White.copy(alpha = 0.30f)
                        )
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { viewModel.toggleShuffle() }) {
                            Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (shuffle) Color.White else Color.White.copy(0.55f))
                        }
                        IconButton(onClick = { viewModel.previous() }) {
                            Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(34.dp))
                        }
                        IconButton(onClick = { viewModel.togglePlayPause() }) {
                            Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", tint = Color.White, modifier = Modifier.size(40.dp))
                        }
                        IconButton(onClick = { viewModel.next() }) {
                            Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(34.dp))
                        }
                        IconButton(onClick = { viewModel.toggleFavorite(track) }) {
                            Icon(
                                if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                "Favorite",
                                tint = if (track.isFavorite) Color(0xFFFF80AB) else Color.White
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.weight(1f))
            Text("Swipe down to minimize • Swipe up for queue", color = Color.White.copy(0.55f), fontSize = 11.sp)
        }

        if (showMeta) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0x99030714)).clickable { showMeta = false },
                contentAlignment = Alignment.Center
            ) {
                LiquidGlassPanel(modifier = Modifier.fillMaxWidth(0.88f), cornerRadius = 26.dp) {
                    Text("Track Metadata", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Text("Title: ${track.title}", color = Color.White.copy(0.9f), fontSize = 13.sp)
                    Text("Artist: ${track.artist}", color = Color.White.copy(0.9f), fontSize = 13.sp)
                    Text("Album: ${track.album}", color = Color.White.copy(0.9f), fontSize = 13.sp)
                    Text("Genre: ${track.genre}", color = Color.White.copy(0.9f), fontSize = 13.sp)
                    Text("Year: ${if (track.year > 0) track.year else "—"}", color = Color.White.copy(0.9f), fontSize = 13.sp)
                    Text("Format: ${track.mimeType} • ${"%.1f".format(track.sizeBytes / 1048576.0)} MB", color = Color.White.copy(0.9f), fontSize = 13.sp)
                    Text("Folder: ${track.folder}", color = Color.White.copy(0.9f), fontSize = 13.sp)
                    Text("Plays: ${track.playCount}", color = Color.White.copy(0.9f), fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun QueueSheet(viewModel: PlayerViewModel, onClose: () -> Unit) {
    val queue by viewModel.queue.collectAsState()
    val current by viewModel.currentTrack.collectAsState()
    Box(modifier = Modifier.fillMaxSize().background(Color(0xEE07122B)).statusBarsPadding().navigationBarsPadding()) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Up Next (${queue.size})", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                LiquidGlassButton(onClick = onClose, size = 40.dp) { Icon(Icons.Rounded.Close, "Close", tint = Color.White) }
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(queue, key = { idx, t -> "q_${idx}_${t.id}" }) { idx, t ->
                    val active = current?.id == t.id
                    LiquidGlassPanel(
                        modifier = Modifier.fillMaxWidth().clickable { viewModel.playTrack(t, queue) },
                        cornerRadius = 16.dp,
                        contentPadding = PaddingValues(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TrackArt(t, size = 40, corner = 10)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(t.title, color = if (active) Color.White else Color.White.copy(0.85f), fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(t.artist, color = Color.White.copy(0.65f), fontSize = 11.sp, maxLines = 1)
                            }
                            IconButton(onClick = { viewModel.moveQueueItem(idx, idx - 1) }, enabled = idx > 0, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Rounded.ArrowUpward, "Move up", tint = if (idx > 0) Color.White else Color.White.copy(0.25f), modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { viewModel.moveQueueItem(idx, idx + 1) }, enabled = idx < queue.lastIndex, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Rounded.ArrowDownward, "Move down", tint = if (idx < queue.lastIndex) Color.White else Color.White.copy(0.25f), modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { viewModel.removeFromQueue(idx) }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Rounded.Close, "Remove", tint = Color.White.copy(0.65f), modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EqualizerScreen(viewModel: PlayerViewModel) {
    val caps by viewModel.dspCaps.collectAsState()
    val eq by viewModel.eqSettings.collectAsState()

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            LiquidGlassPanel(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Hardware AudioEffect DSP", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(
                            if (caps.hasEqualizer) "Active on ExoPlayer #${caps.attachedSessionId} (${caps.numBands} bands)"
                            else "Play a song to attach hardware DSP",
                            color = Color.White.copy(0.8f), fontSize = 11.sp
                        )
                    }
                    Switch(checked = eq.enabled, onCheckedChange = { viewModel.updateEq(eq.copy(enabled = it)) })
                }
            }
        }
        item {
            LiquidGlassPanel(modifier = Modifier.fillMaxWidth()) {
                eq.bandsMb.forEachIndexed { idx, mb ->
                    val hz = caps.centerFreqHz.getOrNull(idx) ?: 1000
                    val label = if (hz >= 1000) "${hz / 1000}kHz" else "${hz}Hz"
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, color = Color.White, fontSize = 12.sp, modifier = Modifier.width(56.dp))
                        Slider(
                            value = mb.toFloat(),
                            onValueChange = { v ->
                                val next = eq.bandsMb.toMutableList().apply { this[idx] = v.toInt() }
                                viewModel.updateEq(eq.copy(bandsMb = next, presetName = "Custom"))
                            },
                            valueRange = caps.minMb.toFloat()..caps.maxMb.toFloat(),
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(activeTrackColor = Color.White, thumbColor = Color.White)
                        )
                        Text("${mb / 100}dB", color = Color.White.copy(0.75f), fontSize = 11.sp, modifier = Modifier.width(42.dp))
                    }
                }
            }
        }
        item {
            LiquidGlassPanel(modifier = Modifier.fillMaxWidth()) {
                Text("Bass Boost", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Slider(value = eq.bassBoostStrength.toFloat(), onValueChange = { viewModel.updateEq(eq.copy(bassBoostStrength = it.toInt())) }, valueRange = 0f..1000f, colors = SliderDefaults.colors(activeTrackColor = Color.White, thumbColor = Color.White))
                Text("Stereo Virtualizer", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Slider(value = eq.virtualizerStrength.toFloat(), onValueChange = { viewModel.updateEq(eq.copy(virtualizerStrength = it.toInt())) }, valueRange = 0f..1000f, colors = SliderDefaults.colors(activeTrackColor = Color.White, thumbColor = Color.White))
                Text("Preamp / Loudness", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Slider(value = eq.preampMb.toFloat(), onValueChange = { viewModel.updateEq(eq.copy(preampMb = it.toInt())) }, valueRange = 0f..1200f, colors = SliderDefaults.colors(activeTrackColor = Color.White, thumbColor = Color.White))
            }
        }
    }
}

@Composable
private fun AiDjScreen(viewModel: PlayerViewModel, onOpenPlayer: () -> Unit) {
    val messages by viewModel.aiMessages.collectAsState()
    val thinking by viewModel.aiThinking.collectAsState()
    val tracks by viewModel.tracks.collectAsState()
    var input by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                LiquidGlassCapsule(selected = true, onClick = { viewModel.autoOrganizeLibraryWithAi() }) {
                    Icon(Icons.Rounded.Layers, null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Text("Auto-Organize Playlists", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            items(
                listOf(
                    "New Music" to "Recommend 5 great songs outside my library that match my taste and explain why.",
                    "For right now" to "Recommend the best songs from my library for this exact time of day.",
                    "About this song" to "Tell me the story, genre, BPM vibe, and ideal EQ for the currently playing track."
                )
            ) { (label, prompt) ->
                LiquidGlassCapsule(selected = false, onClick = { viewModel.askAi(prompt) }) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Text(label, color = Color.White, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(messages, key = { it.id }) { msg ->
                LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp, contentPadding = PaddingValues(13.dp)) {
                    Text(if (msg.isUser) "You" else "Aurelia AI DJ", color = Color.White.copy(0.72f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(msg.text, color = Color.White, fontSize = 14.sp, lineHeight = 20.sp)
                    if (msg.recommendedIds.isNotEmpty()) {
                        val recTracks = tracks.filter { it.id in msg.recommendedIds }
                        if (recTracks.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                LiquidGlassCapsule(selected = true, onClick = { viewModel.playTrack(recTracks.first(), recTracks); onOpenPlayer() }) {
                                    Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Text("Play ${recTracks.size}", color = Color.White, fontSize = 12.sp)
                                }
                                LiquidGlassCapsule(selected = false, onClick = {
                                    viewModel.createPlaylist(msg.suggestedPlaylistName ?: "AI Pick", recTracks.map { it.id }, "ai")
                                }) {
                                    Icon(Icons.Rounded.BookmarkAdd, null, tint = Color.White, modifier = Modifier.size(15.dp))
                                    Text("Save", color = Color.White, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text(if (thinking) "Thinking..." else "Ask anything about music...", color = Color.White.copy(0.65f)) },
                singleLine = true,
                shape = RoundedCornerShape(22.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = Color.White, unfocusedBorderColor = Color.White.copy(0.35f)),
                modifier = Modifier.weight(1f)
            )
            LiquidGlassButton(onClick = { viewModel.askAi(input); input = "" }, size = 46.dp, highlighted = true) {
                Icon(Icons.Rounded.Send, "Send", tint = Color(0xFF0A1D42))
            }
        }
    }
}

@Composable
private fun SettingsScreen(viewModel: PlayerViewModel) {
    val profile by viewModel.glassProfile.collectAsState()
    val savedKey by viewModel.geminiApiKey.collectAsState()
    val savedModel by viewModel.geminiModel.collectAsState()
    val savedNotice by viewModel.aiSavedNotice.collectAsState()
    var keyDraft by remember(savedKey) { mutableStateOf(savedKey) }
    var modelDraft by remember(savedModel) { mutableStateOf(savedModel) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            LiquidGlassPanel(modifier = Modifier.fillMaxWidth()) {
                Text("Liquid Glass Graphics Profile", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassProfile.entries.forEach { p ->
                        LiquidGlassCapsule(selected = profile == p, onClick = { viewModel.setGlassProfile(p) }) {
                            Text(p.label, color = Color.White, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
        item {
            LiquidGlassPanel(modifier = Modifier.fillMaxWidth()) {
                Text("Gemini AI DJ (Auto-Model Discovery)", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = keyDraft,
                    onValueChange = { keyDraft = it },
                    label = { Text("Gemini API Key", color = Color.White.copy(0.75f)) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = Color.White, unfocusedBorderColor = Color.White.copy(0.35f)),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = modelDraft,
                    onValueChange = { modelDraft = it },
                    label = { Text("Preferred Model (auto-falls back if 404)", color = Color.White.copy(0.75f)) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = Color.White, unfocusedBorderColor = Color.White.copy(0.35f)),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LiquidGlassCapsule(selected = true, onClick = { viewModel.saveGeminiConfig(keyDraft, modelDraft) }) {
                        Text("Save AI Config", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    if (savedNotice) {
                        Text("✓ Saved!", color = Color(0xFF69F0AE), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }
        item {
            val xfSec by viewModel.crossfadeSeconds.collectAsState()
            val rgEnabled by viewModel.replayGainEnabled.collectAsState()
            val rgPreamp by viewModel.replayGainPreampDb.collectAsState()
            LiquidGlassPanel(modifier = Modifier.fillMaxWidth()) {
                Text("Playback Polish (Crossfade & ReplayGain)", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Crossfade", color = Color.White.copy(0.85f), fontSize = 13.sp)
                    Text(if (xfSec == 0) "Off" else "${xfSec}s", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Slider(
                    value = xfSec.toFloat(),
                    onValueChange = { viewModel.setCrossfadeSeconds(it.toInt()) },
                    valueRange = 0f..12f,
                    steps = 11,
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(0.28f))
                )
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("ReplayGain Normalization", color = Color.White.copy(0.85f), fontSize = 13.sp)
                    Switch(checked = rgEnabled, onCheckedChange = { viewModel.setReplayGainEnabled(it) })
                }
                if (rgEnabled) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Preamp", color = Color.White.copy(0.75f), fontSize = 12.sp)
                        Text("${"%.1f".format(rgPreamp)} dB", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = rgPreamp,
                        onValueChange = { viewModel.setReplayGainPreampDb(it) },
                        valueRange = -6f..6f,
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(0.28f))
                    )
                }
            }
        }
    }
}
