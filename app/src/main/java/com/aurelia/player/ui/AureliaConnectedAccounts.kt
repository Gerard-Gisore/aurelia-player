package com.aurelia.player.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.aurelia.player.media.ImportedPlaylist
import com.aurelia.player.media.InternetMusicService
import com.aurelia.player.media.OnlineTrackItem
import com.aurelia.player.media.SpotifyImportManager
import com.aurelia.player.media.YouTubePlaylistImporter
import com.aurelia.player.ui.components.LiquidGlassCard
import com.aurelia.player.ui.components.liquidTouchRipple
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Carries Spotify PKCE OAuth authorization codes from MainActivity (aurelia://spotify-callback)
 * into the Home tab UI.
 */
object SpotifyAuthBus {
    private val _pendingCode = MutableStateFlow<String?>(null)
    val pendingCode: StateFlow<String?> = _pendingCode.asStateFlow()

    fun onCallbackCode(code: String) {
        if (code.isNotBlank()) _pendingCode.value = code
    }

    fun consume() {
        _pendingCode.value = null
    }
}

@Composable
fun ConnectedAccountsHomeCard(
    viewModel: PlayerViewModel,
    onPlayOnline: (OnlineTrackItem, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pendingCode by SpotifyAuthBus.pendingCode.collectAsState()

    var spotifyConnected by remember { mutableStateOf(SpotifyImportManager.isConnected(context)) }
    var loading by remember { mutableStateOf(false) }
    var playlists by remember { mutableStateOf<List<ImportedPlaylist>>(emptyList()) }
    var openedPlaylist by remember { mutableStateOf<ImportedPlaylist?>(null) }
    var openedTracks by remember { mutableStateOf<List<OnlineTrackItem>>(emptyList()) }
    var loadingTracks by remember { mutableStateOf(false) }
    var showSpotifyDialog by remember { mutableStateOf(false) }
    var showYoutubeDialog by remember { mutableStateOf(false) }
    var clientIdInput by remember { mutableStateOf(SpotifyImportManager.getClientId(context)) }
    var ytUrlInput by remember { mutableStateOf("") }

    fun refreshSpotifyPlaylists() {
        if (!SpotifyImportManager.isConnected(context)) return
        scope.launch {
            loading = true
            val fetched = SpotifyImportManager.fetchUserPlaylists(context)
            val ytOnly = playlists.filter { it.source == "youtube" }
            playlists = ytOnly + fetched
            loading = false
        }
    }

    LaunchedEffect(pendingCode) {
        val code = pendingCode ?: return@LaunchedEffect
        SpotifyAuthBus.consume()
        loading = true
        val ok = SpotifyImportManager.exchangeCode(context, code)
        spotifyConnected = ok
        loading = false
        if (ok) {
            Toast.makeText(context, "Spotify connected!", Toast.LENGTH_SHORT).show()
            refreshSpotifyPlaylists()
        } else {
            Toast.makeText(context, "Spotify sign-in failed. Check Client ID & redirect URI.", Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(Unit) {
        val savedYt = SpotifyImportManager.loadImportedPlaylists(context)
        if (savedYt.isNotEmpty()) {
            playlists = savedYt + playlists.filter { it.source != "youtube" }
        }
        if (spotifyConnected && playlists.none { it.source == "spotify" }) {
            refreshSpotifyPlaylists()
        }
    }

    if (showSpotifyDialog) {
        Dialog(onDismissRequest = { showSpotifyDialog = false }) {
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 24.dp
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Connect Spotify", color = AureliaPalette.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Icon(Icons.Rounded.Close, "Close", tint = AureliaPalette.inkSecondary, modifier = Modifier.size(20.dp).clickable { showSpotifyDialog = false })
                    }
                    Text(
                        "Paste your Spotify App Client ID (from developer.spotify.com/dashboard). Redirect URI: ${SpotifyImportManager.REDIRECT_URI}",
                        color = AureliaPalette.inkSecondary,
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = clientIdInput,
                        onValueChange = { clientIdInput = it },
                        label = { Text("Spotify Client ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        LiquidGlassCard(
                            modifier = Modifier.weight(1f).liquidTouchRipple(onClick = {
                                if (clientIdInput.isBlank()) {
                                    Toast.makeText(context, "Enter a Client ID first", Toast.LENGTH_SHORT).show()
                                } else {
                                    SpotifyImportManager.saveClientId(context, clientIdInput)
                                    val url = SpotifyImportManager.buildAuthUrl(context)
                                    if (url != null) {
                                        showSpotifyDialog = false
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                        }.onFailure {
                                            Toast.makeText(context, "No browser found to open Spotify login", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            }),
                            cornerRadius = 16.dp
                        ) {
                            Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                                Text("Sign In", maxLines = 1, softWrap = false, color = AureliaPalette.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }
                        if (spotifyConnected) {
                            LiquidGlassCard(
                                modifier = Modifier.weight(1f).liquidTouchRipple(onClick = {
                                    SpotifyImportManager.disconnect(context)
                                    spotifyConnected = false
                                    playlists = playlists.filter { it.source != "spotify" }
                                    showSpotifyDialog = false
                                }),
                                cornerRadius = 16.dp
                            ) {
                                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                                    Text("Unlink", maxLines = 1, softWrap = false, color = Color(0xFFFF6B6B), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showYoutubeDialog) {
        Dialog(onDismissRequest = { showYoutubeDialog = false }) {
            LiquidGlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 24.dp) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Import YouTube Music", color = AureliaPalette.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Icon(Icons.Rounded.Close, "Close", tint = AureliaPalette.inkSecondary, modifier = Modifier.size(20.dp).clickable { showYoutubeDialog = false })
                    }
                    Text(
                        "Paste any public YouTube or YouTube Music playlist URL to bring it straight onto your Home tab.",
                        color = AureliaPalette.inkSecondary,
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = ytUrlInput,
                        onValueChange = { ytUrlInput = it },
                        label = { Text("Playlist URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LiquidGlassCard(
                        modifier = Modifier.fillMaxWidth().liquidTouchRipple(onClick = {
                            val url = ytUrlInput.trim()
                            if (url.isNotBlank()) {
                                showYoutubeDialog = false
                                ytUrlInput = ""
                                scope.launch {
                                    loading = true
                                    val (imported, reason) = YouTubePlaylistImporter.importPlaylistWithReason(context, url)
                                    loading = false
                                    if (imported != null) {
                                        val updated = listOf(imported) + playlists.filterNot { it.id == imported.id }
                                        playlists = updated
                                        SpotifyImportManager.saveImportedPlaylists(context, updated)
                                        Toast.makeText(context, "Imported ${imported.trackCount} tracks from ${imported.name}", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(context, reason ?: "Could not import playlist URL", Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        }),
                        cornerRadius = 16.dp
                    ) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            Text("Import Playlist", color = AureliaPalette.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }

    openedPlaylist?.let { pl ->
        Dialog(onDismissRequest = { openedPlaylist = null }) {
            LiquidGlassCard(modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp), cornerRadius = 24.dp) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(pl.name, color = AureliaPalette.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${if (pl.source == "spotify") "Spotify" else "YouTube Music"} • ${pl.trackCount} tracks",
                                color = AureliaPalette.inkSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Icon(Icons.Rounded.Close, "Close", tint = AureliaPalette.inkSecondary, modifier = Modifier.size(22.dp).clickable { openedPlaylist = null })
                    }
                    Spacer(Modifier.height(10.dp))
                    if (loadingTracks) {
                        Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(strokeWidth = 2.dp, color = AureliaPalette.inkPrimary)
                        }
                    } else if (openedTracks.isEmpty()) {
                        Text("No tracks found in this playlist.", color = AureliaPalette.inkSecondary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 16.dp))
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.heightIn(max = 380.dp)) {
                            items(openedTracks, key = { "${pl.id}_${it.id}" }) { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0x18FFFFFF))
                                        .clickable { onPlayOnline(item, false) }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (!item.artworkUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = item.artworkUrl,
                                            contentDescription = item.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(10.dp))
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.title, color = AureliaPalette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(item.artist, color = AureliaPalette.inkSecondary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Icon(
                                        Icons.Rounded.PlayArrow,
                                        "Play in Aurelia",
                                        tint = AureliaPalette.inkPrimary,
                                        modifier = Modifier.size(22.dp).clickable { onPlayOnline(item, false) }
                                    )
                                    Icon(
                                        Icons.Rounded.Download,
                                        "Download",
                                        tint = AureliaPalette.inkSecondary,
                                        modifier = Modifier.size(20.dp).clickable {
                                            InternetMusicService.openInYtDlp(context, item.artist, item.title)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    LiquidGlassCard(modifier = modifier.fillMaxWidth(), cornerRadius = 24.dp) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.AccountCircle, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(22.dp))
                    Text("Connected Music Platforms", color = AureliaPalette.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                if (loading) {
                    CircularProgressIndicator(strokeWidth = 2.dp, color = AureliaPalette.inkPrimary, modifier = Modifier.size(18.dp))
                } else if (spotifyConnected) {
                    Icon(
                        Icons.Rounded.Refresh,
                        "Refresh playlists",
                        tint = AureliaPalette.inkSecondary,
                        modifier = Modifier.size(20.dp).clickable { refreshSpotifyPlaylists() }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                LiquidGlassCard(
                    modifier = Modifier.weight(1f).liquidTouchRipple(onClick = { showSpotifyDialog = true }),
                    cornerRadius = 16.dp
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            if (spotifyConnected) "Spotify ✓" else "Connect",
                            color = if (spotifyConnected) Color(0xFF1DB954) else AureliaPalette.inkPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                LiquidGlassCard(
                    modifier = Modifier.weight(1f).liquidTouchRipple(onClick = { showYoutubeDialog = true }),
                    cornerRadius = 16.dp
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.Link, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(15.dp))
                        Text("YT Lists", maxLines = 1, softWrap = false, color = AureliaPalette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }

            if (playlists.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(end = 4.dp)
                ) {
                    items(playlists, key = { it.id }) { pl ->
                        LiquidGlassCard(
                            modifier = Modifier.width(146.dp).liquidTouchRipple(onClick = {
                                openedPlaylist = pl
                                if (pl.tracks.isNotEmpty()) {
                                    openedTracks = pl.tracks
                                    loadingTracks = false
                                } else {
                                    openedTracks = emptyList()
                                    loadingTracks = true
                                    scope.launch {
                                        openedTracks = SpotifyImportManager.fetchPlaylistTracks(context, pl.id)
                                        loadingTracks = false
                                    }
                                }
                            }),
                            cornerRadius = 18.dp
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                if (!pl.artworkUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = pl.artworkUrl,
                                        contentDescription = pl.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxWidth().height(92.dp).clip(RoundedCornerShape(12.dp))
                                    )
                                    Spacer(Modifier.height(6.dp))
                                }
                                Text(pl.name, color = AureliaPalette.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${if (pl.source == "spotify") "Spotify" else "YT Music"} • ${pl.trackCount}",
                                    color = AureliaPalette.inkSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            } else {
                Text(
                    "Link Spotify or import a YouTube Music playlist URL to browse, stream in-app, and download tracks right from Home.",
                    color = AureliaPalette.inkSecondary,
                    fontSize = 12.sp
                )
            }
        }
    }
}


@androidx.compose.runtime.Composable
fun SpotifyFreeAccountShelf(
    onSelectTrack: (com.aurelia.player.media.OnlineTrackItem) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    if (!com.aurelia.player.media.SpotifyImportManager.isConnected(context)) return
    var liked by remember { mutableStateOf(emptyList<com.aurelia.player.media.OnlineTrackItem>()) }
    var top by remember { mutableStateOf(emptyList<com.aurelia.player.media.OnlineTrackItem>()) }
    var recent by remember { mutableStateOf(emptyList<com.aurelia.player.media.OnlineTrackItem>()) }
    LaunchedEffect(Unit) {
        liked = com.aurelia.player.media.SpotifyImportManager.fetchLikedTracks(context)
        top = com.aurelia.player.media.SpotifyImportManager.fetchTopTracks(context)
        recent = com.aurelia.player.media.SpotifyImportManager.fetchRecentlyPlayed(context)
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        listOf("Spotify Top Tracks" to top, "Spotify Liked Songs" to liked, "Spotify Recently Played" to recent)
            .filter { it.second.isNotEmpty() }
            .forEach { (label, items) ->
                Text(label, color = AureliaPalette.accentPlaylist, fontFamily = DisplayFont, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(items.size) { i ->
                        val t = items[i]
                        Column(
                            modifier = Modifier.width(126.dp).clickable { onSelectTrack(t) },
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(t.title, color = AureliaPalette.inkPrimary, fontFamily = BodyFont, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(t.artist, color = AureliaPalette.accentArtist, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
    }
}
