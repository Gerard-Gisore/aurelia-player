package com.aurelia.player.ui

import androidx.compose.foundation.layout.displayCutoutPadding
import com.aurelia.player.ui.glass.recordBackdrop
import com.aurelia.player.ui.glass.LocalBackdropLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.runtime.SideEffect
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.platform.LocalDensity
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.aurelia.player.data.GlassProfile
import com.aurelia.player.data.SortOrder
import com.aurelia.player.data.Track
import com.aurelia.player.media.EmbeddedArtRequest
import com.aurelia.player.ui.glass.GlassTier
import com.aurelia.player.ui.glass.LiquidGlassButton
import com.aurelia.player.ui.glass.LiquidGlassCapsule
import com.aurelia.player.ui.glass.LiquidGlassDivider
import com.aurelia.player.ui.glass.LiquidGlassPanel
import com.aurelia.player.ui.glass.LiquidGlassSectionHeader
import com.aurelia.player.ui.glass.LocalAdaptiveAccent
import com.aurelia.player.ui.glass.LocalGlassProfile
import com.aurelia.player.ui.glass.LocalGlassRefraction
import com.aurelia.player.ui.glass.LocalReducedMotion
import kotlinx.coroutines.delay

enum class AppTab(val label: String) {
    HOME("Home"),
    LIBRARY("Library"),
    EQ("EQ"),
    AI("AI DJ"),
    SETTINGS("Settings")
}

@Composable
fun AureliaRoot(viewModel: PlayerViewModel) {
    val context = LocalContext.current
    AureliaUiPrefs.ensureLoaded(context)

    val profile by viewModel.glassProfile.collectAsState()
    val reducedMotion by viewModel.reducedMotion.collectAsState()
    val accent by viewModel.adaptiveAccent.collectAsState()
    val currentTrack by viewModel.currentTrack.collectAsState()
    var pausedByPreview by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.DisposableEffect(viewModel) {
        AureliaPreviewBridge.onStartPreview = {
            if (viewModel.isPlaying.value) {
                pausedByPreview = true
                viewModel.togglePlayPause()
            }
        }
        AureliaPreviewBridge.onStopPreview = {
            if (pausedByPreview) {
                pausedByPreview = false
                if (!viewModel.isPlaying.value) viewModel.togglePlayPause()
            }
        }
        onDispose {
            AureliaPreviewBridge.onStartPreview = null
            AureliaPreviewBridge.onStopPreview = null
        }
    }
    val isPlaying by viewModel.isPlaying.collectAsState()
    val pos by viewModel.positionMs.collectAsState()
    val dur by viewModel.durationMs.collectAsState()

    var showSplash by remember { mutableStateOf(true) }
    var activeTab by rememberSaveable { mutableStateOf(AppTab.HOME) }
    val tabState = rememberSaveableStateHolder()
    val view = LocalView.current
    SideEffect {
        (view.context as? android.app.Activity)?.window?.let {
            WindowCompat.getInsetsController(it, view).isAppearanceLightStatusBars = lightMode
        }
    }
    var showNowPlaying by remember { mutableStateOf(false) }
    var startWithLyrics by remember { mutableStateOf(false) }
    var widgetStoryTrack by remember { mutableStateOf<com.aurelia.player.data.Track?>(null) }
    var widgetCountryCode by remember { mutableStateOf<String?>(null) }
    var widgetSheet by remember { mutableStateOf<Triple<String, List<com.aurelia.player.data.Track>, String>?>(null) }
    var showQueue by remember { mutableStateOf(false) }
    var requestedLibraryFilter by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(openPlayerRequest, currentTrack?.id) {
        val where = openPlayerRequest
        if (where == "downloads") { downloadsRequest = true; openPlayerRequest = null }
        else if (where == "eq" || where == "fx") { activeTab = AppTab.EQ; openPlayerRequest = null }
        else if (where == "playlist") { requestedLibraryFilter = "Playlists"; activeTab = AppTab.LIBRARY; openPlayerRequest = null }
        else if (where == "queue") { showQueue = true; openPlayerRequest = null }
        else if (where == "search" || where == "favorites") {
            requestedLibraryFilter = if (where == "favorites") "Favorites" else "Songs"
            activeTab = AppTab.LIBRARY; openPlayerRequest = null
        } else if (where == "recs") {
            activeTab = AppTab.HOME
            if (openAutoPlayRequest) {
                openAutoPlayRequest = false
                if (!viewModel.isPlaying.value) viewModel.togglePlayPause()
            }
            openPlayerRequest = null
        }
        else if (where == "added") {
            viewModel.showRecentlyAdded(); requestedLibraryFilter = "Songs"; activeTab = AppTab.LIBRARY; openPlayerRequest = null
        } else if (where == "afternoon") {
            viewModel.allTracks.first { it.isNotEmpty() }
            openPlayerRequest = "player"
            viewModel.playAfternoonMix()
        } else if (where?.startsWith("moment:") == true) {
            val library = viewModel.allTracks.first { it.isNotEmpty() }
            val moment = com.aurelia.player.media.AureliaMoments.of(where.removePrefix("moment:"), viewModel.getApplication<android.app.Application>())
            val mix = com.aurelia.player.media.AureliaMoments.tracks(moment, library)
            openPlayerRequest = "player"
            viewModel.playTrack(mix.first(), mix, replace = true)
        } else if (where == "next_story") {
            val q = viewModel.queue.value
            val cur = currentTrack
            val idx = if (cur != null) q.indexOfFirst { it.id == cur.id } else -1
            widgetStoryTrack = when {
                idx >= 0 && idx + 1 < q.size -> q[idx + 1]
                q.isNotEmpty() -> q.first()
                else -> cur
            }
            showNowPlaying = false; showQueue = false; openPlayerRequest = null
        } else if (where?.startsWith("country:") == true) {
            widgetCountryCode = where.removePrefix("country:").uppercase()
            openPlayerRequest = null
        } else if (where == "album" && currentTrack != null) {
            val t = currentTrack!!
            val albumSongs = viewModel.allTracks.value.filter { it.album == t.album && t.album.isNotBlank() }.ifEmpty { listOf(t) }
            widgetSheet = Triple(t.album.ifBlank { t.title }, albumSongs, "ALBUM")
            showNowPlaying = false; showQueue = false; openPlayerRequest = null
        } else if (where == "artist" && currentTrack != null) {
            val t = currentTrack!!
            val artistSongs = viewModel.allTracks.value.filter { it.artist.equals(t.artist, ignoreCase = true) }.ifEmpty { listOf(t) }
            widgetSheet = Triple(t.artist, artistSongs, "ARTIST")
            showNowPlaying = false; showQueue = false; openPlayerRequest = null
        } else if (where != null && currentTrack != null) {
            startWithLyrics = where == "lyrics"
            showNowPlaying = true
            openPlayerRequest = null
        }
    }

    LaunchedEffect(Unit) {
        delay(if (reducedMotion) 400 else 1050)
        showSplash = false
    }

    TrackMenu(viewModel)
    InAppEmoOverlay(viewModel)
    widgetStoryTrack?.let { st ->
        StorySheet(viewModel, st) { widgetStoryTrack = null }
    }
    widgetCountryCode?.let { cc ->
        val cSongs = viewModel.allTracks.value.filter {
            com.aurelia.player.media.Countries.code(it.artist).equals(cc, ignoreCase = true)
        }
        CountrySheet(viewModel, cc, cSongs) { widgetCountryCode = null }
    }
    widgetSheet?.let { (title, list, badge) ->
        SongListScreen(
            viewModel = viewModel,
            name = title,
            list = list,
            onClose = { widgetSheet = null },
            categoryBadge = badge
        )
    }

    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(activeTab, showNowPlaying, showQueue) {
        focusManager.clearFocus()
        keyboard?.hide()
    }

    val tabHistory = remember { mutableListOf<AppTab>() }
    LaunchedEffect(activeTab) {
        tabHistory.remove(activeTab)
        tabHistory.add(activeTab)
    }
    BackHandler(enabled = !showQueue && !showNowPlaying && activeTab != AppTab.HOME) {
        tabHistory.remove(activeTab)
        activeTab = tabHistory.lastOrNull() ?: AppTab.HOME
    }
    BackHandler(enabled = showQueue || showNowPlaying) {
        if (showQueue) showQueue = false else { showNowPlaying = false; startWithLyrics = false }
    }

    val density = LocalDensity.current
    val imeOpen = WindowInsets.ime.getBottom(density) > 0

    val backdropLayer = rememberGraphicsLayer()
    CompositionLocalProvider(
        LocalGlassProfile provides profile,
        LocalAdaptiveAccent provides readableAccent(if (userAccent != 0L) androidx.compose.ui.graphics.Color(userAccent) else accent),
        LocalReducedMotion provides reducedMotion,
        LocalGlassRefraction provides AureliaUiPrefs.glassRefraction,
        LocalBackdropLayer provides backdropLayer
    ) {
        Box(modifier = Modifier.fillMaxSize().background(AureliaPalette.backgroundBase)) {
            Box(Modifier.fillMaxSize().recordBackdrop(backdropLayer)) {
                AmbientBackdrop(currentTrack = currentTrack, accent = accent, profile = profile)
                currentTrack?.uri?.let { artUri ->
                    coil.compose.AsyncImage(
                        model = com.aurelia.player.media.EmbeddedArtRequest(artUri),
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().blur(22.dp),
                        alpha = if (lightMode) 0.28f else 0.42f
                    )
                    Box(
                        Modifier.fillMaxSize().background(
                            if (lightMode) androidx.compose.ui.graphics.Color(0x55FFFFFF)
                            else androidx.compose.ui.graphics.Color(0x55080B18)
                        )
                    )
                }
            }

            Column(modifier = Modifier.fillMaxSize().statusBarsPadding().imePadding().displayCutoutPadding()) {
                var tabDrag by remember { mutableFloatStateOf(0f) }
                Box(modifier = Modifier.weight(1f).readableWidth().pointerInput(activeTab) {
                    // Library swipes its own sections and the equalizer needs its drags.
                    if (activeTab != AppTab.LIBRARY && activeTab.name != "EQ") detectHorizontalDragGestures(
                        onDragStart = { tabDrag = 0f },
                        onDragEnd = {
                            val step = if (tabDrag < -160f) 1 else if (tabDrag > 160f) -1 else 0
                            val tabs = AppTab.entries
                            activeTab = tabs[(tabs.indexOf(activeTab) + step).coerceIn(0, tabs.lastIndex)]
                        }
                    ) { _, amount -> tabDrag += amount }
                }) {
                    AnimatedContent(
                        targetState = activeTab,
                        transitionSpec = {
                            val way = if (targetState.ordinal > initialState.ordinal) 1 else -1
                            val glide = androidx.compose.animation.core.spring(
                                dampingRatio = 0.9f, stiffness = 500f, visibilityThreshold = androidx.compose.ui.unit.IntOffset(1, 1))
                            (androidx.compose.animation.slideInHorizontally(glide) { way * it / 6 } + fadeIn(tween(160))) togetherWith
                                (androidx.compose.animation.slideOutHorizontally(glide) { -way * it / 8 } + fadeOut(tween(90)))
                        },
                        label = "tabSwitch"
                    ) { tab ->
                        tabState.SaveableStateProvider(tab) {
                        when (tab) {
                            AppTab.HOME -> HomeScreen(
                                viewModel = viewModel,
                                onOpenPlayer = { startWithLyrics = false; showNowPlaying = true },
                                onOpenLibraryTab = { filter ->
                                    requestedLibraryFilter = filter
                                    activeTab = AppTab.LIBRARY
                                }
                            )
                            AppTab.LIBRARY -> LibraryScreen(
                                viewModel = viewModel,
                                requestedFilter = requestedLibraryFilter,
                                onConsumeFilter = { requestedLibraryFilter = null },
                                onOpenPlayer = { startWithLyrics = false; showNowPlaying = true }
                            )
                            AppTab.EQ -> EqualizerScreen(viewModel)
                            AppTab.AI -> AiDjScreen(viewModel) { startWithLyrics = false; showNowPlaying = true }
                            AppTab.SETTINGS -> SettingsScreen(viewModel)
                        }
                        }
                    }
                }

                BarStack {
                // Keep synced lyrics & mini player visible even while keyboard is open
                currentTrack?.let { track ->
                    // No room for the lyric line when the screen is short.
                    if (!isShortScreen()) FloatingLyricCard(
                        track = track,
                        viewModel = viewModel,
                        modifier = Modifier.readableWidth(600.dp).padding(horizontal = 14.dp, vertical = 2.dp),
                        onClick = { startWithLyrics = true; showNowPlaying = true }
                    )
                    var miniDragY by remember { mutableFloatStateOf(0f) }
                    Box(
                        modifier = Modifier
                            .swipeSkip(viewModel)
                            .pointerInput(Unit) {
                                detectVerticalDragGestures(
                                    onDragStart = { miniDragY = 0f },
                                    onVerticalDrag = { _, d -> miniDragY += d },
                                    onDragEnd = {
                                        if (miniDragY < -60f) { startWithLyrics = false; showNowPlaying = true }
                                        miniDragY = 0f
                                    }
                                )
                            }
                    ) {
                        MiniPlayerBar(
                            track = track,
                            isPlaying = isPlaying,
                            progress = if (dur > 0) pos.toFloat() / dur.toFloat() else 0f,
                            onExpand = { startWithLyrics = false; showNowPlaying = true },
                            onToggle = { viewModel.togglePlayPause() },
                            onNext = { viewModel.next() },
                            modifier = Modifier.readableWidth(600.dp).padding(horizontal = 14.dp, vertical = 5.dp)
                        )
                    }
                }

                if (!imeOpen) {
                    FloatingGlassNav(
                        activeTab = activeTab,
                        onSelect = { activeTab = it },
                        modifier = Modifier
                            .readableWidth(600.dp)
                            .padding(horizontal = 14.dp)
                            .navigationBarsPadding()
                            .padding(bottom = 8.dp)
                    )
                }
                }
            }

            // Flagship Unified Now Playing Screen
            AnimatedVisibility(
                visible = showNowPlaying && currentTrack != null,
                enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(tween(220)),
                exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(tween(180))
            ) {
                currentTrack?.let { track ->
                    AureliaNowPlaying(
                        track = track,
                        viewModel = viewModel,
                        onClose = { showNowPlaying = false; startWithLyrics = false },
                        onOpenQueue = { showQueue = true },
                        onOpenEq = {
                            showNowPlaying = false
                            startWithLyrics = false
                            activeTab = AppTab.EQ
                        },
                        startWithLyrics = startWithLyrics
                    )
                }
            }

            // Up Next Queue
            AnimatedVisibility(
                visible = showQueue,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(tween(200)),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(tween(160))
            ) {
                AureliaQueue(viewModel = viewModel, onClose = { showQueue = false })
            }
            aiOnlineMix?.let { MixSheet(it, viewModel) { aiOnlineMix = null } }
            if (downloadsRequest) DownloadsSheet(viewModel) { downloadsRequest = false }
            actionTrack?.let { TrackActionSheet(viewModel, it) { actionTrack = null } }
            ToastHost()
            AureliaNoticeBannerHost()
            if (sleepSheetRequest) SleepTimerSheet(viewModel) { sleepSheetRequest = false }
            SplashOverlay()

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
                    if (lightMode) listOf(Color(0xFFEAF0FA), Color(0xFFD5E3F8), Color(0xFFEEF2F8))
                    else listOf(Color(0xFF070D19), Color(0xFF10203C), Color(0xFF050810))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        LiquidGlassPanel(
            cornerRadius = 36.dp,
            contentPadding = PaddingValues(horizontal = 42.dp, vertical = 34.dp),
            tier = GlassTier.PROMINENT
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Color.White, accent))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.GraphicEq, null, tint = Color(0xFF0A1729), modifier = Modifier.size(38.dp))
                }
                Spacer(Modifier.height(16.dp))
                Text("Aurelia", color = AureliaPalette.inkPrimary, fontSize = 32.sp, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp)
                Text("LIQUID GLASS AUDIO", color = AureliaPalette.inkSecondary, fontSize = 10.5.sp, letterSpacing = 2.4.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun AmbientBackdrop(currentTrack: Track?, accent: Color, profile: GlassProfile) {
    val customPath = AureliaUiPrefs.customBgPath
    val customFile = remember(customPath) { customPath?.let { File(it) }?.takeIf { it.exists() } }
    val blurAmt = AureliaUiPrefs.bgBlurDp.coerceIn(0f, 48f).dp

    val bgBrush = Brush.verticalGradient(
        listOf(
            accent.copy(alpha = if (lightMode) 0.22f else 0.34f),
            AureliaPalette.backgroundMid,
            AureliaPalette.backgroundBase
        )
    )
    Box(modifier = Modifier.fillMaxSize().background(bgBrush)) {
        if (customFile != null) {
            AsyncImage(
                model = customFile,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (blurAmt > 0.dp && profile != GlassProfile.PERFORMANCE) Modifier.blur(blurAmt) else Modifier)
                    .graphicsLayer { alpha = if (lightMode) 0.85f else 0.78f }
            )
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(
                            if (lightMode) Color.White.copy(alpha = 0.20f) else Color(0xFF040914).copy(alpha = 0.26f),
                            if (lightMode) Color.White.copy(alpha = 0.38f) else Color(0xFF040914).copy(alpha = 0.52f)
                        )
                    )
                )
            )
        } else if (currentTrack != null && profile != GlassProfile.PERFORMANCE) {
            AsyncImage(
                model = EmbeddedArtRequest(currentTrack.uri),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur((blurAmt + 24.dp).coerceAtMost(84.dp)).graphicsLayer { alpha = if (lightMode) 0.22f else 0.34f }
            )
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Transparent,
                            AureliaPalette.backgroundBase.copy(alpha = if (lightMode) 0.68f else 0.60f),
                            AureliaPalette.backgroundBase.copy(alpha = if (lightMode) 0.90f else 0.86f)
                        )
                    )
                )
            )
        }
        LiquidChrome()
    }
}

@Composable
private fun FloatingGlassNav(activeTab: AppTab, onSelect: (AppTab) -> Unit, modifier: Modifier = Modifier) {
    val accent = LocalAdaptiveAccent.current
    LiquidGlassPanel(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 30.dp,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
        tier = GlassTier.FLOATING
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
                val pillBg by animateColorAsState(
                    targetValue = if (selected) accent.copy(alpha = if (lightMode) 0.18f else 0.26f) else Color.Transparent,
                    animationSpec = tween(220),
                    label = "navPill"
                )
                val tint = if (selected) activeInk() else AureliaPalette.inkTertiary
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(pillBg)
                        .clickable { onSelect(tab) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(icon, tab.label, tint = tint, modifier = Modifier.size(21.dp))
                    Text(
                        tab.label,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = tint
                    )
                }
            }
        }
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
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
        tier = GlassTier.FLOATING
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TrackArt(track, size = 44, corner = 12)
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, color = AureliaPalette.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = AureliaPalette.inkSecondary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            LiquidGlassButton(onClick = onToggle, size = 38.dp) {
                Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(21.dp))
            }
            LiquidGlassButton(onClick = onNext, size = 36.dp) {
                Icon(Icons.Rounded.SkipNext, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(modifier = Modifier.fillMaxWidth().height(2.5.dp).clip(CircleShape).background(AureliaPalette.divider)) {
            Box(modifier = Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(accent))
        }
    }
}

@Composable
private fun LibraryScreen(
    viewModel: PlayerViewModel,
    requestedFilter: String?,
    onConsumeFilter: () -> Unit,
    onOpenPlayer: () -> Unit
) {
    val tracks by viewModel.tracks.collectAsState()
    val allTracks by viewModel.allTracks.collectAsState()
    val current by viewModel.currentTrack.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val query by viewModel.searchQuery.collectAsState()
    val sort by viewModel.sortOrder.collectAsState()
    val context = LocalContext.current
    val accent = LocalAdaptiveAccent.current

    var filter by rememberSaveable { mutableStateOf("Songs") }
    val visited = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    LaunchedEffect(filter) { visited.remove(filter); visited.add(filter) }
    BackHandler(enabled = visited.size > 1) {
        visited.removeAt(visited.lastIndex)
        filter = visited.last()
    }
    var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
    val selectionMode = selectedIds.isNotEmpty()
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var showDownloads by remember { mutableStateOf(false) }
    if (showDownloads) DownloadsSheet(viewModel) { showDownloads = false }

    LaunchedEffect(requestedFilter) {
        requestedFilter?.let {
            filter = it
            selectedIds = emptySet()
            onConsumeFilter()
        }
    }

    if (showCreatePlaylist) {
        PlaylistEditSheet(
            initialName = "",
            initialDescription = "",
            confirmLabel = "Create Playlist",
            onDismiss = { showCreatePlaylist = false },
            onConfirm = { name, desc ->
                viewModel.createPlaylist(name, selectedIds.toList(), "user", desc)
                showCreatePlaylist = false
                selectedIds = emptySet()
            }
        )
    }

    fun toggleSelect(id: Long) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    fun handleSwipe(t: Track, action: SwipeTrackAction) {
        when (action) {
            SwipeTrackAction.PLAY_NEXT -> viewModel.enqueue(t, true)
            SwipeTrackAction.ADD_QUEUE -> viewModel.enqueue(t, false)
            SwipeTrackAction.FAVORITE -> viewModel.toggleFavorite(t)
            SwipeTrackAction.NONE -> Unit
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header + Search + Controls
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    if (selectionMode) "${selectedIds.size} selected" else "Library",
                    color = AureliaPalette.inkPrimary,
                    fontSize = 26.sp,
                    fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (selectionMode) {
                        LiquidGlassCapsule(selected = true, onClick = {
                            val chosen = tracks.filter { it.id in selectedIds }
                            viewModel.enqueueMultiple(chosen, next = true)
                            selectedIds = emptySet()
                        }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)) {
                            Icon(Icons.Rounded.PlaylistPlay, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(16.dp))
                            Text("Queue", color = AureliaPalette.inkPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                        LiquidGlassCapsule(selected = false, onClick = { showCreatePlaylist = true }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)) {
                            Icon(Icons.Rounded.PlaylistAdd, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(16.dp))
                            Text("Save", color = AureliaPalette.inkPrimary, fontSize = 11.5.sp)
                        }
                        LiquidGlassButton(onClick = { selectedIds = emptySet() }, size = 34.dp) {
                            Icon(Icons.Rounded.Close, "Cancel", tint = AureliaPalette.inkPrimary, modifier = Modifier.size(17.dp))
                        }
                    } else {
                        LiquidGlassCapsule(selected = false, onClick = { showDownloads = true }) {
                            Text("Downloads", color = AureliaPalette.inkPrimary, fontSize = 11.5.sp)
                        }
                        if (filter == "Playlists") {
                            LiquidGlassButton(onClick = { showCreatePlaylist = true }, size = 36.dp) {
                                Icon(Icons.Rounded.Add, "New playlist", tint = AureliaPalette.inkPrimary, modifier = Modifier.size(19.dp))
                            }
                        }
                        if (filter == "Albums") {
                            LiquidGlassButton(onClick = {
                                AureliaUiPrefs.albumGridView = !AureliaUiPrefs.albumGridView
                                AureliaUiPrefs.persist(context)
                            }, size = 36.dp) {
                                Icon(
                                    if (AureliaUiPrefs.albumGridView) Icons.Rounded.ViewList else Icons.Rounded.GridView,
                                    "Toggle layout",
                                    tint = AureliaPalette.inkPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        if (filter == "Artists") {
                            LiquidGlassButton(onClick = {
                                AureliaUiPrefs.artistGridView = !AureliaUiPrefs.artistGridView
                                AureliaUiPrefs.persist(context)
                            }, size = 36.dp) {
                                Icon(
                                    if (AureliaUiPrefs.artistGridView) Icons.Rounded.ViewList else Icons.Rounded.GridView,
                                    "Toggle layout",
                                    tint = AureliaPalette.inkPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        if (filter == "Songs" || filter == "Favorites") {
                            LiquidGlassButton(onClick = {
                                AureliaUiPrefs.compactSongRows = !AureliaUiPrefs.compactSongRows
                                AureliaUiPrefs.persist(context)
                            }, size = 36.dp) {
                                Icon(
                                    if (AureliaUiPrefs.compactSongRows) Icons.Rounded.ViewAgenda else Icons.Rounded.ViewList,
                                    "Row density",
                                    tint = AureliaPalette.inkPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            OutlinedTextField(
                value = query,
                onValueChange = { viewModel.setSearchQuery(it) },
                placeholder = { Text("Search songs, artists, albums, genres…", color = AureliaPalette.inkTertiary) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = AureliaPalette.inkSecondary) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setSearchQuery("") }) {
                            Icon(Icons.Rounded.Close, "Clear", tint = AureliaPalette.inkTertiary, modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(26.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accent,
                    unfocusedBorderColor = Color(0xFF96D7FF).copy(alpha = 0.55f),
                    focusedTextColor = AureliaPalette.inkPrimary,
                    unfocusedTextColor = AureliaPalette.inkPrimary,
                    focusedContainerColor = if (lightMode) Color.White.copy(0.78f) else Color(0xFF3E86D8).copy(0.40f),
                    unfocusedContainerColor = if (lightMode) Color.White.copy(0.62f) else Color(0xFF3E86D8).copy(0.26f)
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(10.dp))

            val chipState = androidx.compose.foundation.lazy.rememberLazyListState()
            LaunchedEffect(filter) {
                val index = listOf("Songs", "Albums", "Artists", "Playlists", "Genres", "Countries", "Folders", "Favorites").indexOf(filter)
                chipState.animateScrollToItem((index - 1).coerceAtLeast(0))
            }
            LazyRow(state = chipState, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("Songs", "Albums", "Artists", "Playlists", "Genres", "Countries", "Folders", "Favorites")) { label ->
                    LiquidGlassCapsule(
                        selected = filter == label,
                        onClick = { filter = label; selectedIds = emptySet() }
                    ) {
                        Text(
                            label,
                            color = if (filter == label) AureliaPalette.inkPrimary else AureliaPalette.inkSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (filter == label) FontWeight.Bold else FontWeight.Medium
                        )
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
                        Icon(Icons.Rounded.Sort, null, tint = AureliaPalette.inkSecondary, modifier = Modifier.size(14.dp))
                        Text(sort.label, color = AureliaPalette.inkSecondary, fontSize = 12.sp)
                    }
                }
            }
        }

        // Content List / Grid
        val libraryState = androidx.compose.foundation.lazy.rememberLazyListState()
        var shownSort by rememberSaveable { mutableStateOf(sort.label) }
        LaunchedEffect(sort) {
            if (shownSort != sort.label) { shownSort = sort.label; libraryState.scrollToItem(0) }
        }
        val sections = listOf("Songs", "Albums", "Artists", "Playlists", "Genres", "Countries", "Folders", "Favorites")
        var dragged by remember { mutableFloatStateOf(0f) }
        var expandedId by rememberSaveable { mutableStateOf(0L) }
        LazyColumn(
            state = libraryState,
            modifier = Modifier.fillMaxSize().graphicsLayer { translationX = dragged * 0.6f }.pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { dragged = 0f },
                    onDragEnd = {
                        val step = if (dragged < -120f) 1 else if (dragged > 120f) -1 else 0
                        filter = sections[(sections.indexOf(filter) + step).coerceIn(0, sections.lastIndex)]
                        dragged = 0f
                    }
                ) { _, amount -> dragged += amount }
            },
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(if (filter == "Songs" || filter == "Favorites") 0.dp else 10.dp)
        ) {
            when (filter) {
                "Playlists" -> {
                    item { PlaylistImport(viewModel) }
                    if (playlists.isEmpty()) {
                        item {
                            LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), tier = GlassTier.SUBTLE, contentPadding = PaddingValues(24.dp)) {
                                Text("No playlists yet", color = AureliaPalette.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Spacer(Modifier.height(4.dp))
                                Text("Tap + to create a playlist, or open AI DJ to auto-organize your library.", color = AureliaPalette.inkSecondary, fontSize = 13.sp)
                            }
                        }
                    } else {
                        items(playlists, key = { "pl_${it.id}" }) { pl ->
                            val ids = pl.trackIdsCsv.split(",").mapNotNull { it.toLongOrNull() }.toSet()
                            val plTracks = allTracks.filter { it.id in ids }
                            LiquidGlassPanel(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    openedPlaylistMeta = OpenedPlaylistData(
                                        name = pl.name,
                                        tracks = plTracks,
                                        description = pl.description,
                                        categoryBadge = pl.category,
                                        playlistEntity = pl
                                    )
                                },
                                cornerRadius = 20.dp,
                                contentPadding = PaddingValues(10.dp),
                                tier = GlassTier.SURFACE
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    ArtworkCollage(tracks = plTracks, corner = 14, modifier = Modifier.size(60.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(pl.name, color = AureliaPalette.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${plTracks.size} tracks • ${pl.category.uppercase()}", color = AureliaPalette.inkSecondary, fontSize = 12.sp)
                                        if (pl.description.isNotBlank()) {
                                            Text(pl.description, color = AureliaPalette.inkTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    IconButton(onClick = { viewModel.deletePlaylist(pl) }) {
                                        Icon(Icons.Rounded.DeleteOutline, "Delete", tint = AureliaPalette.inkTertiary, modifier = Modifier.size(19.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                "Albums" -> {
                    val albums = tracks.groupBy { it.album }.entries.sortedBy { it.key.lowercase() }
                    if (AureliaUiPrefs.albumGridView) {
                        items(albums.chunked(2), key = { row -> "ag_${row.first().key}" }) { pair ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                pair.forEach { (name, items) ->
                                    AlbumGridCard(
                                        albumTitle = name,
                                        artist = items.first().artist,
                                        year = items.firstOrNull { it.year > 0 }?.year ?: 0,
                                        trackCount = items.size,
                                        sampleTrack = items.first(),
                                        onClick = { openedAlbum = name },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    } else {
                        items(albums, key = { "al_${it.key}" }) { (name, items) ->
                            GroupRowItem(name, "${items.first().artist} • ${items.size} tracks", items.first()) {
                                openedAlbum = name
                            }
                        }
                    }
                }

                "Artists" -> {
                    val artists = tracks.groupBy { it.artist }.entries.sortedBy { it.key.lowercase() }
                    if (AureliaUiPrefs.artistGridView) {
                        items(artists.chunked(2), key = { row -> "arg_${row.first().key}" }) { pair ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                pair.forEach { (name, items) ->
                                    ArtistGridCard(
                                        artistName = name,
                                        trackCount = items.size,
                                        albumCount = items.map { it.album }.distinct().size,
                                        sampleTrack = items.first(),
                                        onClick = { openedArtist = name },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    } else {
                        items(artists, key = { "arl_${it.key}" }) { (name, items) ->
                            GroupRowItem(name, "${items.map { it.album }.distinct().size} albums • ${items.size} songs", items.first()) {
                                openedArtist = name
                            }
                        }
                    }
                }

                "Countries" -> item { CountriesSection(viewModel) }
                "Genres", "Folders" -> {
                    val grouped = tracks.groupBy { if (filter == "Genres") it.genre else it.folder }
                        .entries.sortedByDescending { it.value.size }
                    items(grouped, key = { "gf_${it.key}" }) { (name, items) ->
                        GroupRowItem(name.ifBlank { "Unknown" }, "${items.size} tracks", items.first()) {
                            openedPlaylistMeta = OpenedPlaylistData(
                                name = name.ifBlank { "Unknown" },
                                tracks = items,
                                description = "${filter.dropLast(1)} collection",
                                categoryBadge = filter.dropLast(1)
                            )
                        }
                    }
                }

                else -> {
                    val displayed = if (filter == "Favorites") tracks.filter { it.isFavorite } else tracks
                    if (displayed.isEmpty()) {
                        item {
                            LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), tier = GlassTier.SUBTLE, contentPadding = PaddingValues(24.dp)) {
                                Text(
                                    if (filter == "Favorites") "No favorites yet. Tap ♥ on any song or double-tap artwork."
                                    else if (query.isBlank()) "No songs found."
                                    else if (viewModel.isOnline.collectAsState().value) "Searching on the internet…"
                                    else "Connect to the internet to expand the search.",
                                    color = AureliaPalette.inkSecondary,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    } else {
                        itemsIndexed(displayed, key = { _, t -> "tr_${t.id}" }) { idx, t ->
                            TrackRowItem(
                                track = t,
                                isCurrent = t.id == current?.id,
                                selectionMode = selectionMode,
                                selected = t.id in selectedIds,
                                onClick = {
                                    if (selectionMode) toggleSelect(t.id)
                                    else if (expandedId != t.id) expandedId = t.id
                                    else { viewModel.playTrack(t, displayed); onOpenPlayer() }
                                },
                                onLongClick = { toggleSelect(t.id) },
                                onMenuClick = { menuTrack = t },
                                onSwipeAction = { handleSwipe(t, it) }
                            )
                            androidx.compose.animation.AnimatedVisibility(visible = expandedId == t.id && !selectionMode) {
                                RowActions(viewModel, t) { viewModel.playTrack(t, displayed); onOpenPlayer() }
                            }
                            if (idx < displayed.lastIndex) LiquidGlassDivider(Modifier.padding(start = 68.dp, end = 12.dp))
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(14.dp)) }
            item { if (query.isNotBlank()) OnlineSearchResults(query, viewModel) }
        }
    }
}

@Composable
private fun GroupRowItem(title: String, subtitle: String, sample: Track, onClick: () -> Unit) {
    LiquidGlassPanel(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(10.dp),
        tier = GlassTier.SUBTLE
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TrackArt(sample, size = 48, corner = 12)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = AureliaPalette.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = AureliaPalette.inkSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = AureliaPalette.inkTertiary)
        }
    }
}

@Composable
private fun SettingsScreen(viewModel: PlayerViewModel) {
    val context = LocalContext.current
    val accent = LocalAdaptiveAccent.current
    val profile by viewModel.glassProfile.collectAsState()
    val savedKey by viewModel.geminiApiKey.collectAsState()
    val savedModel by viewModel.geminiModel.collectAsState()
    val savedNotice by viewModel.aiSavedNotice.collectAsState()
    val xfSec by viewModel.crossfadeSeconds.collectAsState()
    val rgEnabled by viewModel.replayGainEnabled.collectAsState()
    val rgPreamp by viewModel.replayGainPreampDb.collectAsState()

    val enrichStatus by viewModel.enrichStatus.collectAsState()
    var keyDraft by remember(savedKey) { mutableStateOf(savedKey) }
    var modelDraft by remember(savedModel) { mutableStateOf(savedModel) }
    var showSpotifyWebLogin by remember { mutableStateOf(false) }
    var showKey by remember { mutableStateOf(false) }

    if (showSpotifyWebLogin) {
        SpotifyWebLoginDialog(
            onConnected = {
                AureliaUiPrefs.spotifyWebConnected = true
                AureliaUiPrefs.persist(context)
                showSpotifyWebLogin = false
            },
            onDismiss = { showSpotifyWebLogin = false }
        )
    }

    val bgPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val dest = File(context.filesDir, "custom_bg.jpg")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                }
                if (dest.exists() && dest.length() > 0L) {
                    AureliaUiPrefs.customBgPath = dest.absolutePath
                    AureliaUiPrefs.persist(context)
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Settings", color = AureliaPalette.inkPrimary, fontSize = 28.sp, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold)
                    Text("Appearance, gestures, audio & AI", color = AureliaPalette.inkSecondary, fontSize = 12.5.sp)
                }
                ThemeToggle()
            }
        }

        item { AccentPicker() }

        // Liquid Glass Profile
        item {
            LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, tier = GlassTier.SURFACE) {
                Text("Liquid Glass Quality", color = AureliaPalette.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassProfile.entries.forEach { p ->
                        LiquidGlassCapsule(selected = profile == p, onClick = { viewModel.setGlassProfile(p) }) {
                            Text(
                                p.label.replace("Performance", "Saver"),
                                color = if (profile == p) AureliaPalette.inkPrimary else AureliaPalette.inkSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (profile == p) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        // Background & Optical Glass Tuning (v3.4.0)
        item {
            LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, tier = GlassTier.SURFACE) {
                Text("Background & Optical Glass", color = AureliaPalette.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("Pick any wallpaper and tune blur & prism refraction", color = AureliaPalette.inkTertiary, fontSize = 11.5.sp)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiquidGlassCapsule(selected = true, onClick = { bgPickerLauncher.launch("image/*") }) {
                        Text("Pick Wallpaper", color = AureliaPalette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    if (!AureliaUiPrefs.customBgPath.isNullOrBlank()) {
                        LiquidGlassCapsule(selected = false, onClick = {
                            runCatching { AureliaUiPrefs.customBgPath?.let { File(it).delete() } }
                            AureliaUiPrefs.customBgPath = null
                            AureliaUiPrefs.persist(context)
                        }) {
                            Text("Reset", color = AureliaPalette.inkSecondary, fontSize = 12.sp)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Background Blur", color = AureliaPalette.inkSecondary, fontSize = 13.sp)
                    Text("${AureliaUiPrefs.bgBlurDp.toInt()} dp", color = accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Slider(
                    value = AureliaUiPrefs.bgBlurDp,
                    onValueChange = { AureliaUiPrefs.bgBlurDp = it; AureliaUiPrefs.persist(context) },
                    valueRange = 0f..48f,
                    colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent, inactiveTrackColor = AureliaPalette.divider)
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Optical Refraction & Prism Rim", color = AureliaPalette.inkSecondary, fontSize = 13.sp)
                    Text("${(AureliaUiPrefs.glassRefraction * 100).toInt()}%", color = accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Slider(
                    value = AureliaUiPrefs.glassRefraction,
                    onValueChange = { AureliaUiPrefs.glassRefraction = it; AureliaUiPrefs.persist(context) },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent, inactiveTrackColor = AureliaPalette.divider)
                )
            }
        }

        // Gestures & Interaction
        item {
            LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, tier = GlassTier.SURFACE) {
                Text("Interactive Gestures", color = AureliaPalette.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Double-tap Artwork", color = AureliaPalette.inkSecondary, fontSize = 13.sp)
                    LiquidGlassCapsule(selected = false, onClick = {
                        val vals = DoubleTapAction.entries
                        AureliaUiPrefs.doubleTapAction = vals[(vals.indexOf(AureliaUiPrefs.doubleTapAction) + 1) % vals.size]
                        AureliaUiPrefs.persist(context)
                    }) {
                        Text(AureliaUiPrefs.doubleTapAction.label, color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Swipe Track Right", color = AureliaPalette.inkSecondary, fontSize = 13.sp)
                    LiquidGlassCapsule(selected = false, onClick = {
                        val vals = SwipeTrackAction.entries
                        AureliaUiPrefs.swipeRightAction = vals[(vals.indexOf(AureliaUiPrefs.swipeRightAction) + 1) % vals.size]
                        AureliaUiPrefs.persist(context)
                    }) {
                        Text(AureliaUiPrefs.swipeRightAction.label, color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Swipe Track Left", color = AureliaPalette.inkSecondary, fontSize = 13.sp)
                    LiquidGlassCapsule(selected = false, onClick = {
                        val vals = SwipeTrackAction.entries
                        AureliaUiPrefs.swipeLeftAction = vals[(vals.indexOf(AureliaUiPrefs.swipeLeftAction) + 1) % vals.size]
                        AureliaUiPrefs.persist(context)
                    }) {
                        Text(AureliaUiPrefs.swipeLeftAction.label, color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Playback Polish
        item {
            LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, tier = GlassTier.SURFACE) {
                Text("Playback Polish", color = AureliaPalette.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Crossfade", color = AureliaPalette.inkSecondary, fontSize = 13.sp)
                    Text(if (xfSec == 0) "Off" else "${xfSec}s", color = accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Slider(
                    value = xfSec.toFloat(),
                    onValueChange = { viewModel.setCrossfadeSeconds(it.toInt()) },
                    valueRange = 0f..12f,
                    steps = 11,
                    colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent, inactiveTrackColor = AureliaPalette.divider)
                )
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("ReplayGain Normalization", color = AureliaPalette.inkSecondary, fontSize = 13.sp)
                    Switch(checked = rgEnabled, onCheckedChange = { viewModel.setReplayGainEnabled(it) })
                }
                if (rgEnabled) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Preamp", color = AureliaPalette.inkTertiary, fontSize = 12.sp)
                        Text("${"%+.1f".format(rgPreamp)} dB", color = AureliaPalette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = rgPreamp,
                        onValueChange = { viewModel.setReplayGainPreampDb(it) },
                        valueRange = -6f..6f,
                        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent, inactiveTrackColor = AureliaPalette.divider)
                    )
                }
            }
        }

        // Gemini AI Configuration
        item {
            LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, tier = GlassTier.SURFACE) {
                Text("Gemini AI DJ", color = AureliaPalette.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("Stored securely on-device via DataStore", color = AureliaPalette.inkTertiary, fontSize = 11.5.sp)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = keyDraft,
                    onValueChange = { keyDraft = it },
                    label = { Text("Gemini API Key", color = AureliaPalette.inkSecondary) },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, "Toggle visibility", tint = AureliaPalette.inkTertiary)
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accent,
                        unfocusedBorderColor = AureliaPalette.divider,
                        focusedTextColor = AureliaPalette.inkPrimary,
                        unfocusedTextColor = AureliaPalette.inkPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = modelDraft,
                    onValueChange = { modelDraft = it },
                    label = { Text("Preferred Model (auto-discovers live models)", color = AureliaPalette.inkSecondary) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accent,
                        unfocusedBorderColor = AureliaPalette.divider,
                        focusedTextColor = AureliaPalette.inkPrimary,
                        unfocusedTextColor = AureliaPalette.inkPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LiquidGlassCapsule(selected = true, onClick = { viewModel.saveGeminiConfig(keyDraft, modelDraft) }) {
                        Text("Save AI Config", color = AureliaPalette.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    if (savedNotice) {
                        Text("Saved!", color = AureliaPalette.positive, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = AureliaUiPrefs.userName,
                onValueChange = { AureliaUiPrefs.userName = it.take(30); AureliaUiPrefs.persist(context) },
                label = { Text("Your name (used by the app and AI DJ)") }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Show the phone's status bar", color = AureliaPalette.inkPrimary)
                androidx.compose.material3.Switch(AureliaUiPrefs.showStatusBar, {
                    AureliaUiPrefs.showStatusBar = it; AureliaUiPrefs.persist(context) })
            }
        }
        item { LockScreenSettings() }
        item { BackupPanel(viewModel) }
        item { LyricsExport(viewModel) }
        item { DownloadSettingsPanel(viewModel) }

        // Auto Metadata & Lyrics Sync (v3.4.0)
        item {
            LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, tier = GlassTier.SURFACE) {
                Text("Metadata & Lyrics Sync", color = AureliaPalette.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("Auto-fetches genre, release year & synced lyrics (no login needed)", color = AureliaPalette.inkTertiary, fontSize = 11.5.sp)
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Auto-enrich tracks on play", color = AureliaPalette.inkSecondary, fontSize = 13.sp)
                    Switch(checked = AureliaUiPrefs.autoEnrichEnabled, onCheckedChange = {
                        AureliaUiPrefs.autoEnrichEnabled = it
                        AureliaUiPrefs.persist(context)
                    })
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    LiquidGlassCapsule(selected = true, onClick = { viewModel.enrichLibraryMetadata() }) {
                        Text("Sync Missing Metadata", color = AureliaPalette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    LiquidGlassCapsule(selected = false, onClick = { viewModel.clearAllInfoCaches() }) {
                        Text("Clear Bio Cache", color = AureliaPalette.inkSecondary, fontSize = 12.sp)
                    }
                }
                if (!enrichStatus.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(enrichStatus!!, color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Connected Music Services (v3.4.0)
        item {
            LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, tier = GlassTier.SURFACE) {
                Text("Connected Music Services", color = AureliaPalette.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("iTunes & Deezer enrichment work automatically with no account", color = AureliaPalette.inkTertiary, fontSize = 11.5.sp)
                Spacer(Modifier.height(8.dp))
                Text("• iTunes Search API (Genre, Year, Art): Active", color = AureliaPalette.positive, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text("• Deezer Artist API (Related Artists): Active", color = AureliaPalette.positive, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text("• LRCLIB + Lyrics.ovh (Synced Lyrics): Active", color = AureliaPalette.positive, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("YouTube Music Metadata Helper", color = AureliaPalette.inkSecondary, fontSize = 13.sp)
                    Switch(checked = AureliaUiPrefs.ytMusicHelperEnabled, onCheckedChange = {
                        AureliaUiPrefs.ytMusicHelperEnabled = it
                        AureliaUiPrefs.persist(context)
                    })
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    if (AureliaUiPrefs.spotifyWebConnected) "Spotify Web Session: Connected"
                    else "Spotify Web Login (Free — no Premium or API key needed)",
                    color = if (AureliaUiPrefs.spotifyWebConnected) AureliaPalette.positive else AureliaPalette.inkSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiquidGlassCapsule(selected = !AureliaUiPrefs.spotifyWebConnected, onClick = { showSpotifyWebLogin = true }) {
                        Text(
                            if (AureliaUiPrefs.spotifyWebConnected) "Re-open Spotify" else "Sign in to Spotify",
                            color = AureliaPalette.inkPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (AureliaUiPrefs.spotifyWebConnected) {
                        LiquidGlassCapsule(selected = false, onClick = {
                            runCatching { CookieManager.getInstance().removeAllCookies(null) }
                            AureliaUiPrefs.spotifyWebConnected = false
                            AureliaUiPrefs.persist(context)
                        }) {
                            Text("Disconnect", color = AureliaPalette.inkSecondary, fontSize = 12.sp)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Lyrics Translation Language", color = AureliaPalette.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                val langs = listOf("off" to "Off", "en" to "English", "fr" to "French", "sw" to "Swahili", "rw" to "Kinyarwanda", "es" to "Spanish", "ar" to "Arabic")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(langs) { (code, label) ->
                        LiquidGlassCapsule(
                            selected = AureliaUiPrefs.lyricsTranslateLang == code,
                            onClick = {
                                AureliaUiPrefs.lyricsTranslateLang = code
                                AureliaUiPrefs.persist(context)
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(label, color = AureliaPalette.inkPrimary, fontSize = 11.5.sp, fontWeight = if (AureliaUiPrefs.lyricsTranslateLang == code) FontWeight.Bold else FontWeight.Medium)
                        }
                    }
                }
            }
        }

        // Library Maintenance
        item {
            LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, tier = GlassTier.SUBTLE) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("Rescan Local Library", color = AureliaPalette.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                        Text("Refresh MediaStore tracks and metadata", color = AureliaPalette.inkTertiary, fontSize = 11.5.sp)
                    }
                    LiquidGlassButton(onClick = { viewModel.scanLibrary() }, size = 40.dp) {
                        Icon(Icons.Rounded.Refresh, "Rescan", tint = AureliaPalette.inkPrimary, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        // Signature footer cleanly inside scroll
        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                GerardDevSignature()
                Text("Aurelia Music v3.5.0 • Optical Liquid Glass Edition", color = AureliaPalette.inkTertiary, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun SpotifyWebLoginDialog(
    onConnected: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(modifier = Modifier.fillMaxSize().background(AureliaPalette.backgroundBase).systemBarsPadding()) {
            Column(Modifier.fillMaxSize()) {
                LiquidGlassPanel(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    tier = GlassTier.FLOATING
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("Spotify Web Login", color = AureliaPalette.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text("Sign in freely, then tap Done", color = AureliaPalette.inkSecondary, fontSize = 11.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LiquidGlassCapsule(selected = true, onClick = onConnected, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                                Text("Done", color = AureliaPalette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            LiquidGlassButton(onClick = onDismiss, size = 34.dp) {
                                Icon(Icons.Rounded.Close, "Close", tint = AureliaPalette.inkPrimary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (url != null && url.startsWith("https://open.spotify.com")) {
                                        val cookies = CookieManager.getInstance().getCookie(url).orEmpty()
                                        if (cookies.contains("sp_dc=") || cookies.contains("sp_key=")) {
                                            onConnected()
                                        }
                                    }
                                }
                            }
                            loadUrl("https://accounts.spotify.com/en/login?continue=https%3A%2F%2Fopen.spotify.com%2F")
                        }
                    },
                    modifier = Modifier.fillMaxSize().weight(1f)
                )
            }
        }
    }
}
