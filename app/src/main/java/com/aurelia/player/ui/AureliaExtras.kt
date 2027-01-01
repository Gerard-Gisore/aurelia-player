package com.aurelia.player.ui

import com.aurelia.player.ui.glass.liquid3d
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aurelia.player.media.InternetMusicService
import com.aurelia.player.media.OnlineMix
import com.aurelia.player.ui.glass.GlassTier
import com.aurelia.player.ui.glass.LiquidGlassCapsule
import com.aurelia.player.ui.glass.LiquidGlassPanel
import com.aurelia.player.ui.glass.LocalAdaptiveAccent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.*

var sleepSheetRequest by mutableStateOf(false)
var downloadsRequest by mutableStateOf(false)
var aiOnlineMix by mutableStateOf<OnlineMix?>(null)

@Composable
private fun Pill(text: String, selected: Boolean = false, onClick: () -> Unit) {
    LiquidGlassCapsule(selected = selected, onClick = onClick) {
        Text(text, color = AureliaPalette.inkPrimary, fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
private fun Heading(text: String) =
    Text(text, color = AureliaPalette.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)

@Composable
private fun Sheet(viewModel: PlayerViewModel, onClose: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        SheetBox(viewModel, onClose) {
            Column(Modifier.fillMaxSize().statusBarsPadding().padding(18.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp), content = body)
        }
    }
}

@Composable
fun SleepTimerSheet(viewModel: PlayerViewModel, onClose: () -> Unit) {
    val running by viewModel.sleepMinutes.collectAsState()
    var minutes by remember { mutableIntStateOf(if (running > 0) running else 45) }
    var finishSong by remember { mutableStateOf(false) }
    var fade by remember { mutableStateOf(true) }
    val accent = LocalAdaptiveAccent.current
    val track = AureliaPalette.inkTertiary.copy(alpha = 0.25f)

    fun pick(at: Offset, width: Int, height: Int) {
        val degrees = (Math.toDegrees(atan2(at.y - height / 2f, at.x - width / 2f).toDouble()) + 450) % 360
        minutes = ((degrees / 3).roundToInt() / 5 * 5).coerceIn(5, 120)
    }

    Sheet(viewModel, onClose) {
        Heading("Sleep timer")
        Box(Modifier.size(272.dp).align(Alignment.CenterHorizontally).liquid3d(136.dp, accent, lightMode, 0.9f, 0.30f),
            contentAlignment = Alignment.Center) {
            Canvas(
                Modifier.fillMaxSize().padding(16.dp)
                    .pointerInput(Unit) { detectTapGestures { pick(it, size.width, size.height) } }
                    .pointerInput(Unit) { detectDragGestures { change, _ -> change.consume(); pick(change.position, size.width, size.height) } }
            ) {
                val stroke = 22.dp.toPx()
                val radius = (size.minDimension - stroke) / 2
                drawCircle(track, radius, style = Stroke(stroke))
                drawArc(Brush.linearGradient(listOf(Color(0xFFE6FAFF), Color(0xFF3CAAFF))), -90f, minutes * 3f, false,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
                    style = Stroke(stroke, cap = StrokeCap.Round))
                val a = Math.toRadians(minutes * 3.0 - 90)
                val knob = Offset(center.x + radius * cos(a).toFloat(), center.y + radius * sin(a).toFloat())
                drawCircle(Brush.radialGradient(listOf(Color.White, Color(0xFF7FC8FF), Color(0xFF1C5FD0)),
                    center = knob - Offset(stroke * 0.2f, stroke * 0.2f), radius = stroke), stroke * 0.75f, knob)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$minutes", color = AureliaPalette.inkPrimary, fontSize = 64.sp, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold)
                Text("min", color = AureliaPalette.inkSecondary)
            }
        }
        Text("Stops at " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(System.currentTimeMillis() + minutes * 60_000L)),
            color = AureliaPalette.inkSecondary, modifier = Modifier.align(Alignment.CenterHorizontally))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(5, 10, 15, 30, 45, 60, 90).forEach { m -> Pill("${m}m", minutes == m) { minutes = m } }
        }
        LiquidGlassPanel(Modifier.fillMaxWidth(), cornerRadius = 30.dp, tier = GlassTier.PROMINENT) {
            listOf("Finish current song" to finishSong, "Fade out (last 10 sec)" to fade).forEachIndexed { i, (label, on) ->
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text(label, color = AureliaPalette.inkPrimary)
                    Switch(on, { if (i == 0) finishSong = it else fade = it })
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
            if (running > 0) Pill("Turn off") { viewModel.cancelSleepTimer(); onClose() }
            Pill("Start", true) { viewModel.startSleepTimer(minutes, finishSong, fade); onClose() }
        }
    }
}

@Composable
fun MixSheet(mix: OnlineMix, viewModel: PlayerViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    val library by viewModel.allTracks.collectAsState()
    // Songs you already have (or have just downloaded) drop out of the list.
    val missing = remember(mix, library) { mix.tracks.filter { viewModel.findLocalMatch(it.artist, it.title) == null } }
    Sheet(viewModel, onClose) {
        Heading(mix.title)
        Pill("Download all ${missing.size}", true) {
            missing.forEach { InternetMusicService.openInYtDlp(context, it.artist, it.title) }
        }
        missing.forEach { item ->
            val local = viewModel.findLocalMatch(item.artist, item.title)
            OnlineTrackGlassRow(item = item, inLibrary = local != null, onClick = {
                if (local != null) menuTrack = local
                else InternetMusicService.openInYtDlp(context, item.artist, item.title)
            })
        }
    }
}

/** On Repeat, Favorites, recommendation playlists and listening stats. */
@Composable
fun HomeExtras(viewModel: PlayerViewModel) {
    val tracks by viewModel.allTracks.collectAsState()
    val mixes by viewModel.mixes.collectAsState()
    var opened by remember { mutableStateOf<OnlineMix?>(null) }
    LaunchedEffect(tracks.size) { viewModel.loadMixes() }
    opened?.let { MixSheet(it, viewModel) { opened = null } }
    val repeats = remember(tracks) { tracks.filter { it.playCount > 1 }.sortedByDescending { it.playCount }.take(12) }
    val favorites = remember(tracks) { tracks.filter { it.isFavorite }.take(30) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (mixes.isNotEmpty()) {
            Heading("Recommended for you")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                mixes.forEach { m -> Pill("${m.title} • ${m.tracks.size}") { opened = m } }
            }
        }
        listOf("On Repeat" to repeats, "Favorites" to favorites).forEach { (title, list) ->
            if (list.isNotEmpty()) {
                Heading(title)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    list.forEach { t ->
                        Column(Modifier.width(100.dp).clickable { menuTrack = t }) {
                            TrackArt(t, size = 100, corner = 16)
                            Text(t.title, color = AureliaPalette.inkPrimary, fontSize = 12.sp, maxLines = 1)
                            Text(t.artist, color = AureliaPalette.inkSecondary, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
        GenreCharts(viewModel)
        StatsCard(viewModel)
        HomeShelves(viewModel)
    }
}

/** Where the queued songs come from; tapping a chip opens that section. */
@Composable
fun QueueSources(viewModel: PlayerViewModel) {
    val queue by viewModel.queue.collectAsState()
    val current by viewModel.currentTrack.collectAsState()
    val tracks by viewModel.allTracks.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    var opened by remember { mutableStateOf<Pair<String, List<com.aurelia.player.data.Track>>?>(null) }
    opened?.let { (name, list) -> SongListScreen(viewModel, name, list, { opened = null }) }

    val ids = queue.map { it.id }.toSet()
    val sources = buildList {
        playlists.forEach { p ->
            val members = p.trackIdsCsv.split(",").mapNotNull { it.toLongOrNull() }.toSet()
            val overlap = ids.count { it in members }
            if (ids.isNotEmpty() && (members.containsAll(ids) || overlap >= 2 || overlap * 2 >= ids.size)) {
                add("Playlist: ${p.name}" to tracks.filter { it.id in members })
            }
        }
        val favs = tracks.filter { it.isFavorite }
        if (favs.isNotEmpty() && ids.isNotEmpty() && ids.any { fid -> favs.any { it.id == fid } }) {
            add("Favorites" to favs)
        }
        current?.let { c ->
            add("Album: ${c.album}" to tracks.filter { it.album == c.album })
            add("Artist: ${c.artist}" to tracks.filter { it.artist == c.artist })
            if (c.genre.isNotBlank()) add("Genre: ${c.genre}" to tracks.filter { it.genre == c.genre })
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        sources.forEach { s -> Pill(s.first) { opened = s } }
    }
}

@Composable
fun SplashOverlay() {
    var visible by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(1800); visible = false }
    if (!visible) return
    val drift by rememberInfiniteTransition(label = "splash").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "drift")
    val accent = LocalAdaptiveAccent.current
    Box(Modifier.fillMaxSize().background(AureliaPalette.backgroundBase).clickable { visible = false },
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            listOf(Offset(0.3f + 0.15f * drift, 0.35f), Offset(0.7f - 0.15f * drift, 0.55f + 0.08f * drift)).forEach {
                val c = Offset(size.width * it.x, size.height * it.y)
                drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.55f), Color.Transparent), c, size.width * 0.55f),
                    size.width * 0.55f, c)
            }
        }
        LiquidGlassPanel(cornerRadius = 32.dp, tier = GlassTier.PROMINENT) {
            Text("Aurelia", color = AureliaPalette.inkPrimary, fontSize = 40.sp, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(horizontal = 30.dp, vertical = 8.dp))
            val name = AureliaUiPrefs.userName
            Text(if (name.isBlank()) "Welcome" else "Welcome, $name", color = AureliaPalette.inkSecondary,
                modifier = Modifier.align(Alignment.CenterHorizontally))
            GerardDevSignature(Modifier.align(Alignment.CenterHorizontally))
        }
    }
}
