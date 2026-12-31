package com.aurelia.player.ui
import androidx.compose.animation.core.animateFloat

import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.foundation.combinedClickable
import com.aurelia.player.ui.glass.liquid3d
import com.aurelia.player.ui.glass.recordBackdrop
import com.aurelia.player.ui.glass.LocalBackdropLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.foundation.horizontalScroll
import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.TextDecrease
import androidx.compose.material.icons.rounded.TextIncrease
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.aurelia.player.data.GlassProfile
import com.aurelia.player.data.Track
import com.aurelia.player.media.EmbeddedArtRequest
import com.aurelia.player.media.LyricsCandidate
import com.aurelia.player.ui.glass.GlassTier
import com.aurelia.player.ui.glass.LiquidGlassButton
import com.aurelia.player.ui.glass.LiquidGlassCapsule
import com.aurelia.player.ui.glass.LiquidGlassDivider
import com.aurelia.player.ui.glass.LiquidGlassPanel
import com.aurelia.player.ui.glass.LocalAdaptiveAccent
import com.aurelia.player.ui.glass.LocalGlassProfile
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private fun fmtTime(ms: Long) = formatDuration(ms)

/**
 * Unified flagship Now Playing screen combining Apple Liquid Glass visuals,
 * Oto Music clarity, and Poweramp-style responsive gestures.
 */
@Composable
fun AureliaNowPlaying(
    track: Track,
    viewModel: PlayerViewModel,
    onClose: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenEq: () -> Unit = {},
    startWithLyrics: Boolean = false
) {
    val playing by viewModel.isPlaying.collectAsState()
    val pos by viewModel.positionMs.collectAsState()
    val dur by viewModel.durationMs.collectAsState()
    val shuffle by viewModel.shuffleEnabled.collectAsState()
    val repeat by viewModel.repeatMode.collectAsState()
    val lines by viewModel.lyricsLines.collectAsState()
    val plainLyrics by viewModel.plainLyrics.collectAsState()
    val lyricsLoading by viewModel.lyricsLoading.collectAsState()
    val lyricsSource by viewModel.lyricsSource.collectAsState()
    val lyricsOffset by viewModel.lyricsOffsetMs.collectAsState()
    val translatedLyrics by viewModel.translatedLyrics.collectAsState()
    val translatingLyrics by viewModel.translatingLyrics.collectAsState()
    val visBands by viewModel.visualizerBands.collectAsState()
    val device by viewModel.device.collectAsState()
    val sleepMin by viewModel.sleepMinutes.collectAsState()
    val profile = LocalGlassProfile.current
    val accent = LocalAdaptiveAccent.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var storyOpen by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(startWithLyrics) }
    androidx.activity.compose.BackHandler(enabled = showLyrics && !startWithLyrics) { showLyrics = false }
    var showManualSearch by remember { mutableStateOf(false) }
    var seekDrag by remember { mutableStateOf<Float?>(null) }
    var artDragX by remember { mutableFloatStateOf(0f) }
    var verticalDrag by remember { mutableFloatStateOf(0f) }
    var gestureToast by remember { mutableStateOf<String?>(null) }

    val adjPos = (pos - lyricsOffset).coerceAtLeast(0L)
    val activeLyricIdx = remember(lines, adjPos) {
        if (lines.isEmpty()) -1 else lines.indexOfLast { adjPos >= it.timeMs }.coerceAtLeast(0)
    }
    val activeLyricText = if (activeLyricIdx >= 0) lines[activeLyricIdx].text else ""

    fun flashToast(msg: String) {
        gestureToast = msg
        scope.launch {
            delay(1200)
            if (gestureToast == msg) gestureToast = null
        }
    }

    if (showManualSearch) {
        ManualLyricsSearchDialog(
            track = track,
            viewModel = viewModel,
            onDismiss = { showManualSearch = false }
        )
    }

    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AureliaPalette.backgroundBase)
            .clickable(remember { MutableInteractionSource() }, null) {}
            .pointerInput(showLyrics) {
                detectVerticalDragGestures(
                    onDragStart = { verticalDrag = 0f },
                    onVerticalDrag = { _, delta -> verticalDrag += delta },
                    onDragEnd = {
                        when {
                            showLyrics && verticalDrag > 150f -> showLyrics = false
                            !showLyrics && verticalDrag > 130f -> onClose()
                            !showLyrics && verticalDrag < -130f -> onOpenQueue()
                        }
                        verticalDrag = 0f
                    },
                    onDragCancel = { verticalDrag = 0f }
                )
            }
    ) {
        val playerBackdrop = rememberGraphicsLayer()
        Box(Modifier.fillMaxSize().recordBackdrop(playerBackdrop).background(AureliaPalette.backgroundBase)) {
        // Dynamic artwork-derived ambient background
        if (profile != GlassProfile.PERFORMANCE) {
            AsyncImage(
                model = EmbeddedArtRequest(track.uri),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(78.dp).graphicsLayer { alpha = if (lightMode) 0.28f else 0.46f }
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            accent.copy(alpha = if (lightMode) 0.26f else 0.34f),
                            AureliaPalette.backgroundBase.copy(alpha = if (lightMode) 0.72f else 0.68f),
                            AureliaPalette.backgroundBase.copy(alpha = if (lightMode) 0.90f else 0.88f)
                        )
                    )
                )
        )
            LiquidChrome()
        }

        var related by remember(track.id) { mutableStateOf<List<com.aurelia.player.media.OnlineTrackItem>>(emptyList()) }
        val online by viewModel.isOnline.collectAsState()
        val library by viewModel.allTracks.collectAsState()
        LaunchedEffect(track.id, online) { related = viewModel.fetchSimilarSongs(track.artist, track.title) }
        val similar = remember(track.id, library) {
            val generic = com.aurelia.player.media.MetadataEnricher.isGenericGenre(track.genre)
            library.filter {
                it.id != track.id && if (generic) it.artist == track.artist
                else com.aurelia.player.media.ArtStore.family(it.genre) == com.aurelia.player.media.ArtStore.family(track.genre)
            }.shuffled().sortedByDescending { it.artist == track.artist }.take(20)
        }
        if (storyOpen) StorySheet(viewModel, track) { storyOpen = false }
        androidx.compose.runtime.CompositionLocalProvider(LocalBackdropLayer provides playerBackdrop) {
        androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier.fillMaxSize().readableWidth(960.dp).swipeDownToClose { if (showLyrics) showLyrics = false else onClose() },
            userScrollEnabled = !showLyrics
        ) {
            item {
                Box(Modifier.fillParentMaxHeight()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Pull indicator handle
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(AureliaPalette.inkPrimary.copy(alpha = 0.28f))
            )
            Spacer(Modifier.height(8.dp))

            // Top Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                LiquidGlassButton(onClick = onClose, size = 40.dp) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Minimize", tint = AureliaPalette.inkPrimary, modifier = Modifier.size(24.dp))
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { openedAlbum = track.album }
                        .padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (showLyrics) "LYRICS" else "NOW PLAYING",
                        fontFamily = MonoFont,
                        color = if (showLyrics) AureliaPalette.accentLyric else AureliaPalette.accentMeta,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                    Text(
                        text = track.album.ifBlank { "Library" },
                        color = AureliaPalette.inkPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                LiquidGlassButton(onClick = { openedSongInfo = track }, size = 40.dp) {
                    Icon(Icons.Rounded.Info, "Song info", tint = AureliaPalette.inkPrimary, modifier = Modifier.size(19.dp))
                }
            }

            Spacer(Modifier.height(10.dp))

            if (isLandscape && !showLyrics) {
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(22.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BoxWithConstraints(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        val side = minOf(maxWidth, maxHeight).value.toInt().coerceAtMost(320)
                        ArtworkStage(
                            track = track,
                            side = side,
                            artDragX = artDragX,
                            onDragChange = { artDragX = it },
                            onDragEnd = {
                                if (artDragX < -100f) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); viewModel.next() }
                                else if (artDragX > 100f) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); viewModel.previous() }
                                artDragX = 0f
                            },
                            onDoubleTap = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                when (AureliaUiPrefs.doubleTapAction) {
                                    DoubleTapAction.FAVORITE -> {
                                        viewModel.toggleFavorite(track)
                                        flashToast(if (!track.isFavorite) "Added to Favorites" else "Removed from Favorites")
                                    }
                                    DoubleTapAction.PLAY_PAUSE -> {
                                        viewModel.togglePlayPause()
                                        flashToast(if (playing) "Paused" else "Playing")
                                    }
                                    DoubleTapAction.LYRICS -> showLyrics = true
                                    DoubleTapAction.NONE -> Unit
                                }
                            },
                            onLongPress = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                menuTrack = track
                            },
                            gestureToast = gestureToast,
                            onSeekDeltaSeconds = { deltaSec ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val maxDur = track.durationMs.coerceAtLeast(0L)
                                val target = (viewModel.positionMs.value + deltaSec * 1000L).let {
                                    if (maxDur > 0L) it.coerceIn(0L, maxDur) else it.coerceAtLeast(0L)
                                }
                                viewModel.seekTo(target)
                                flashToast(if (deltaSec > 0) "+${deltaSec}s ⏭" else "⏮ ${deltaSec}s")
                            }
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1.1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.Center
                    ) {
                        NowPlayingControlsBlock(
                            track = track,
                            playing = playing,
                            pos = pos,
                            dur = dur,
                            shuffle = shuffle,
                            repeat = repeat,
                            seekDrag = seekDrag,
                            visBands = visBands.toList(),
                            device = device,
                            onSeekDrag = { seekDrag = it },
                            onSeekDone = { seekDrag?.let { viewModel.seekTo((it * dur).toLong()) }; seekDrag = null },
                            onTogglePlay = { viewModel.togglePlayPause() },
                            onPrev = { viewModel.previous() },
                            onNext = { viewModel.next() },
                            onShuffle = { viewModel.toggleShuffle() },
                            onRepeat = { viewModel.cycleRepeat() },
                            onFavorite = { viewModel.toggleFavorite(track) },
                            onOpenArtist = { name -> openedArtist = name },
                            onOpenStory = { storyOpen = true },
                            onOpenAlbum = { openedAlbum = track.album }
                        )
                    }
                }
            } else {
                // Main Portrait Stage: Artwork OR Synced Lyrics
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (showLyrics) {
                        SyncedLyricsPanel(
                            track = track,
                            lines = lines,
                            plainLyrics = plainLyrics,
                            translatedLines = translatedLyrics,
                            translating = translatingLyrics,
                            loading = lyricsLoading,
                            source = lyricsSource,
                            activeIdx = activeLyricIdx,
                            offsetMs = lyricsOffset,
                            // Hold a line to pause; a single tap then resumes.
                            onSeek = {
                                if (!playing) viewModel.togglePlayPause()
                                else viewModel.seekTo((it + lyricsOffset).coerceAtLeast(0L))
                            },
                            onHold = {
                                if (playing) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.togglePlayPause()
                                    AureliaToast.show("Paused. Tap a line to resume")
                                }
                            },
                            onAdjustOffset = { viewModel.adjustLyricsOffset(it) },
                            onResetOffset = { viewModel.resetLyricsOffset() },
                            onFontSizeDelta = { delta ->
                                AureliaUiPrefs.lyricsFontSizeSp = (AureliaUiPrefs.lyricsFontSizeSp + delta).coerceIn(15f, 32f)
                                AureliaUiPrefs.persist(context)
                            },
                            onTranslate = {
                                if (translatedLyrics.isNotEmpty()) viewModel.translateCurrentLyrics("off")
                                else viewModel.translateCurrentLyrics(
                                    AureliaUiPrefs.lyricsTranslateLang.takeIf { it != "off" } ?: "en"
                                )
                            },
                            onManualSearch = { showManualSearch = true },
                            onClose = { showLyrics = false }
                        )
                    } else {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            BoxWithConstraints(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                val side = minOf(maxWidth, maxHeight).value.toInt().coerceAtMost(350)
                                ArtworkStage(
                                    track = track,
                                    side = side,
                                    artDragX = artDragX,
                                    onDragChange = { artDragX = it },
                                    onDragEnd = {
                                        if (artDragX < -100f) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); viewModel.next() }
                                        else if (artDragX > 100f) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); viewModel.previous() }
                                        artDragX = 0f
                                    },
                                    onDoubleTap = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        when (AureliaUiPrefs.doubleTapAction) {
                                            DoubleTapAction.FAVORITE -> {
                                                viewModel.toggleFavorite(track)
                                                flashToast(if (!track.isFavorite) "Added to Favorites" else "Removed from Favorites")
                                            }
                                            DoubleTapAction.PLAY_PAUSE -> {
                                                viewModel.togglePlayPause()
                                                flashToast(if (playing) "Paused" else "Playing")
                                            }
                                            DoubleTapAction.LYRICS -> showLyrics = true
                                            DoubleTapAction.NONE -> Unit
                                        }
                                    },
                                    onLongPress = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        menuTrack = track
                                    },
                                    gestureToast = gestureToast,
                                    onSeekDeltaSeconds = { deltaSec ->
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        val maxDur = track.durationMs.coerceAtLeast(0L)
                                        val target = (viewModel.positionMs.value + deltaSec * 1000L).let {
                                            if (maxDur > 0L) it.coerceIn(0L, maxDur) else it.coerceAtLeast(0L)
                                        }
                                        viewModel.seekTo(target)
                                        flashToast(if (deltaSec > 0) "+${deltaSec}s ⏭" else "⏮ ${deltaSec}s")
                                    }
                                )
                            }

                            // Subtle live lyric teaser (tap to open full synced lyrics)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { showLyrics = true }
                                    .padding(vertical = 4.dp, horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = activeLyricText.ifBlank { if (lyricsLoading) "Loading lyrics…" else "Swipe up or tap for lyrics" },
                                    color = if (activeLyricText.isNotBlank()) AureliaPalette.inkPrimary else AureliaPalette.inkTertiary,
                                    fontSize = if (activeLyricText.isNotBlank()) 15.5.sp else 12.sp,
                                    fontWeight = if (activeLyricText.isNotBlank()) FontWeight.SemiBold else FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            NowPlayingControlsBlock(
                                track = track,
                                playing = playing,
                                pos = pos,
                                dur = dur,
                                shuffle = shuffle,
                                repeat = repeat,
                                seekDrag = seekDrag,
                                visBands = visBands.toList(),
                                device = device,
                                onSeekDrag = { seekDrag = it },
                                onSeekDone = { seekDrag?.let { viewModel.seekTo((it * dur).toLong()) }; seekDrag = null },
                                onTogglePlay = { viewModel.togglePlayPause() },
                                onPrev = { viewModel.previous() },
                                onNext = { viewModel.next() },
                                onShuffle = { viewModel.toggleShuffle() },
                                onRepeat = { viewModel.cycleRepeat() },
                                onFavorite = { viewModel.toggleFavorite(track) },
                                onOpenArtist = { name -> openedArtist = name },
                                onOpenStory = { storyOpen = true },
                                onOpenAlbum = { openedAlbum = track.album }
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Clean bottom quick-action dock
            LiquidGlassPanel(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 24.dp,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                tier = GlassTier.FLOATING
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DockButton(Icons.Rounded.Lyrics, "Lyrics", active = showLyrics) { showLyrics = !showLyrics }
                    DockButton(Icons.Rounded.QueueMusic, "Queue", active = false) { onOpenQueue() }
                    DockButton(Icons.Rounded.GraphicEq, "EQ", active = false) { onOpenEq() }
                    DockButton(
                        Icons.Rounded.Bedtime,
                        if (sleepMin > 0) "${sleepMin}m" else "Timer",
                        active = sleepMin > 0
                    ) { viewModel.cycleSleepTimer() }
                    DockButton(Icons.Rounded.MoreHoriz, "More", active = false) { menuTrack = track }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
                }
            }
            if (!showLyrics) {
                item {
                    Text("Related songs", color = AureliaPalette.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(20.dp))
                }
                items(similar.size) { k ->
                    val t = similar[k]
                    Row(Modifier.fillMaxWidth().clickable { if (revealedSong != t.id) revealedSong = t.id else viewModel.playTrack(t, similar) }.padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        TrackArt(t, size = 46, corner = 12)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(t.title, color = AureliaPalette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(t.artist, color = artistInk(), fontSize = 12.sp, maxLines = 1)
                        }
                    }
                    if (revealedSong == t.id) RowActions(viewModel, t) { viewModel.playTrack(t, similar) }
                }
                items(related.size) { k ->
                    val item = related[k]
                    Box(Modifier.padding(horizontal = 14.dp, vertical = 3.dp)) {
                        OnlineTrackGlassRow(item = item, inLibrary = viewModel.findLocalMatch(item.artist, item.title) != null, onClick = {
                            val local = viewModel.findLocalMatch(item.artist, item.title)
                            if (local != null) menuTrack = local
                            else com.aurelia.player.media.InternetMusicService.openInYtDlp(context, item.artist, item.title)
                        })
                    }
                }
                if (!online) item {
                    Text("Connect to the internet for more related songs.", color = AureliaPalette.inkSecondary,
                        fontSize = 12.sp, modifier = Modifier.padding(20.dp))
                }
            }
        }
        }
    }
}

@Composable
private fun DockButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val accent = LocalAdaptiveAccent.current
    val tint = if (active) accent else AureliaPalette.inkSecondary
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(2.dp))
        Text(label, color = tint, fontSize = 10.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
private fun ArtworkStage(
    track: Track,
    side: Int,
    artDragX: Float,
    onDragChange: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDoubleTap: () -> Unit,
    onLongPress: () -> Unit,
    gestureToast: String?,
    onSeekDeltaSeconds: ((Int) -> Unit)? = null
) {
    val animatedOffset by animateFloatAsState(
        targetValue = artDragX,
        animationSpec = spring(stiffness = 900f, dampingRatio = 0.85f),
        label = "artSlide"
    )
    // The gesture code outlives recompositions, so it must read the latest drag position and callbacks.
    val latestX = androidx.compose.runtime.rememberUpdatedState(artDragX)
    val latestChange = androidx.compose.runtime.rememberUpdatedState(onDragChange)
    val latestEnd = androidx.compose.runtime.rememberUpdatedState(onDragEnd)
    Box(
        modifier = Modifier
            .size(side.dp)
            .offset { IntOffset(animatedOffset.roundToInt(), 0) }
            .graphicsLayer {
                rotationZ = (animatedOffset / 28f).coerceIn(-6f, 6f)
            }
            .pointerInput(track.id) {
                detectHorizontalDragGestures(
                    onDragEnd = { latestEnd.value() },
                    onDragCancel = { latestEnd.value() }
                ) { _, amount ->
                    latestChange.value((latestX.value + amount * 1.4f).coerceIn(-320f, 320f))
                }
            }
            .pointerInput(track.id) {
                detectTapGestures(
                    onDoubleTap = { offset ->
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        when {
                            onSeekDeltaSeconds != null && offset.x < w * 0.30f -> onSeekDeltaSeconds(-SeekPrefs.seconds)
                            onSeekDeltaSeconds != null && offset.x > w * 0.70f -> onSeekDeltaSeconds(SeekPrefs.seconds)
                            else -> onDoubleTap()
                        }
                    },
                    onLongPress = { onLongPress() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        // The new cover glides in as the old one fades away.
        androidx.compose.animation.Crossfade(targetState = track, animationSpec = tween(320), label = "artChange") { shown ->
            val enter = remember(shown.id) { androidx.compose.animation.core.Animatable(0.9f) }
            androidx.compose.runtime.LaunchedEffect(shown.id) { enter.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 300f)) }
            Box(Modifier.graphicsLayer { scaleX = enter.value; scaleY = enter.value }) {
                TrackArt(track = shown, size = side, corner = 36, elevation = 22)
            }
        }
        // Glass rim and highlight over the cover.
        Box(Modifier.matchParentSize().liquid3d(36.dp, LocalAdaptiveAccent.current, false, 0.7f, 0f))
        AnimatedVisibility(
            visible = gestureToast != null,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(240))
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xCC0A111F))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(gestureToast.orEmpty(), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun NowPlayingControlsBlock(
    track: Track,
    playing: Boolean,
    pos: Long,
    dur: Long,
    shuffle: Boolean,
    repeat: Int,
    seekDrag: Float?,
    visBands: List<Float>,
    device: String?,
    onSeekDrag: (Float) -> Unit,
    onSeekDone: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    onFavorite: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenStory: () -> Unit,
    onOpenAlbum: () -> Unit
) {
    val accent = LocalAdaptiveAccent.current
    // Figma "Player v2": controls sit on the backdrop, centred.
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        // Title + Favorite
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    modifier = Modifier.clickable(onClick = onOpenStory),
                    text = track.title,
                    color = AureliaPalette.inkPrimary,
                    fontSize = 26.sp,
                    fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    artistsOf(track).forEachIndexed { index, name ->
                        Text(
                            (if (index > 0) ",  " else "") + name,
                            color = AureliaPalette.inkSecondary, fontSize = 15.sp, maxLines = 1,
                            modifier = Modifier.clickable { onOpenArtist(name) }
                        )
                    }
                }
            }
        }

        if (device != null) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Rounded.Headphones, null, tint = AureliaPalette.inkTertiary, modifier = Modifier.size(13.dp))
                Text(device, color = AureliaPalette.inkTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        // Subtle live audio visualizer strip
        if (visBands.isNotEmpty() && playing) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth().height(16.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.Bottom
            ) {
                visBands.take(24).forEach { v ->
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height((2f + v * 14f).dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.35f + v * 0.55f))
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        val progress = seekDrag ?: if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
        GlassSeek(
            value = progress,
            accent = accent,
            onDrag = onSeekDrag,
            onDone = onSeekDone
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val displayPos = seekDrag?.let { (it * dur).toLong() } ?: pos
            Text(fmtTime(displayPos), color = AureliaPalette.inkSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, fontFamily = MonoFont)
            Text("-${fmtTime(max(0L, dur - displayPos))}", color = AureliaPalette.inkSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, fontFamily = MonoFont)
        }

        Spacer(Modifier.height(10.dp))

        // Transport Controls Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiquidGlassButton(onClick = onPrev, size = 66.dp, dome = true) {
                Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color(0xFF12336F), modifier = Modifier.size(28.dp))
            }
            LiquidGlassButton(onClick = onTogglePlay, size = 86.dp, highlighted = true) {
                Icon(
                    if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    "Play or Pause",
                    tint = Color.White,
                    modifier = Modifier.size(34.dp)
                )
            }
            LiquidGlassButton(onClick = onNext, size = 66.dp, dome = true) {
                Icon(Icons.Rounded.SkipNext, "Next", tint = Color(0xFF12336F), modifier = Modifier.size(28.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        val songCountry = com.aurelia.player.media.Countries.code(track.artist)
        val flagTransition = androidx.compose.animation.core.rememberInfiniteTransition(label = "flagWind")
        val flagSway by flagTransition.animateFloat(
            initialValue = -7f, targetValue = 7f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                animation = androidx.compose.animation.core.tween(1350, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
            ), label = "flagSway"
        )
        val flagRipple by flagTransition.animateFloat(
            initialValue = -20f, targetValue = 20f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                animation = androidx.compose.animation.core.tween(920, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
            ), label = "flagRipple"
        )
        val flagBreath by flagTransition.animateFloat(
            initialValue = 0.93f, targetValue = 1.05f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                animation = androidx.compose.animation.core.tween(1100, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
            ), label = "flagBreath"
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (songCountry.length == 2) {
                Text(
                    text = com.aurelia.player.media.Countries.flag(songCountry),
                    fontSize = 20.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { openPlayerRequest = "country:$songCountry" }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .graphicsLayer {
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                            rotationZ = flagSway
                            rotationY = flagRipple
                            scaleX = flagBreath
                            cameraDistance = 10f * density
                        }
                )
            } else {
                Spacer(Modifier.width(30.dp))
            }
            HorizontalStarRatingBar(trackId = track.id)
            Spacer(Modifier.width(30.dp))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            LiquidGlassButton(onClick = onShuffle, size = 40.dp) {
                Icon(
                    Icons.Rounded.Shuffle,
                    "Shuffle",
                    tint = if (shuffle) accent else AureliaPalette.inkTertiary,
                    modifier = Modifier.size(20.dp)
                )
            }
            LiquidGlassButton(onClick = onFavorite, size = 42.dp) {
                Icon(
                    imageVector = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Favorite",
                    tint = if (track.isFavorite) AureliaPalette.favorite else AureliaPalette.inkPrimary,
                    modifier = Modifier.size(21.dp)
                )
            }
            LiquidGlassButton(onClick = onRepeat, size = 40.dp) {
                Icon(
                    when (repeat) {
                        1 -> Icons.Rounded.RepeatOne
                        else -> Icons.Rounded.Repeat
                    },
                    "Repeat",
                    tint = if (repeat == 0) AureliaPalette.inkTertiary else accent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SyncedLyricsPanel(
    track: Track,
    lines: List<com.aurelia.player.media.LyricLine>,
    plainLyrics: String?,
    translatedLines: List<String>,
    translating: Boolean,
    loading: Boolean,
    source: String?,
    activeIdx: Int,
    offsetMs: Long,
    onSeek: (Long) -> Unit,
    onHold: () -> Unit,
    onAdjustOffset: (Long) -> Unit,
    onResetOffset: () -> Unit,
    onFontSizeDelta: (Float) -> Unit,
    onTranslate: () -> Unit,
    onManualSearch: () -> Unit,
    onClose: () -> Unit
) {
    val accent = LocalAdaptiveAccent.current
    val listState = rememberLazyListState()
    var autoFollow by remember(track.id) { mutableStateOf(true) }

    val isUserDragging by listState.interactionSource.collectIsDraggedAsState()

    LaunchedEffect(isUserDragging) {
        if (isUserDragging) autoFollow = false
        else if (!autoFollow) {
            kotlinx.coroutines.delay(4000)
            autoFollow = true
        }
    }

    LaunchedEffect(activeIdx, autoFollow, track.id) {
        if (autoFollow && activeIdx >= 0 && lines.isNotEmpty()) {
            listState.animateScrollToItem(index = activeIdx, scrollOffset = -listState.layoutInfo.viewportSize.height * 2 / 5)
        }
    }

    LiquidGlassPanel(
        modifier = Modifier.fillMaxSize(),
        cornerRadius = 28.dp,
        contentPadding = PaddingValues(14.dp),
        tier = GlassTier.SURFACE
    ) {
        // Lyrics Toolbar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    track.title,
                    color = AureliaPalette.inkPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    source ?: if (loading) "Searching…" else "No lyrics source",
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                LiquidGlassButton(onClick = { onFontSizeDelta(-2f) }, size = 32.dp) {
                    Icon(Icons.Rounded.TextDecrease, "Smaller", tint = AureliaPalette.inkPrimary, modifier = Modifier.size(16.dp))
                }
                LiquidGlassButton(onClick = { onFontSizeDelta(2f) }, size = 32.dp) {
                    Icon(Icons.Rounded.TextIncrease, "Larger", tint = AureliaPalette.inkPrimary, modifier = Modifier.size(16.dp))
                }
                LiquidGlassButton(onClick = onTranslate, size = 32.dp, highlighted = translatedLines.isNotEmpty() || translating) {
                    Icon(Icons.Rounded.Translate, "Translate lyrics", tint = if (translatedLines.isNotEmpty()) Color(0xFF0A1729) else AureliaPalette.inkPrimary, modifier = Modifier.size(16.dp))
                }
                LiquidGlassButton(onClick = onManualSearch, size = 32.dp) {
                    Icon(Icons.Rounded.Search, "Search lyrics", tint = AureliaPalette.inkPrimary, modifier = Modifier.size(16.dp))
                }
            }
        }

        // Sync offset bar for synced lyrics
        if (lines.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    LiquidGlassCapsule(selected = false, onClick = { onAdjustOffset(-500L) }, contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp)) {
                        Text("-0.5s", color = AureliaPalette.inkSecondary, fontSize = 11.sp)
                    }
                    Text(
                        text = if (offsetMs == 0L) "Sync 0.0s" else "Sync ${"%+.1f".format(offsetMs / 1000f)}s",
                        color = if (offsetMs == 0L) AureliaPalette.inkTertiary else accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(onClick = onResetOffset)
                    )
                    LiquidGlassCapsule(selected = false, onClick = { onAdjustOffset(500L) }, contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp)) {
                        Text("+0.5s", color = AureliaPalette.inkSecondary, fontSize = 11.sp)
                    }
                }
                if (!autoFollow) {
                    LiquidGlassCapsule(selected = true, onClick = { autoFollow = true }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Text("Follow", color = AureliaPalette.inkPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        LiquidGlassDivider()

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = accent, modifier = Modifier.size(30.dp))
                    }
                }
                lines.isNotEmpty() -> {
                    val fSize = AureliaUiPrefs.lyricsFontSizeSp
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 28.dp, horizontal = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        itemsIndexed(lines, key = { idx, _ -> "syn_$idx" }) { idx, line ->
                            val isActive = idx == activeIdx
                            val trans = translatedLines.getOrNull(idx)?.takeIf { it.isNotBlank() && !it.equals(line.text, true) }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateContentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .combinedClickable(
                                        onClick = { onSeek(line.timeMs); autoFollow = true },
                                        onLongClick = onHold
                                    )
                                    .padding(vertical = 2.dp, horizontal = 4.dp)
                            ) {
                                Text(
                                    text = line.text,
                                    color = if (isActive) AureliaPalette.inkPrimary else AureliaPalette.inkTertiary,
                                    fontSize = if (isActive) fSize.sp else (fSize * 0.78f).sp,
                                    lineHeight = if (isActive) (fSize * 1.30f).sp else (fSize * 1.1f).sp,
                                    fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold
                                )
                                if (trans != null) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = trans,
                                        color = if (lightMode) (if (isActive) Color(0xFF0A55A8) else Color(0xFF2B4C78))
                                            else (if (isActive) Color(0xFF9BE7FF) else Color(0xC2CBE4FF)),
                                        fontSize = if (isActive) (fSize * 0.68f).sp else (fSize * 0.58f).sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
                !plainLyrics.isNullOrBlank() -> {
                    val fSize = (AureliaUiPrefs.lyricsFontSizeSp * 0.8f).coerceIn(14f, 24f)
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 16.dp, horizontal = 6.dp)
                    ) {
                        Text(
                            text = plainLyrics,
                            color = AureliaPalette.inkPrimary,
                            fontSize = fSize.sp,
                            lineHeight = (fSize * 1.5f).sp
                        )
                    }
                }
                else -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("No lyrics found automatically.", color = AureliaPalette.inkSecondary, fontSize = 14.sp)
                        Spacer(Modifier.height(10.dp))
                        LiquidGlassCapsule(selected = true, onClick = onManualSearch) {
                            Icon(Icons.Rounded.Search, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(16.dp))
                            Text("Search Manually", color = AureliaPalette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ManualLyricsSearchDialog(
    track: Track,
    viewModel: PlayerViewModel,
    onDismiss: () -> Unit
) {
    val accent = LocalAdaptiveAccent.current
    val scope = rememberCoroutineScope()
    var titleQuery by remember { mutableStateOf(track.title) }
    var artistQuery by remember { mutableStateOf(track.artist) }
    var results by remember { mutableStateOf<List<LyricsCandidate>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        LiquidGlassPanel(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 26.dp,
            contentPadding = PaddingValues(18.dp),
            tier = GlassTier.PROMINENT
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Search Lyrics", color = AureliaPalette.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Icon(Icons.Rounded.Close, "Close", tint = AureliaPalette.inkSecondary, modifier = Modifier.size(20.dp).clickable(onClick = onDismiss))
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = titleQuery,
                onValueChange = { titleQuery = it },
                label = { Text("Song Title", color = AureliaPalette.inkSecondary) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accent,
                    unfocusedBorderColor = AureliaPalette.divider,
                    focusedTextColor = AureliaPalette.inkPrimary,
                    unfocusedTextColor = AureliaPalette.inkPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = artistQuery,
                onValueChange = { artistQuery = it },
                label = { Text("Artist", color = AureliaPalette.inkSecondary) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accent,
                    unfocusedBorderColor = AureliaPalette.divider,
                    focusedTextColor = AureliaPalette.inkPrimary,
                    unfocusedTextColor = AureliaPalette.inkPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            LiquidGlassCapsule(
                selected = true,
                onClick = {
                    searching = true
                    scope.launch {
                        results = viewModel.searchLyricsCandidates(artistQuery, titleQuery)
                        searching = false
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Spacer(Modifier.weight(1f))
                Text(if (searching) "Searching…" else "Search LRCLIB", color = AureliaPalette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Column(Modifier.height(220.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                results.forEach { cand ->
                    LiquidGlassPanel(
                        modifier = Modifier.fillMaxWidth().clickable {
                            val chosen = cand.syncedLyrics ?: cand.plainLyrics ?: return@clickable
                            viewModel.applyManualLyrics(track, chosen, if (cand.syncedLyrics != null) "LRCLIB (Manual Synced)" else "LRCLIB (Manual)")
                            onDismiss()
                        },
                        cornerRadius = 14.dp,
                        contentPadding = PaddingValues(10.dp),
                        tier = GlassTier.SUBTLE
                    ) {
                        Text(cand.title, color = AureliaPalette.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                        Text(
                            "${cand.artist} • ${if (cand.syncedLyrics != null) "Synced" else "Plain"}",
                            color = AureliaPalette.inkSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                }
            }
        }
    }
}

/** Transparent optical Liquid Glass Up Next Queue with smooth swipe-down dismiss, swipe-to-remove & drag reorder. */
@Composable
fun AureliaQueue(viewModel: PlayerViewModel, onClose: () -> Unit) {
    val queue by viewModel.queue.collectAsState()
    val current by viewModel.currentTrack.collectAsState()
    val accent = LocalAdaptiveAccent.current
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val smoothOffsetY by animateFloatAsState(
        targetValue = dragOffsetY,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "queueSwipeY"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .swipeDownToClose(onClose)
            .clickable(remember { MutableInteractionSource() }, null) {}
            .background(AureliaPalette.backgroundBase)
            .offset { IntOffset(0, smoothOffsetY.roundToInt().coerceAtLeast(0)) }
    ) {
        // Blurred album art atmospheric tint behind transparent glass
        current?.let { track ->
            AsyncImage(
                model = EmbeddedArtRequest(track.uri),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(42.dp)
                    .alpha(0.32f)
            )
        }
        LiquidGlassPanel(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            cornerRadius = 30.dp,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            tier = GlassTier.PROMINENT
        ) {
            // Centered swipe-down grab handle to dismiss Queue smoothly
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { dragOffsetY = 0f },
                            onVerticalDrag = { _, d -> dragOffsetY = (dragOffsetY + d).coerceAtLeast(0f) },
                            onDragEnd = {
                                if (dragOffsetY > 140f) onClose()
                                dragOffsetY = 0f
                            },
                            onDragCancel = { dragOffsetY = 0f }
                        )
                    }
                    .clickable(onClick = onClose)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(46.dp)
                        .height(4.5.dp)
                        .clip(CircleShape)
                        .background(AureliaPalette.inkPrimary.copy(alpha = 0.42f))
                )
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Up Next", color = AureliaPalette.inkPrimary, fontSize = 23.sp, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold)
                    Text("${queue.size} tracks • Swipe down to close", color = AureliaPalette.inkSecondary, fontSize = 12.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiquidGlassCapsule(selected = false, onClick = {
                        viewModel.createPlaylist("Saved Queue", queue.map { it.id }, "user", "Saved from Up Next")
                    }) {
                        Text("Save", color = AureliaPalette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    LiquidGlassCapsule(selected = false, onClick = { viewModel.clearUpcoming() }) {
                        Text("Clear", color = AureliaPalette.inkSecondary, fontSize = 12.sp)
                    }
                }
            }

            QueueSources(viewModel)
            LiquidGlassDivider()
            Spacer(Modifier.height(6.dp))

            Text(
                "Swipe row to remove • Drag handle to reorder",
                Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                color = AureliaPalette.inkTertiary,
                fontSize = 11.sp
            )

            val queueState = androidx.compose.foundation.lazy.rememberLazyListState(
                initialFirstVisibleItemIndex = queue.indexOfFirst { it.id == current?.id }.coerceAtLeast(0))
            LazyColumn(
                state = queueState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
            items(queue.size, key = { i -> "q_${i}_${queue[i].id}" }) { i ->
                val t = queue.getOrNull(i) ?: return@items
                val isCurrent = t.id == current?.id
                var x by remember(t.id, i) { mutableFloatStateOf(0f) }
                var y by remember(t.id, i) { mutableFloatStateOf(0f) }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(62.dp)
                        .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isCurrent) accent.copy(alpha = if (lightMode) 0.16f else 0.22f) else Color.Transparent)
                        .pointerInput(i, queue) {
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    if (abs(x) > size.width / 3f) viewModel.removeFromQueue(i)
                                    x = 0f
                                },
                                onDragCancel = { x = 0f }
                            ) { _, d -> x += d }
                        }
                        .clickable { menuTrack = t }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TrackArt(t, size = 46, corner = 12)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(
                            t.title,
                            color = if (isCurrent) accent else AureliaPalette.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                        Text(t.artist, color = artistInk(), maxLines = 1, fontSize = 12.sp)
                    }
                    Icon(
                        imageVector = Icons.Rounded.DragHandle,
                        contentDescription = "Reorder",
                        tint = AureliaPalette.inkTertiary,
                        modifier = Modifier
                            .pointerInput(i, queue) {
                                detectVerticalDragGestures(
                                    onDragEnd = {
                                        val to = (i + (y / 62.dp.toPx()).roundToInt()).coerceIn(0, queue.lastIndex)
                                        y = 0f
                                        if (to != i) viewModel.moveQueueItem(i, to)
                                    },
                                    onDragCancel = { y = 0f }
                                ) { change, d -> change.consume(); y += d }
                            }
                            .padding(10.dp)
                            .size(22.dp)
                    )
                }
            }
        }
    }
}
}

/** Slim glass seek track with glowing active line & tactile knob. */
@Composable
private fun GlassSeek(value: Float, accent: Color, onDrag: (Float) -> Unit, onDone: () -> Unit) {
    val drag by rememberUpdatedState(onDrag)
    val done by rememberUpdatedState(onDone)
    val trackBg = AureliaPalette.inkPrimary.copy(alpha = 0.20f)
    val activeColor = accent
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(34.dp)
            .pointerInput(Unit) {
                detectTapGestures { drag((it.x / size.width).coerceIn(0f, 1f)); done() }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = { done() },
                    onDragCancel = { done() }
                ) { change, _ ->
                    drag((change.position.x / size.width).coerceIn(0f, 1f))
                }
            }
    ) {
        val y = center.y
        val x = size.width * value.coerceIn(0f, 1f)
        val stroke = 5.dp.toPx()
        drawLine(trackBg, Offset(0f, y), Offset(size.width, y), stroke, StrokeCap.Round)
        drawLine(activeColor, Offset(0f, y), Offset(x, y), stroke, StrokeCap.Round)
        drawCircle(activeColor.copy(alpha = 0.28f), 12.dp.toPx(), Offset(x, y))
        drawCircle(Color.White, 6.5.dp.toPx(), Offset(x, y))
    }
}
