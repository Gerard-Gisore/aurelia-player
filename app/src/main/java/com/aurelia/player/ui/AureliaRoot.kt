package com.aurelia.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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

    var activeTab by remember { mutableStateOf(AppTab.HOME) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }

    BackHandler(enabled = showQueue || showNowPlaying) {
        if (showQueue) showQueue = false else showNowPlaying = false
    }

    CompositionLocalProvider(
        LocalGlassProfile provides profile,
        LocalAdaptiveAccent provides accent
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF050811))
        ) {
            // Smooth ambient artwork-driven background (no hard-edged flat circles!)
            AmbientBackdrop(currentTrack = currentTrack, accent = accent, profile = profile)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                // Screen Body
                Box(modifier = Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = activeTab,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                        label = "tabSwitch"
                    ) { tab ->
                        when (tab) {
                            AppTab.HOME -> HomeScreen(viewModel) { showNowPlaying = true }
                            AppTab.LIBRARY -> LibraryScreen(viewModel) { showNowPlaying = true }
                            AppTab.EQ -> EqualizerScreen(viewModel)
                            AppTab.AI -> AiDjScreen(viewModel) { showNowPlaying = true }
                            AppTab.SETTINGS -> SettingsScreen(viewModel)
                        }
                    }
                }

                // Floating Persistent Mini-Player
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

                // Liquid Glass Floating Navigation Bar
                FloatingGlassNav(
                    activeTab = activeTab,
                    onSelect = { activeTab = it },
                    modifier = Modifier
                        .padding(horizontal = 14.dp)
                        .navigationBarsPadding()
                        .padding(bottom = 8.dp)
                )
            }

            // Full-Screen Immersive Now Playing Overlay (instant native spring transition)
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
                        onOpenQueue = { showQueue = true }
                    )
                }
            }

            // Interactive Queue Sheet
            AnimatedVisibility(
                visible = showQueue,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(tween(200)),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(tween(160))
            ) {
                QueueSheet(viewModel = viewModel, onClose = { showQueue = false })
            }
        }
    }
}

@Composable
private fun AmbientBackdrop(currentTrack: Track?, accent: Color, profile: GlassProfile) {
    val bgBrush = Brush.verticalGradient(
        listOf(
            accent.copy(alpha = 0.24f),
            Color(0xFF0A0F20),
            Color(0xFF050811)
        )
    )
    Box(modifier = Modifier.fillMaxSize().background(bgBrush)) {
        if (currentTrack != null && profile != GlassProfile.PERFORMANCE) {
            AsyncImage(
                model = EmbeddedArtRequest(currentTrack.uri),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(80.dp)
                    .graphicsLayer { alpha = 0.28f }
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0x88060A16), Color(0xCC050811), Color(0xEE04060E))
                        )
                    )
            )
        }
    }
}

@Composable
private fun FloatingGlassNav(
    activeTab: AppTab,
    onSelect: (AppTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalAdaptiveAccent.current
    LiquidGlassPanel(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 28.dp,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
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
                        .clip(RoundedCornerShape(22.dp))
                        .background(if (selected) accent.copy(alpha = 0.20f) else Color.Transparent)
                        .clickable { onSelect(tab) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = tab.label,
                        tint = if (selected) accent else Color.White.copy(alpha = 0.6f),
                        modifier = Modifier.size(21.dp)
                    )
                    Text(
                        text = tab.label,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) accent else Color.White.copy(alpha = 0.6f),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackArt(track: Track, size: Int, corner: Int = 12) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(RoundedCornerShape(corner.dp))
            .background(Color.White.copy(alpha = 0.08f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = LocalAdaptiveAccent.current.copy(alpha = 0.7f),
            modifier = Modifier.size((size * 0.42f).dp)
        )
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
    val accent = LocalAdaptiveAccent.current
    LiquidGlassPanel(
        modifier = modifier.fillMaxWidth().clickable { onExpand() },
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TrackArt(track, size = 44, corner = 12)
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${track.artist} • ${track.mimeType}", color = Color.White.copy(alpha = 0.62f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            LiquidGlassButton(onClick = onToggle, size = 38.dp) {
                Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Color.White)
            }
            LiquidGlassButton(onClick = onNext, size = 36.dp) {
                Icon(Icons.Rounded.SkipNext, null, tint = Color.White.copy(alpha = 0.85f))
            }
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(2.5.dp).clip(CircleShape),
            color = accent,
            trackColor = Color.White.copy(alpha = 0.12f)
        )
    }
}

@Composable
private fun HomeScreen(viewModel: PlayerViewModel, onOpenPlayer: () -> Unit) {
    val tracks by viewModel.tracks.collectAsState()
    val recent = remember(tracks) { tracks.sortedByDescending { it.lastPlayedAt }.take(12) }
    val mostPlayed = remember(tracks) { tracks.sortedByDescending { it.playCount }.take(12) }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Column {
                Text("Aurelia", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                Text("${tracks.size} local tracks • Media3 Native DSP", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
            }
        }

        if (recent.isNotEmpty()) {
            item {
                Text("Recently Added & Played", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(recent, key = { "rec_${it.id}" }) { t ->
                        Column(
                            modifier = Modifier
                                .width(124.dp)
                                .clickable { viewModel.playTrack(t, tracks); onOpenPlayer() }
                        ) {
                            TrackArt(t, size = 124, corner = 18)
                            Spacer(Modifier.height(6.dp))
                            Text(t.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(t.artist, color = Color.White.copy(alpha = 0.58f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        item {
            Text("Library Highlights", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }

        items(mostPlayed.ifEmpty { tracks.take(20) }, key = { "mp_${it.id}" }) { t ->
            TrackRowItem(t, onClick = { viewModel.playTrack(t, tracks); onOpenPlayer() })
        }
    }
}

@Composable
private fun LibraryScreen(viewModel: PlayerViewModel, onOpenPlayer: () -> Unit) {
    val tracks by viewModel.tracks.collectAsState()
    val query by viewModel.searchQuery.collectAsState()
    val sort by viewModel.sortOrder.collectAsState()
    var filter by remember { mutableStateOf("Songs") }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { viewModel.setSearchQuery(it) },
                placeholder = { Text("Search songs, artists, albums...", color = Color.White.copy(alpha = 0.5f)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Color.White.copy(alpha = 0.6f)) },
                singleLine = true,
                shape = RoundedCornerShape(20.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = LocalAdaptiveAccent.current,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedContainerColor = Color.White.copy(alpha = 0.08f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.06f)
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("Songs", "Albums", "Artists", "Folders", "Favorites")) { label ->
                    LiquidGlassCapsule(selected = filter == label, onClick = { filter = label }) {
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
                        Icon(Icons.Rounded.Sort, null, tint = LocalAdaptiveAccent.current, modifier = Modifier.size(14.dp))
                        Text(sort.label, color = Color.White, fontSize = 12.sp)
                    }
                }
            }
        }

        val displayed = remember(tracks, filter) {
            if (filter == "Favorites") tracks.filter { it.isFavorite } else tracks
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(displayed, key = { it.id }) { t ->
                TrackRowItem(t, onClick = { viewModel.playTrack(t, displayed); onOpenPlayer() })
            }
        }
    }
}

@Composable
private fun TrackRowItem(track: Track, onClick: () -> Unit) {
    LiquidGlassPanel(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TrackArt(track, size = 48, corner = 12)
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${track.artist} • ${track.album}", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(formatMs(track.durationMs), color = Color.White.copy(alpha = 0.52f), fontSize = 11.sp)
        }
    }
}

@Composable
private fun NowPlayingSheet(
    track: Track,
    viewModel: PlayerViewModel,
    onClose: () -> Unit,
    onOpenQueue: () -> Unit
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

    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF050811))) {
        AmbientBackdrop(currentTrack = track, accent = accent, profile = LocalGlassProfile.current)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                LiquidGlassButton(onClick = onClose, size = 42.dp) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Close", tint = Color.White)
                }
                Text("${track.mimeType} • ${track.album}", color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
                LiquidGlassButton(onClick = { showLyrics = !showLyrics }, size = 42.dp, highlighted = showLyrics) {
                    Icon(if (showLyrics) Icons.Rounded.Album else Icons.Rounded.Lyrics, "Lyrics", tint = if (showLyrics) Color(0xFF050811) else Color.White)
                }
            }

            Spacer(Modifier.weight(1f))

            if (showLyrics) {
                LiquidGlassPanel(modifier = Modifier.fillMaxWidth().weight(6f), cornerRadius = 26.dp) {
                    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (lyrics.isNotEmpty()) {
                            val activeIdx = lyrics.indexOfLast { pos >= it.timeMs }.coerceAtLeast(0)
                            items(lyrics.size) { i ->
                                val active = i == activeIdx
                                Text(
                                    text = lyrics[i].text,
                                    color = if (active) Color.White else Color.White.copy(alpha = 0.42f),
                                    fontSize = if (active) 22.sp else 18.sp,
                                    fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    modifier = Modifier.clickable { viewModel.seekTo(lyrics[i].timeMs) }
                                )
                            }
                        } else if (!plainLyrics.isNullOrBlank()) {
                            item { Text(plainLyrics!!, color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp, lineHeight = 26.sp) }
                        } else {
                            item { Text("No synced lyrics found for this track yet.", color = Color.White.copy(alpha = 0.6f)) }
                        }
                    }
                }
            } else {
                TrackArt(track, size = 300, corner = 30)
                Spacer(Modifier.height(14.dp))
                // Real audio FFT visualizer bars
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
                                .background(accent.copy(alpha = 0.55f + v * 0.45f))
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(track.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, color = Color.White.copy(alpha = 0.68f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { viewModel.toggleFavorite(track) }) {
                    Icon(
                        if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        "Favorite",
                        tint = if (track.isFavorite) Color(0xFFF472B6) else Color.White
                    )
                }
            }

            Slider(
                value = if (dur > 0) (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else 0f,
                onValueChange = { viewModel.seekTo((it * dur).toLong()) },
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = accent, inactiveTrackColor = Color.White.copy(alpha = 0.18f))
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatMs(pos), color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
                Text(formatMs(dur), color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
            }

            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { viewModel.toggleShuffle() }) {
                    Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (shuffle) accent else Color.White.copy(alpha = 0.55f))
                }
                LiquidGlassButton(onClick = { viewModel.previous() }, size = 54.dp) {
                    Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(30.dp))
                }
                LiquidGlassButton(onClick = { viewModel.togglePlayPause() }, size = 72.dp, highlighted = true) {
                    Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", tint = Color(0xFF050811), modifier = Modifier.size(38.dp))
                }
                LiquidGlassButton(onClick = { viewModel.next() }, size = 54.dp) {
                    Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(30.dp))
                }
                IconButton(onClick = onOpenQueue) {
                    Icon(Icons.Rounded.QueueMusic, "Queue", tint = Color.White.copy(alpha = 0.8f))
                }
            }
        }
    }
}

@Composable
private fun QueueSheet(viewModel: PlayerViewModel, onClose: () -> Unit) {
    val queue by viewModel.queue.collectAsState()
    val current by viewModel.currentTrack.collectAsState()
    Box(modifier = Modifier.fillMaxSize().background(Color(0xEE060914)).statusBarsPadding().navigationBarsPadding()) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Up Next (${queue.size})", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                LiquidGlassButton(onClick = onClose, size = 40.dp) { Icon(Icons.Rounded.Close, "Close", tint = Color.White) }
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(queue, key = { "q_${it.id}" }) { t ->
                    val active = current?.id == t.id
                    LiquidGlassPanel(
                        modifier = Modifier.fillMaxWidth().clickable { viewModel.playTrack(t, queue) },
                        cornerRadius = 16.dp,
                        contentPadding = PaddingValues(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TrackArt(t, size = 40, corner = 10)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(t.title, color = if (active) LocalAdaptiveAccent.current else Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(t.artist, color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, maxLines = 1)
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
    val accent = LocalAdaptiveAccent.current

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            LiquidGlassPanel(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Hardware AudioEffect DSP", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(
                            if (caps.hasEqualizer) "Attached to ExoPlayer session #${caps.attachedSessionId} (${caps.numBands} bands)"
                            else "Play a song to attach hardware DSP",
                            color = accent, fontSize = 11.sp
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
                        Text(label, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, modifier = Modifier.width(56.dp))
                        Slider(
                            value = mb.toFloat(),
                            onValueChange = { v ->
                                val next = eq.bandsMb.toMutableList().apply { this[idx] = v.toInt() }
                                viewModel.updateEq(eq.copy(bandsMb = next, presetName = "Custom"))
                            },
                            valueRange = caps.minMb.toFloat()..caps.maxMb.toFloat(),
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(activeTrackColor = accent, thumbColor = Color.White)
                        )
                        Text("${mb / 100}dB", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, modifier = Modifier.width(42.dp))
                    }
                }
            }
        }
        item {
            LiquidGlassPanel(modifier = Modifier.fillMaxWidth()) {
                Text("Bass Boost", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Slider(value = eq.bassBoostStrength.toFloat(), onValueChange = { viewModel.updateEq(eq.copy(bassBoostStrength = it.toInt())) }, valueRange = 0f..1000f)
                Text("Stereo Virtualizer", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Slider(value = eq.virtualizerStrength.toFloat(), onValueChange = { viewModel.updateEq(eq.copy(virtualizerStrength = it.toInt())) }, valueRange = 0f..1000f)
                Text("Preamp / Loudness", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Slider(value = eq.preampMb.toFloat(), onValueChange = { viewModel.updateEq(eq.copy(preampMb = it.toInt())) }, valueRange = 0f..1200f)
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
            items(
                listOf(
                    "For right now" to "Recommend the best songs from my library for this exact time of day.",
                    "Deep focus" to "Pick calm deep-focus tracks from my library.",
                    "Workout energy" to "Recommend energetic hype songs from my library.",
                    "About this song" to "Tell me the story, vibe, and ideal EQ setting for the currently playing track."
                )
            ) { (label, prompt) ->
                LiquidGlassCapsule(selected = false, onClick = { viewModel.askAi(prompt) }) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = LocalAdaptiveAccent.current, modifier = Modifier.size(14.dp))
                    Text(label, color = Color.White, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(messages, key = { it.id }) { msg ->
                LiquidGlassPanel(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Text(
                        if (msg.isUser) "You" else "Aurelia AI DJ",
                        color = if (msg.isUser) Color.White.copy(alpha = 0.6f) else LocalAdaptiveAccent.current,
                        fontSize = 11.sp, fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(msg.text, color = Color.White, fontSize = 14.sp, lineHeight = 20.sp)
                    if (msg.recommendedIds.isNotEmpty()) {
                        val recTracks = tracks.filter { it.id in msg.recommendedIds }
                        if (recTracks.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            LiquidGlassCapsule(
                                selected = true,
                                onClick = { viewModel.playTrack(recTracks.first(), recTracks); onOpenPlayer() }
                            ) {
                                Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Text("Play ${recTracks.size} Recommended", color = Color.White, fontSize = 12.sp)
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
                placeholder = { Text(if (thinking) "Thinking..." else "Ask AI DJ...", color = Color.White.copy(alpha = 0.5f)) },
                singleLine = true,
                shape = RoundedCornerShape(22.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White),
                modifier = Modifier.weight(1f)
            )
            LiquidGlassButton(onClick = { viewModel.askAi(input); input = "" }, size = 46.dp, highlighted = true) {
                Icon(Icons.Rounded.Send, "Send", tint = Color(0xFF050811))
            }
        }
    }
}

@Composable
private fun SettingsScreen(viewModel: PlayerViewModel) {
    val profile by viewModel.glassProfile.collectAsState()
    val savedKey by viewModel.geminiApiKey.collectAsState()
    val savedModel by viewModel.geminiModel.collectAsState()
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
                Text("Gemini AI DJ (v2.5 Flash)", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = keyDraft,
                    onValueChange = { keyDraft = it },
                    label = { Text("Gemini API Key") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = modelDraft,
                    onValueChange = { modelDraft = it },
                    label = { Text("Model (e.g. gemini-2.5-flash)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                LiquidGlassCapsule(selected = true, onClick = { viewModel.saveGeminiConfig(keyDraft, modelDraft) }) {
                    Text("Save AI Config", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
