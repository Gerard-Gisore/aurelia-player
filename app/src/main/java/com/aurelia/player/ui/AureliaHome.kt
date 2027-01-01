package com.aurelia.player.ui

import androidx.compose.foundation.combinedClickable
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
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.ui.draw.alpha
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayCircleOutline
import coil.compose.AsyncImage
import com.aurelia.player.data.Track
import com.aurelia.player.media.InternetMusicService
import com.aurelia.player.media.OnlinePlaylistItem
import com.aurelia.player.media.OnlineTrackItem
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
    val trendingSongs by viewModel.trendingSongs.collectAsState()
    val chartTracks by viewModel.chartTracks.collectAsState()
    val chartPlaylists by viewModel.chartPlaylists.collectAsState()
    val internetLoading by viewModel.internetLoading.collectAsState()
    val isOnline by viewModel.isOnline.collectAsState()
    var openedOnlinePlaylist by remember { mutableStateOf<OnlinePlaylistItem?>(null) }
    var activeStream by remember { mutableStateOf<Pair<OnlineTrackItem, Boolean>?>(null) }

    val hidden = AureliaUiPrefs.hiddenHomeSections
    fun isVisible(s: HomeSection) = s.name !in hidden

    val recentlyPlayed = remember(tracks) {
        tracks.filter { it.lastPlayedAt > 0L }.sortedByDescending { it.lastPlayedAt }.take(12)
    }
    val recentlyAdded = remember(tracks) {
        tracks.sortedByDescending { it.dateAdded }.take(12)
    }
    val calendarContext = androidx.compose.ui.platform.LocalContext.current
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
    openedOnlinePlaylist?.let { opl ->
        OnlinePlaylistScreen(playlist = opl, viewModel = viewModel, onClose = { openedOnlinePlaylist = null })
    }
    activeStream?.let { (streamItem, startVideo) ->
        InAppMediaDialog(
            item = streamItem,
            initialVideoMode = startVideo,
            onDismiss = { activeStream = null }
        )
    }

    if (showCustomize) {
        Dialog(onDismissRequest = { showCustomize = false }) {
            LiquidGlassPanel(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 26.dp,
                contentPadding = PaddingValues(18.dp),
                tier = GlassTier.PROMINENT
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Customize Home", color = AureliaPalette.accentSection, fontFamily = DisplayFont, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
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

    val homeState = androidx.compose.foundation.lazy.rememberLazyListState()
    LazyColumn(
        state = homeState,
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
                ProfileAvatar()
                androidx.compose.foundation.layout.Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (AureliaUiPrefs.userName.isBlank()) greeting() else "${greeting()}, ${AureliaUiPrefs.userName}", color = AureliaPalette.inkPrimary, fontSize = 28.sp, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp)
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

        item { HomeExtras(viewModel) }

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
                LiquidGlassSectionHeader("Daily Mix & Moods", accent = AureliaPalette.accentPlaylist)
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
                    com.aurelia.player.media.AureliaMoments.all(calendarContext).forEach { moment ->
                        item {
                            val mix = remember(tracks, moment.key) { com.aurelia.player.media.AureliaMoments.tracks(moment, tracks) }
                            MixCollageCard(
                                title = moment.title,
                                subtitle = "${mix.size} tracks • Updates daily",
                                sampleTracks = mix,
                                onClick = {
                                    openedPlaylistMeta = OpenedPlaylistData(name = moment.title, tracks = mix,
                                        description = "Picked for this moment.", categoryBadge = "Moments")
                                }
                            )
                        }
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
                LiquidGlassSectionHeader("Recently Played", actionLabel = "All Songs", onAction = { onOpenLibraryTab("Songs") }, accent = AureliaPalette.accentSection)
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(recentlyPlayed, key = { "hp_rp_${it.id}" }) { t ->
                        HomeTrackCard(t) { menuTrack = t }
                    }
                }
            }
        }

        // Recently Added
        if (isVisible(HomeSection.RECENTLY_ADDED) && recentlyAdded.isNotEmpty()) {
            item {
                LiquidGlassSectionHeader("Recently Added", actionLabel = "Library", onAction = { onOpenLibraryTab("Songs") }, accent = AureliaPalette.accentQueue)
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(recentlyAdded, key = { "hp_ra_${it.id}" }) { t ->
                        HomeTrackCard(t) { menuTrack = t }
                    }
                }
            }
        }

        // Favorite Playlists
        if (isVisible(HomeSection.PLAYLISTS) && playlists.isNotEmpty()) {
            item {
                LiquidGlassSectionHeader("Your Playlists", actionLabel = "See All", onAction = { onOpenLibraryTab("Playlists") }, accent = AureliaPalette.accentPlaylist)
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
                LiquidGlassSectionHeader("Recommended Albums", actionLabel = "Albums", onAction = { onOpenLibraryTab("Albums") }, accent = AureliaPalette.accentAction)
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
                LiquidGlassSectionHeader("Favorite Artists", actionLabel = "Artists", onAction = { onOpenLibraryTab("Artists") }, accent = AureliaPalette.accentArtist)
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

        // Internet Section: Live Trending Songs, Global Charts, Online Playlists & Hit Song Videos
        if (isVisible(HomeSection.INTERNET)) {
            item {
                LiquidGlassSectionHeader(
                    title = "Internet",
                    actionLabel = if (!isOnline) "Offline" else if (internetLoading) "Updating…" else "Refresh",
                    onAction = { if (isOnline) viewModel.refreshInternetSection(force = true) }
                )
                Spacer(Modifier.height(10.dp))

                if (!isOnline) {
                    val pulse by rememberInfiniteTransition(label = "offlinePulse").animateFloat(
                        initialValue = 0.45f,
                        targetValue = 1.0f,
                        animationSpec = infiniteRepeatable(tween(1500), RepeatMode.Reverse),
                        label = "offlineAlpha"
                    )
                    LiquidGlassPanel(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 24.dp,
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
                        tier = GlassTier.FLOATING
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Icon(
                                Icons.Rounded.WifiOff,
                                contentDescription = "Offline",
                                tint = accent,
                                modifier = Modifier.size(28.dp).alpha(pulse)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "You're Offline",
                                    color = AureliaPalette.inkPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "Connect to the internet to explore live trending hits, global charts & music videos.",
                                    color = AureliaPalette.inkSecondary,
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp
                                )
                            }
                        }
                    }
                } else if (trendingSongs.isEmpty() && chartTracks.isEmpty() && chartPlaylists.isEmpty()) {
                    LiquidGlassPanel(
                        modifier = Modifier.fillMaxWidth().clickable { viewModel.refreshInternetSection(force = true) },
                        cornerRadius = 20.dp,
                        tier = GlassTier.SUBTLE
                    ) {
                        Text(
                            if (internetLoading) "Pulling live global charts & trending hits…"
                            else "Tap Refresh to load Trending Songs, Global Charts & Hit Videos.",
                            color = AureliaPalette.inkSecondary,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    if (trendingSongs.isNotEmpty()) {
                        Text("Trending Songs", color = AureliaPalette.accentVideo, fontFamily = DisplayFont, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(trendingSongs.take(15), key = { "trnd_${it.id}" }) { ot ->
                                val local = viewModel.findLocalMatch(ot.artist, ot.title)
                                OnlineTrackCard(item = ot, inLibrary = local != null) {
                                    if (local != null) { menuTrack = local }
                                    else activeStream = ot to false
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }

                    if (chartPlaylists.isNotEmpty()) {
                        Text("Top Global & Billboard Playlists", color = AureliaPalette.accentPlaylist, fontFamily = DisplayFont, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(chartPlaylists.take(10), key = { "cpl_${it.id}" }) { pl ->
                                LiquidGlassPanel(
                                    modifier = Modifier.width(154.dp).clickable { openedOnlinePlaylist = pl },
                                    cornerRadius = 20.dp,
                                    contentPadding = PaddingValues(10.dp),
                                    tier = GlassTier.SURFACE
                                ) {
                                    if (!pl.artworkUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = pl.artworkUrl,
                                            contentDescription = pl.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxWidth().height(126.dp).clip(RoundedCornerShape(14.dp))
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Text(pl.title, color = AureliaPalette.inkPrimary, fontFamily = BodyFont, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${pl.trackCount} tracks • Chart", color = AureliaPalette.inkSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }

                    val videoSongs = (chartTracks + trendingSongs).distinctBy { it.title.lowercase() }.take(12)
                    if (videoSongs.isNotEmpty()) {
                        Text("Hit Song Videos (YouTube)", color = AureliaPalette.accentVideo, fontFamily = DisplayFont, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(videoSongs, key = { "vid_${it.id}" }) { vid ->
                                LiquidGlassPanel(
                                    modifier = Modifier.width(184.dp).clickable {
                                        activeStream = vid to true
                                    },
                                    cornerRadius = 20.dp,
                                    contentPadding = PaddingValues(10.dp),
                                    tier = GlassTier.SURFACE
                                ) {
                                    Box(modifier = Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(14.dp))) {
                                        if (!vid.artworkUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = vid.artworkUrl,
                                                contentDescription = vid.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                        Box(
                                            modifier = Modifier.fillMaxSize().background(Color(0x55040914)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Rounded.PlayCircleOutline, "Watch on YouTube", tint = Color.White, modifier = Modifier.size(36.dp))
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Text(vid.title, color = AureliaPalette.inkPrimary, fontFamily = BodyFont, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(vid.artist, color = AureliaPalette.inkSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(14.dp))
            ConnectedAccountsHomeCard(
                viewModel = viewModel,
                onPlayOnline = { item, video -> activeStream = item to video }
            )
                SpotifyFreeAccountShelf(onSelectTrack = { t -> activeStream = t to false })
            Spacer(Modifier.height(14.dp))
            EventMixBuilderCard(viewModel = viewModel)
            Spacer(Modifier.height(18.dp))
        }

        // Quick Library Access Tiles
        if (isVisible(HomeSection.QUICK_ACCESS)) {
            item {
                LiquidGlassSectionHeader("Quick Library Access", accent = AureliaPalette.accentMeta)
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
    if (homeState.firstVisibleItemIndex > 0 && homeState.lastScrolledBackward) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            com.aurelia.player.ui.glass.LiquidGlassPanel(
                Modifier.fillMaxWidth().clickable { openPlayerRequest = "search" }, cornerRadius = 26.dp,
                tier = com.aurelia.player.ui.glass.GlassTier.FLOATING
            ) { Text("🔍  Search songs, artists, albums…", color = AureliaPalette.inkPrimary, fontSize = 14.sp) }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun HomeTrackCard(track: Track, onClick: () -> Unit) {
    LiquidGlassPanel(
        modifier = Modifier.width(142.dp).combinedClickable(onClick = onClick, onLongClick = { actionTrack = track }),
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(10.dp),
        tier = GlassTier.SURFACE
    ) {
        ResponsiveTrackArt(track = track, corner = 14)
        Spacer(Modifier.height(8.dp))
        Text(track.title, color = AureliaPalette.inkPrimary, fontFamily = BodyFont, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

@Composable
private fun OnlineTrackCard(item: OnlineTrackItem, inLibrary: Boolean, onClick: () -> Unit) {
    val accent = LocalAdaptiveAccent.current
    LiquidGlassPanel(
        modifier = Modifier.width(142.dp).clickable(onClick = onClick),
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(10.dp),
        tier = GlassTier.SURFACE
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(122.dp).clip(RoundedCornerShape(14.dp))) {
            if (!item.artworkUrl.isNullOrBlank()) {
                AsyncImage(
                    model = item.artworkUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (!inLibrary) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(Color(0xAA050A16))
                        .padding(5.dp)
                ) {
                    Icon(Icons.Rounded.Download, "Download via yt-dlp", tint = Color.White, modifier = Modifier.size(13.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(item.title, color = AureliaPalette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            if (inLibrary) item.artist else "${item.artist} • yt-dlp",
            color = if (inLibrary) accent else AureliaPalette.inkSecondary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
