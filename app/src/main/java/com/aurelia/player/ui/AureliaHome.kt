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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.aurelia.player.data.Track
import com.aurelia.player.ui.glass.GlassTier
import com.aurelia.player.ui.glass.LiquidGlassButton
import com.aurelia.player.ui.glass.LiquidGlassCapsule
import com.aurelia.player.ui.glass.LiquidGlassPanel
import com.aurelia.player.ui.glass.LiquidGlassSectionHeader
import com.aurelia.player.ui.glass.LocalAdaptiveAccent
import java.util.Calendar

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    in 17..20 -> "Good evening"
    else -> "Good night"
}

@Composable
fun HomeScreen(
    viewModel: PlayerViewModel,
    onOpenPlayer: () -> Unit,
    onOpenLibraryTab: (String) -> Unit
) {
    val tracks by viewModel.allTracks.collectAsState()
    val current by viewModel.currentTrack.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val timer by viewModel.sleepMinutes.collectAsState()
    val accent = LocalAdaptiveAccent.current
    val context = LocalContext.current

    var showCustomize by remember { mutableStateOf(false) }
    var showRules by remember { mutableStateOf(false) }

    val hidden = AureliaUiPrefs.hiddenHomeSections
    fun isVisible(s: HomeSection) = s.name !in hidden

    val recentlyPlayed = remember(tracks) {
        tracks.filter { it.lastPlayedAt > 0L }.sortedByDescending { it.lastPlayedAt }.take(12)
    }
    val recentlyAdded = remember(tracks) {
        tracks.sortedByDescending { it.dateAdded }.take(12)
    }
    val dailyMixTracks = remember(tracks) {
        val favs = tracks.filter { it.isFavorite }.shuffled()
        val played = tracks.sortedByDescending { it.playCount }.take(15)
        (favs + played + tracks.shuffled()).distinctBy { it.id }.take(25)
    }
    val topAlbums = remember(tracks) {
        tracks.groupBy { it.album }
            .filter { it.key.isNotBlank() && !it.key.equals("Unknown Album", true) }
            .entries.sortedByDescending { it.value.sumOf { t -> t.playCount } + it.value.size }
            .take(10)
    }
    val topArtists = remember(tracks) {
        tracks.groupBy { it.artist }
            .filter { it.key.isNotBlank() && !it.key.equals("Unknown Artist", true) }
            .entries.sortedByDescending { it.value.sumOf { t -> t.playCount } + it.value.size }
            .take(10)
    }
    val continueTrack = current ?: recentlyPlayed.firstOrNull() ?: tracks.firstOrNull()

    if (showRules) SmartRulesDialog(tracks) { showRules = false }

    if (showCustomize) {
        Dialog(onDismissRequest = { showCustomize = false }) {
            LiquidGlassPanel(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 26.dp,
                contentPadding = PaddingValues(18.dp),
                tier = GlassTier.PROMINENT
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Customize Home", color = AureliaPalette.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Icon(Icons.Rounded.Close, "Close", tint = AureliaPalette.inkSecondary, modifier = Modifier.size(20.dp).clickable { showCustomize = false })
                }
                Spacer(Modifier.height(10.dp))
                HomeSection.entries.forEach { sec ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(sec.label, color = AureliaPalette.inkPrimary, fontSize = 13.5.sp)
                        Switch(
                            checked = isVisible(sec),
                            onCheckedChange = { AureliaUiPrefs.toggleHomeSection(context, sec) }
                        )
                    }
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Greeting & Quick Header Actions
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text(greeting(), color = AureliaPalette.inkPrimary, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp)
                    Text("${tracks.size} songs in your library", color = AureliaPalette.inkSecondary, fontSize = 12.5.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiquidGlassButton(onClick = { onOpenLibraryTab("Songs") }, size = 40.dp) {
                        Icon(Icons.Rounded.Search, "Search", tint = AureliaPalette.inkPrimary, modifier = Modifier.size(20.dp))
                    }
                    LiquidGlassButton(onClick = { showCustomize = true }, size = 40.dp) {
                        Icon(Icons.Rounded.Tune, "Customize home", tint = AureliaPalette.inkPrimary, modifier = Modifier.size(19.dp))
                    }
                }
            }
        }

        // Quick Mixes / Sleep Timer / Rules Row (preserved existing SmartMixes hook)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LiquidGlassCapsule(selected = timer > 0, onClick = { viewModel.cycleSleepTimer() }) {
                    Icon(Icons.Rounded.Bedtime, null, tint = if (timer > 0) accent else AureliaPalette.inkPrimary, modifier = Modifier.size(15.dp))
                    Text(if (timer > 0) "Sleep ${timer}m" else "Sleep", color = AureliaPalette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                LiquidGlassCapsule(selected = false, onClick = { showRules = true }) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = accent, modifier = Modifier.size(15.dp))
                    Text("Smart Rules", color = AureliaPalette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Continue Listening Hero Card
        if (isVisible(HomeSection.CONTINUE_LISTENING) && continueTrack != null) {
            item {
                LiquidGlassPanel(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            viewModel.playTrack(continueTrack, tracks)
                            onOpenPlayer()
                        },
                    cornerRadius = 24.dp,
                    contentPadding = PaddingValues(14.dp),
                    tier = GlassTier.PROMINENT
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        TrackArt(continueTrack, size = 68, corner = 16, elevation = 8)
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (current?.id == continueTrack.id) "NOW PLAYING" else "CONTINUE LISTENING",
                                color = accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(continueTrack.title, color = AureliaPalette.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(continueTrack.artist, color = AureliaPalette.inkSecondary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        LiquidGlassButton(
                            onClick = {
                                if (current?.id == continueTrack.id) viewModel.togglePlayPause()
                                else { viewModel.playTrack(continueTrack, tracks); onOpenPlayer() }
                            },
                            size = 44.dp,
                            highlighted = true
                        ) {
                            Icon(Icons.Rounded.PlayArrow, "Play", tint = Color(0xFF0A1729), modifier = Modifier.size(24.dp))
                        }
                    }
                }
            }
        }

        // Daily Mix & Built-in Smart Mixes (rich artwork collage cards instead of plain text dialogs!)
        if (isVisible(HomeSection.DAILY_MIX) && tracks.isNotEmpty()) {
            item {
                LiquidGlassSectionHeader("Daily Mix & Moods")
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        MixCollageCard(
                            title = "Daily Mix",
                            subtitle = "${dailyMixTracks.size} tracks • Personalized",
                            sampleTracks = dailyMixTracks,
                            onClick = {
                                openedPlaylistMeta = OpenedPlaylistData(
                                    name = "Daily Mix",
                                    tracks = dailyMixTracks,
                                    description = "Your favorites, most played, and fresh discoveries blended for today.",
                                    categoryBadge = "Daily Mix"
                                )
                            }
                        )
                    }
                    buildSmartMixes(tracks).forEach { (mixName, builder) ->
                        item {
                            val built = remember(tracks, mixName) { runCatching { builder() }.getOrDefault(emptyList()) }
                            MixCollageCard(
                                title = mixName,
                                subtitle = "${built.size} tracks • Smart Mix",
                                sampleTracks = built,
                                onClick = {
                                    openedPlaylistMeta = OpenedPlaylistData(
                                        name = mixName,
                                        tracks = builder(),
                                        description = "Live mix curated automatically from your listening stats.",
                                        categoryBadge = "Smart Mix"
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        // Recently Played
        if (isVisible(HomeSection.RECENTLY_PLAYED) && recentlyPlayed.isNotEmpty()) {
            item {
                LiquidGlassSectionHeader("Recently Played", actionLabel = "All Songs", onAction = { onOpenLibraryTab("Songs") })
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(recentlyPlayed, key = { "hp_rp_${it.id}" }) { t ->
                        HomeTrackCard(t) { viewModel.playTrack(t, recentlyPlayed); onOpenPlayer() }
                    }
                }
            }
        }

        // Recently Added
        if (isVisible(HomeSection.RECENTLY_ADDED) && recentlyAdded.isNotEmpty()) {
            item {
                LiquidGlassSectionHeader("Recently Added", actionLabel = "Library", onAction = { onOpenLibraryTab("Songs") })
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(recentlyAdded, key = { "hp_ra_${it.id}" }) { t ->
                        HomeTrackCard(t) { viewModel.playTrack(t, recentlyAdded); onOpenPlayer() }
                    }
                }
            }
        }

        // Favorite Playlists
        if (isVisible(HomeSection.PLAYLISTS) && playlists.isNotEmpty()) {
            item {
                LiquidGlassSectionHeader("Your Playlists", actionLabel = "See All", onAction = { onOpenLibraryTab("Playlists") })
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(playlists.take(10), key = { "hp_pl_${it.id}" }) { pl ->
                        val ids = pl.trackIdsCsv.split(",").mapNotNull { it.toLongOrNull() }.toSet()
                        val plTracks = tracks.filter { it.id in ids }
                        MixCollageCard(
                            title = pl.name,
                            subtitle = "${plTracks.size} tracks • ${pl.category.uppercase()}",
                            sampleTracks = plTracks,
                            onClick = {
                                openedPlaylistMeta = OpenedPlaylistData(
                                    name = pl.name,
                                    tracks = plTracks,
                                    description = pl.description,
                                    categoryBadge = pl.category,
                                    playlistEntity = pl
                                )
                            }
                        )
                    }
                }
            }
        }

        // Recommended Albums
        if (isVisible(HomeSection.ALBUMS) && topAlbums.isNotEmpty()) {
            item {
                LiquidGlassSectionHeader("Recommended Albums", actionLabel = "Albums", onAction = { onOpenLibraryTab("Albums") })
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(topAlbums, key = { "hp_alb_${it.key}" }) { (albName, albTracks) ->
                        AlbumGridCard(
                            albumTitle = albName,
                            artist = albTracks.first().artist,
                            year = albTracks.firstOrNull { it.year > 0 }?.year ?: 0,
                            trackCount = albTracks.size,
                            sampleTrack = albTracks.first(),
                            onClick = { openedAlbum = albName },
                            modifier = Modifier.width(148.dp)
                        )
                    }
                }
            }
        }

        // Favorite Artists
        if (isVisible(HomeSection.ARTISTS) && topArtists.isNotEmpty()) {
            item {
                LiquidGlassSectionHeader("Favorite Artists", actionLabel = "Artists", onAction = { onOpenLibraryTab("Artists") })
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(topArtists, key = { "hp_art_${it.key}" }) { (artName, artTracks) ->
                        ArtistGridCard(
                            artistName = artName,
                            trackCount = artTracks.size,
                            albumCount = artTracks.map { it.album }.distinct().size,
                            sampleTrack = artTracks.first(),
                            onClick = { openedArtist = artName },
                            modifier = Modifier.width(134.dp)
                        )
                    }
                }
            }
        }

        // Quick Library Access Tiles
        if (isVisible(HomeSection.QUICK_ACCESS)) {
            item {
                LiquidGlassSectionHeader("Quick Library Access")
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuickAccessTile(Icons.Rounded.MusicNote, "Songs", "${tracks.size}", Modifier.weight(1f)) { onOpenLibraryTab("Songs") }
                        QuickAccessTile(Icons.Rounded.Album, "Albums", "${topAlbums.size}+", Modifier.weight(1f)) { onOpenLibraryTab("Albums") }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuickAccessTile(Icons.Rounded.Person, "Artists", "${topArtists.size}+", Modifier.weight(1f)) { onOpenLibraryTab("Artists") }
                        QuickAccessTile(Icons.Rounded.QueueMusic, "Playlists", "${playlists.size}", Modifier.weight(1f)) { onOpenLibraryTab("Playlists") }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuickAccessTile(Icons.Rounded.Category, "Genres", "Browse", Modifier.weight(1f)) { onOpenLibraryTab("Genres") }
                        QuickAccessTile(Icons.Rounded.Folder, "Folders", "Browse", Modifier.weight(1f)) { onOpenLibraryTab("Folders") }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(14.dp)) }
    }
}

@Composable
private fun HomeTrackCard(track: Track, onClick: () -> Unit) {
    LiquidGlassPanel(
        modifier = Modifier.width(142.dp).clickable(onClick = onClick),
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(10.dp),
        tier = GlassTier.SURFACE
    ) {
        ResponsiveTrackArt(track = track, corner = 14)
        Spacer(Modifier.height(8.dp))
        Text(track.title, color = AureliaPalette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(track.artist, color = AureliaPalette.inkSecondary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MixCollageCard(
    title: String,
    subtitle: String,
    sampleTracks: List<Track>,
    onClick: () -> Unit
) {
    LiquidGlassPanel(
        modifier = Modifier.width(156.dp).clickable(onClick = onClick),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(10.dp),
        tier = GlassTier.SURFACE
    ) {
        ArtworkCollage(tracks = sampleTracks, corner = 15, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Text(title, color = AureliaPalette.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, color = AureliaPalette.inkTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun QuickAccessTile(
    icon: ImageVector,
    label: String,
    count: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val accent = LocalAdaptiveAccent.current
    LiquidGlassPanel(
        modifier = modifier.clickable(onClick = onClick),
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
        tier = GlassTier.SUBTLE
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = if (lightMode) 0.14f else 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp))
            }
            Column {
                Text(label, color = AureliaPalette.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                Text(count, color = AureliaPalette.inkTertiary, fontSize = 11.sp)
            }
        }
    }
}
