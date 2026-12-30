package com.aurelia.player.ui

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil.compose.AsyncImage
import com.aurelia.player.audio.AureliaPlaybackService
import com.aurelia.player.aureliaTypography
import com.aurelia.player.media.EmbeddedArtRequest
import com.aurelia.player.ui.glass.GlassTier
import com.aurelia.player.ui.glass.LiquidGlassButton
import com.aurelia.player.ui.glass.LiquidGlassCapsule
import com.aurelia.player.ui.glass.LiquidGlassPanel
import com.aurelia.player.ui.glass.LocalAdaptiveAccent
import com.aurelia.player.ui.glass.LocalBackdropLayer
import com.aurelia.player.ui.glass.LocalGlassProfile
import com.aurelia.player.widget.WidgetState
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay

/**
 * Shown over the phone's lock screen while music plays. Swipe up to leave.
 * FIX: Added @AndroidEntryPoint so ViewModelProvider can instantiate the Hilt @HiltViewModel
 * PlayerViewModel instead of crashing the entire process when the screen turns off.
 */
@AndroidEntryPoint
class AureliaLockActivity : ComponentActivity() {
    private var player by mutableStateOf<MediaController?>(null)
    private var future: ListenableFuture<MediaController>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        runCatching { AureliaUiPrefs.ensureLoaded(this) }
        val token = SessionToken(this, ComponentName(this, AureliaPlaybackService::class.java))
        val connecting = MediaController.Builder(this, token).buildAsync()
        future = connecting
        connecting.addListener(
            { player = runCatching { connecting.get() }.getOrNull() },
            ContextCompat.getMainExecutor(this)
        )
        val model = ViewModelProvider(this)[PlayerViewModel::class.java]
        runCatching { model.scanLibrary() }
        setContent { LockPlayer(model) { finish() } }
    }

    override fun onDestroy() {
        future?.let { runCatching { MediaController.releaseFuture(it) } }
        super.onDestroy()
    }
}

private data class NowState(
    val item: MediaItem? = null,
    val playing: Boolean = false,
    val lyric: String = "",
    val queue: List<Pair<Int, String>> = emptyList()
)

@Composable
private fun LockScreen(player: MediaController?, onClose: () -> Unit) {
    var now by remember { mutableStateOf(NowState()) }
    LaunchedEffect(player) {
        val p = player ?: return@LaunchedEffect
        while (true) {
            val start = p.currentMediaItemIndex + 1
            now = NowState(
                p.currentMediaItem, p.isPlaying, WidgetState.lyricBlock,
                (start until minOf(p.mediaItemCount, start + 20)).map { i ->
                    val m = p.getMediaItemAt(i).mediaMetadata
                    i to "${m.title ?: ""}  ·  ${m.artist ?: ""}"
                }
            )
            delay(500)
        }
    }
    var drag by remember { mutableFloatStateOf(0f) }
    val uri = now.item?.localConfiguration?.uri?.toString()

    Box(
        Modifier.fillMaxSize().background(Color(0xFF06143A)).pointerInput(Unit) {
            detectVerticalDragGestures(
                onDragStart = { drag = 0f },
                onDragEnd = { if (drag < -200f) onClose() }
            ) { _, amount -> drag += amount }
        }
    ) {
        if (uri != null) AsyncImage(
            model = EmbeddedArtRequest(uri),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().blur(36.dp),
            alpha = 0.7f
        )
        Box(Modifier.fillMaxSize().background(Color(0x66040C28)))
        LiquidChrome()
        Column(
            Modifier.fillMaxSize().systemBarsPadding().readableWidth(600.dp).padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val meta = now.item?.mediaMetadata
            if (uri != null && !isShortScreen()) Box(
                Modifier.size(232.dp)
                    .pointerInput(player) {
                        var dx = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { dx = 0f },
                            onDragEnd = {
                                if (dx < -120f) player?.seekToNext()
                                else if (dx > 120f) player?.seekToPrevious()
                            }
                        ) { _, amount -> dx += amount }
                    }
                    .clip(RoundedCornerShape(28.dp))
                    .border(
                        1.5.dp,
                        Brush.linearGradient(
                            listOf(Color.White.copy(alpha = 0.8f), Color(0x33FFFFFF), Color(0xCC8B5CF6))
                        ),
                        RoundedCornerShape(28.dp)
                    )
            ) {
                SavedCover(uri)
                AsyncImage(
                    model = EmbeddedArtRequest(uri),
                    contentDescription = "Cover",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Text(
                meta?.title?.toString().orEmpty(),
                color = AureliaPalette.inkPrimary,
                fontSize = 24.sp,
                fontFamily = DisplayFont,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(meta?.artist?.toString().orEmpty(), color = artistInk(), fontSize = 15.sp, maxLines = 1)
            if (now.lyric.isNotBlank()) LiquidGlassPanel(
                Modifier.fillMaxWidth(),
                cornerRadius = 28.dp,
                tier = GlassTier.PROMINENT
            ) {
                Text(
                    now.lyric,
                    color = AureliaPalette.inkPrimary,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            var position by remember { mutableStateOf(0f) }
            var modes by remember { mutableStateOf(false to 0) }
            LaunchedEffect(player) {
                while (true) {
                    player?.let {
                        position = if (it.duration > 0) (it.currentPosition.toFloat() / it.duration).coerceIn(0f, 1f) else 0f
                        modes = it.shuffleModeEnabled to it.repeatMode
                    }
                    delay(500)
                }
            }
            Slider(position, { v ->
                position = v
                player?.let { if (it.duration > 0) it.seekTo((v * it.duration).toLong()) }
            })
            Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                Text(
                    if (modes.first) "Shuffle on" else "Shuffle off",
                    color = AureliaPalette.inkPrimary,
                    modifier = Modifier.clickable { player?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
                )
                Text(
                    listOf("Repeat off", "Repeat one", "Repeat all")[modes.second],
                    color = AureliaPalette.inkPrimary,
                    modifier = Modifier.clickable { player?.let { it.repeatMode = (it.repeatMode + 1) % 3 } }
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
                LiquidGlassButton(onClick = { player?.seekToPrevious() }, size = 60.dp, dome = true) {
                    Text("◀◀", color = Color(0xFF12336F), fontSize = 14.sp)
                }
                LiquidGlassButton(
                    onClick = { player?.let { if (it.isPlaying) it.pause() else it.play() } },
                    size = 76.dp, highlighted = true
                ) { Text(if (now.playing) "❚❚" else "▶", color = Color.White, fontSize = 22.sp) }
                LiquidGlassButton(onClick = { player?.seekToNext() }, size = 60.dp, dome = true) {
                    Text("▶▶", color = Color(0xFF12336F), fontSize = 14.sp)
                }
            }
            LiquidGlassPanel(Modifier.fillMaxWidth().weight(1f), cornerRadius = 28.dp, tier = GlassTier.SURFACE) {
                Text("Up next", color = activeInk(), fontWeight = FontWeight.Bold)
                LazyColumn {
                    items(now.queue.size) { k ->
                        val (index, label) = now.queue[k]
                        Text(
                            label,
                            color = AureliaPalette.inkPrimary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                                .clickable { player?.seekTo(index, 0L); player?.play() }
                                .padding(vertical = 8.dp)
                        )
                    }
                }
            }
            Text("Swipe up to close", color = AureliaPalette.inkSecondary, fontSize = 11.sp)
        }
    }
}

@Composable
fun LockScreenSettings() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("aurelia_lock", 0) }
    var on by remember { mutableStateOf(prefs.getBoolean("on", false)) }
    LiquidGlassPanel(Modifier.fillMaxWidth(), cornerRadius = 22.dp, tier = GlassTier.SURFACE) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Aurelia lock screen", color = AureliaPalette.inkPrimary, fontWeight = FontWeight.Bold)
                Text(
                    "Artwork, lyrics and queue when the screen turns off during playback. Needs \"Display over other apps\".",
                    color = AureliaPalette.inkSecondary,
                    fontSize = 12.sp
                )
            }
            Switch(on, { value ->
                on = value
                prefs.edit().putBoolean("on", value).apply()
                if (value && !Settings.canDrawOverlays(context)) runCatching {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + context.packageName)
                        )
                    )
                }
            })
        }
    }
}

/** Songs the AI added to a playlist that are not on the phone yet. */
@Composable
fun PendingSongs(viewModel: PlayerViewModel, playlistName: String) {
    val context = LocalContext.current
    val tracks by viewModel.allTracks.collectAsState()
    val pending = remember(tracks, playlistName) { viewModel.pendingSongs(playlistName) }
    if (pending.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Waiting to be downloaded", color = AureliaPalette.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text("Playback skips these until they're on your phone.", color = AureliaPalette.inkSecondary, fontSize = 12.sp)
        pending.forEach { item ->
            OnlineTrackGlassRow(item = item, inLibrary = false, onClick = {
                com.aurelia.player.media.InternetMusicService.openInYtDlp(context, item.artist, item.title)
            })
        }
    }
}

@Composable
private fun LockPlayer(viewModel: PlayerViewModel, onClose: () -> Unit) {
    val track by viewModel.currentTrack.collectAsState()
    val accent by viewModel.adaptiveAccent.collectAsState()
    val profile by viewModel.glassProfile.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val all by viewModel.allTracks.collectAsState()
    var page by remember { mutableStateOf("") }
    val layer = rememberGraphicsLayer()
    BackHandler(page.isNotEmpty()) { page = "" }
    MaterialTheme(colorScheme = darkColorScheme(), typography = aureliaTypography()) {
        CompositionLocalProvider(
            LocalGlassProfile provides profile,
            LocalAdaptiveAccent provides readableAccent(if (userAccent != 0L) Color(userAccent) else accent),
            LocalBackdropLayer provides layer
        ) {
            Box(Modifier.fillMaxSize().background(AureliaPalette.backgroundBase)) {
                track?.let { AureliaNowPlaying(it, viewModel, onClose, { page = "queue" }, { page = "eq" }) }
                when (page) {
                    "queue" -> AureliaQueue(viewModel) { page = "" }
                    "eq" -> Box(Modifier.fillMaxSize().background(AureliaPalette.backgroundBase)) {
                        EqualizerScreen(viewModel)
                    }
                    "lists" -> Column(
                        Modifier.fillMaxSize().background(AureliaPalette.backgroundBase)
                            .statusBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp)
                    ) {
                        playlists.forEach { list ->
                            Text(
                                list.name,
                                color = AureliaPalette.inkPrimary,
                                fontSize = 18.sp,
                                modifier = Modifier.fillMaxWidth().clickable {
                                    val byId = all.associateBy { it.id }
                                    val songs = list.trackIdsCsv.split(",").mapNotNull { byId[it.toLongOrNull()] }
                                    if (songs.isNotEmpty()) viewModel.playTrack(songs.first(), songs, replace = true)
                                    page = ""
                                }.padding(vertical = 14.dp)
                            )
                        }
                    }
                }
                TrackMenu(viewModel)
                ToastHost()
                DisposableEffect(Unit) {
                    onDispose { menuTrack = null; openedSongInfo = null; openedAlbum = null; openedArtist = null }
                }
                if (page == "eq" || page == "lists") Box(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp)
                ) {
                    LiquidGlassCapsule(selected = false, onClick = { page = "" }) {
                        Text("Back to player", color = AureliaPalette.inkPrimary, fontSize = 13.sp)
                    }
                }
                if (page.isEmpty()) Box(
                    Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 2.dp)
                ) {
                    LiquidGlassCapsule(selected = false, onClick = { page = "lists" }) {
                        Text("Playlists", color = AureliaPalette.inkPrimary, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
