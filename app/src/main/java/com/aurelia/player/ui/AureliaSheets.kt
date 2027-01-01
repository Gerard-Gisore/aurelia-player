package com.aurelia.player.ui

import com.aurelia.player.ui.glass.recordBackdrop
import com.aurelia.player.ui.glass.LocalSheetBackdrop
import com.aurelia.player.ui.glass.LiquidGlassPanel
import com.aurelia.player.ui.glass.GlassTier
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import coil.compose.AsyncImage
import com.aurelia.player.media.*
import com.aurelia.player.ui.glass.LiquidGlassCapsule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Set by sheets that want the full player opened after they close. */
var openPlayerRequest by mutableStateOf<String?>(null)
var openAutoPlayRequest by androidx.compose.runtime.mutableStateOf(false)

/** Darkens light-theme accents until they are readable as text on a pale surface. */
fun readableAccent(c: Color): Color {
    if (!lightMode) return c
    var out = c
    var t = 0f
    while (out.luminance() > 0.14f && t < 1f) { t += 0.08f; out = lerp(c, Color(0xFF0F172A), t.coerceAtMost(1f)) }
    return out
}

/** Pull down anywhere (once lists are at the top) and the sheet follows the finger. */
@Composable
fun Modifier.swipeDownToClose(onClose: () -> Unit): Modifier {
    var offset by remember { mutableFloatStateOf(0f) }
    val limit = with(LocalDensity.current) { 110.dp.toPx() }
    val close by rememberUpdatedState(onClose)
    val scope = rememberCoroutineScope()
    fun settle(velocity: Float) {
        if (offset > limit || (offset > 0f && velocity > 1800f)) { close(); offset = 0f }
        else scope.launch { animate(offset, 0f) { v, _ -> offset = v } }
    }
    val connection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (offset <= 0f || available.y >= 0f) return Offset.Zero
                val used = maxOf(available.y, -offset)
                offset += used
                return Offset(0f, used)
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                offset += available.y * 0.7f
                return Offset(0f, available.y)
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (offset <= 0f) return Velocity.Zero
                settle(available.y)
                return available
            }
        }
    }
    return this.graphicsLayer { translationY = offset }
        .nestedScroll(connection)
        .draggable(
            state = rememberDraggableState { offset = (offset + it).coerceAtLeast(0f) },
            orientation = Orientation.Vertical,
            onDragStopped = { settle(it) }
        )
}

/** Shared body of every full-screen sheet: opaque base, swipe to close, mini player and lyric line. */
@Composable
fun SheetBox(viewModel: PlayerViewModel, onClose: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val view = LocalView.current
    SideEffect {
        (view.parent as? DialogWindowProvider)?.window?.let {
            val bars = WindowCompat.getInsetsController(it, view)
            bars.isAppearanceLightStatusBars = lightMode
            if (!AureliaUiPrefs.showStatusBar) bars.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        }
    }
    val track by viewModel.currentTrack.collectAsState()
    val playing by viewModel.isPlaying.collectAsState()
    val wallpaper = androidx.compose.ui.graphics.rememberGraphicsLayer()
    Box(Modifier.fillMaxSize().swipeDownToClose(onClose).background(AureliaPalette.backgroundBase)) {
        Box(Modifier.fillMaxSize().recordBackdrop(wallpaper)) {
            SheetBackdrop(track?.uri)
            LiquidChrome()
        }
        CompositionLocalProvider(LocalSheetBackdrop provides (wallpaper to view)) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).readableWidth()) {
                    content()
                    ToastHost()
                }
                track?.let { t ->
                    fun open(where: String) { openPlayerRequest = where; onClose() }
                    Column(Modifier.readableWidth(600.dp).navigationBarsPadding().padding(horizontal = 14.dp, vertical = 4.dp)) {
                        if (!isShortScreen()) FloatingLyricCard(track = t, viewModel = viewModel, onClick = { open("lyrics") })
                        com.aurelia.player.ui.glass.LiquidGlassPanel(
                            Modifier.fillMaxWidth().clickable { open("player") }, cornerRadius = 30.dp,
                            tier = com.aurelia.player.ui.glass.GlassTier.FLOATING
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                TrackArt(t, size = 40, corner = 12)
                                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                    Text(t.title, color = AureliaPalette.inkPrimary, fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(t.artist, color = readableAccent(Color(0xFF8FC8FF)), fontSize = 11.sp, maxLines = 1)
                                }
                                IconButton(onClick = { viewModel.togglePlayPause() }) {
                                    Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play or pause",
                                        tint = AureliaPalette.inkPrimary)
                                }
                                IconButton(onClick = { viewModel.next() }) {
                                    Icon(Icons.Rounded.SkipNext, "Next", tint = AureliaPalette.inkPrimary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Saved photo laid over whatever placeholder sits underneath. Call inside a Box. */
@Composable
fun ArtistPhoto(name: String, modifier: Modifier) {
    val context = LocalContext.current.applicationContext
    var file by remember(name) { mutableStateOf<File?>(ArtStore.artistFile(context, name).takeIf { it.length() > 1024 }) }
    LaunchedEffect(name) {
        if (file == null) file = withContext(Dispatchers.IO) { ArtStore.artistPhoto(context, name) }
    }
    file?.let { AsyncImage(model = it, contentDescription = name, contentScale = ContentScale.Crop, modifier = modifier) }
}

@Composable
private fun FullSheet(title: String, viewModel: PlayerViewModel, onClose: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        SheetBox(viewModel, onClose) {
            Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(44.dp, 5.dp).clip(CircleShape)
                    .background(AureliaPalette.inkTertiary))
                Text(title, color = AureliaPalette.inkPrimary, fontSize = 20.sp, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold)
                body()
            }
        }
    }
}

@Composable
private fun TrackRows(list: List<OnlineTrackItem>, viewModel: PlayerViewModel) {
    val context = LocalContext.current
    list.forEach { item ->
        val local = viewModel.findLocalMatch(item.artist, item.title)
        OnlineTrackGlassRow(item = item, inLibrary = local != null, onClick = {
            if (local != null) menuTrack = local
            else InternetMusicService.openInYtDlp(context, item.artist, item.title)
        })
    }
}

@Composable
fun RelatedSongsSheet(artist: String, title: String, viewModel: PlayerViewModel, onClose: () -> Unit) {
    var list by remember { mutableStateOf<List<OnlineTrackItem>?>(null) }
    LaunchedEffect(artist, title) { list = viewModel.fetchSimilarSongs(artist, title) }
    val online by viewModel.isOnline.collectAsState()
    FullSheet("Related Songs", viewModel, onClose) {
        val l = list
        if (l == null) CircularProgressIndicator()
        else TrackRows(l, viewModel)
        if (!online) Text("Connect to the internet to discover more related songs.", color = AureliaPalette.inkSecondary)
    }
}

@Composable
fun RelatedAlbumsRow(artist: String, viewModel: PlayerViewModel) {
    val context = LocalContext.current.applicationContext
    val online by viewModel.isOnline.collectAsState()
    var albums by remember(artist) { mutableStateOf(emptyList<RelatedAlbum>()) }
    var open by remember { mutableStateOf<RelatedAlbum?>(null) }
    LaunchedEffect(artist, online) {
        albums = withContext(Dispatchers.IO) { ArtStore.relatedAlbums(context, artist, online) }
    }
    if (albums.isEmpty()) return
    Column {
        Text("Recommended Albums", color = AureliaPalette.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(albums, key = { it.id }) { a ->
                Column(Modifier.width(132.dp).clickable { open = a }) {
                    AsyncImage(model = a.coverPath?.let(::File), contentDescription = a.title,
                        contentScale = ContentScale.Crop, modifier = Modifier.size(132.dp).clip(RoundedCornerShape(16.dp)))
                    Text(a.title, color = AureliaPalette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(a.artist, color = AureliaPalette.inkSecondary, fontSize = 11.sp, maxLines = 1)
                }
            }
        }
    }
    open?.let { a ->
        var list by remember(a.id) { mutableStateOf<List<OnlineTrackItem>?>(null) }
        var about by remember(a.id) { mutableStateOf("") }
        var expanded by remember(a.id) { mutableStateOf(false) }
        LaunchedEffect(a.id, online) {
            about = viewModel.about("${a.title} | ${a.artist} album")
            if (online) list = withContext(Dispatchers.IO) { ArtStore.albumTracks(a) }
        }
        FullSheet(a.title, viewModel, { open = null }) {
            LiquidGlassPanel(Modifier.fillMaxWidth(), cornerRadius = 30.dp, tier = GlassTier.PROMINENT) {
                AsyncImage(model = a.coverPath?.let(::File), contentDescription = a.title, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(220.dp).align(Alignment.CenterHorizontally).clip(RoundedCornerShape(26.dp)))
                Spacer(Modifier.height(10.dp))
                Text(a.artist, color = AureliaPalette.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.CenterHorizontally))
                list?.let { Text("${it.size} tracks", color = AureliaPalette.inkSecondary, fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally)) }
            }
            if (about.isNotBlank()) LiquidGlassPanel(Modifier.fillMaxWidth().clickable { expanded = !expanded }, tier = GlassTier.SURFACE) {
                Text("About this album", color = AureliaPalette.inkPrimary, fontWeight = FontWeight.Bold)
                Text(about, color = AureliaPalette.inkSecondary, fontSize = 13.sp,
                    maxLines = if (expanded) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis)
            }
            Text("Songs", color = AureliaPalette.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            if (!online) Text("Connect to the internet to view recommended songs", color = AureliaPalette.inkSecondary, fontSize = 13.sp)
            else list?.let { TrackRows(it, viewModel) } ?: CircularProgressIndicator()
        }
    }
}
