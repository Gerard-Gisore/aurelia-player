package com.aurelia.player.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.aurelia.player.data.Track
import com.aurelia.player.media.EmbeddedArtRequest
import com.aurelia.player.ui.glass.GlassTier
import com.aurelia.player.ui.glass.LiquidGlassPanel
import com.aurelia.player.ui.glass.LocalAdaptiveAccent
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

fun formatDuration(ms: Long): String {
    val s = max(0L, ms / 1000L)
    return "%d:%02d".format(s / 60L, s % 60L)
}

@Composable
internal fun TrackArt(
    track: Track,
    size: Int,
    corner: Int = 14,
    modifier: Modifier = Modifier,
    elevation: Int = 0
) {
    val accent = LocalAdaptiveAccent.current
    val shape = RoundedCornerShape(corner.dp)
    val shadowMod = if (elevation > 0) {
        Modifier.shadow(
            elevation = elevation.dp,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = 0.45f),
            spotColor = accent.copy(alpha = 0.30f)
        )
    } else Modifier

    Box(
        modifier = modifier
            .size(size.dp)
            .then(shadowMod)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        accent.copy(alpha = if (lightMode) 0.25f else 0.30f),
                        if (lightMode) Color(0xFFDCE4F2) else Color(0xFF1A2336)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = AureliaPalette.inkSecondary.copy(alpha = 0.6f),
            modifier = Modifier.size((size * 0.38f).dp)
        )
        SavedCover(track.uri)
        AsyncImage(
            model = EmbeddedArtRequest(track.uri),
            contentDescription = track.album,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/** Responsive square artwork filling parent width (ideal for grid cards & hero banners). */
@Composable
internal fun ResponsiveTrackArt(
    track: Track?,
    corner: Int = 18,
    modifier: Modifier = Modifier,
    isCircular: Boolean = false
) {
    val accent = LocalAdaptiveAccent.current
    val shape = if (isCircular) CircleShape else RoundedCornerShape(corner.dp)
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        accent.copy(alpha = if (lightMode) 0.22f else 0.32f),
                        if (lightMode) Color(0xFFDDE5F3) else Color(0xFF182235)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isCircular) Icons.Rounded.Person else Icons.Rounded.Album,
            contentDescription = null,
            tint = AureliaPalette.inkSecondary.copy(alpha = 0.65f),
            modifier = Modifier.fillMaxSize(0.38f)
        )
        if (track != null) {
            SavedCover(track.uri)
            AsyncImage(
                model = EmbeddedArtRequest(track.uri),
                contentDescription = track.album,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * 2x2 Artwork Collage for playlists & smart mixes.
 * Falls back cleanly to a single cover or styled icon when fewer tracks exist.
 */
@Composable
fun ArtworkCollage(
    tracks: List<Track>,
    modifier: Modifier = Modifier,
    corner: Int = 18
) {
    val accent = LocalAdaptiveAccent.current
    val uniqueAlbums = remember(tracks) {
        tracks.distinctBy { "${it.album}|${it.artist}" }.take(4)
    }
    val shape = RoundedCornerShape(corner.dp)

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        accent.copy(alpha = if (lightMode) 0.28f else 0.36f),
                        if (lightMode) Color(0xFFDCE4F2) else Color(0xFF151E31)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        when {
            uniqueAlbums.size >= 4 -> {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            SavedCover(uniqueAlbums[0].uri)
                            AsyncImage(
                                model = EmbeddedArtRequest(uniqueAlbums[0].uri),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            SavedCover(uniqueAlbums[1].uri)
                            AsyncImage(
                                model = EmbeddedArtRequest(uniqueAlbums[1].uri),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            SavedCover(uniqueAlbums[2].uri)
                            AsyncImage(
                                model = EmbeddedArtRequest(uniqueAlbums[2].uri),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            SavedCover(uniqueAlbums[3].uri)
                            AsyncImage(
                                model = EmbeddedArtRequest(uniqueAlbums[3].uri),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
            uniqueAlbums.isNotEmpty() -> {
                Icon(
                    imageVector = Icons.Rounded.QueueMusic,
                    contentDescription = null,
                    tint = AureliaPalette.inkSecondary.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxSize(0.4f)
                )
                SavedCover(uniqueAlbums.first().uri)
                AsyncImage(
                    model = EmbeddedArtRequest(uniqueAlbums.first().uri),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> {
                Icon(
                    imageVector = Icons.Rounded.QueueMusic,
                    contentDescription = null,
                    tint = AureliaPalette.inkPrimary.copy(alpha = 0.72f),
                    modifier = Modifier.fillMaxSize(0.42f)
                )
            }
        }
    }
}

/**
 * Clean, Oto Music-inspired song row with:
 * - Album artwork or subtle placeholder
 * - Song title, artist (+ album in comfortable mode)
 * - Favorite indicator
 * - Duration / active playing indicator
 * - Contextual 3-dot menu button
 * - Optional multi-select checkbox
 * - Configurable swipe-left/right gesture with clear visual hint
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRowItem(
    track: Track,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    showAlbum: Boolean = true,
    trackNumber: Int? = null,
    compact: Boolean = AureliaUiPrefs.compactSongRows,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = { menuTrack = track },
    onMenuClick: (() -> Unit)? = { menuTrack = track },
    onSwipeAction: ((SwipeTrackAction) -> Unit)? = null
) {
    val accent = LocalAdaptiveAccent.current
    val haptic = LocalHapticFeedback.current
    var dragOffset by remember(track.id) { mutableFloatStateOf(0f) }

    val rowBg by animateColorAsState(
        targetValue = when {
            selected -> accent.copy(alpha = if (lightMode) 0.18f else 0.24f)
            isCurrent -> accent.copy(alpha = if (lightMode) 0.11f else 0.15f)
            else -> Color.Transparent
        },
        animationSpec = tween(180),
        label = "rowBg"
    )

    val swipeRight = AureliaUiPrefs.swipeRightAction
    val swipeLeft = AureliaUiPrefs.swipeLeftAction
    val enableSwipe = onSwipeAction != null && !selectionMode && (swipeRight != SwipeTrackAction.NONE || swipeLeft != SwipeTrackAction.NONE)

    val artSize = if (compact) 42 else 50
    val vPad = if (compact) 6.dp else 8.dp

    val swipeMod = if (enableSwipe) {
        Modifier.pointerInput(track.id, swipeRight, swipeLeft) {
            detectHorizontalDragGestures(
                onDragEnd = {
                    val threshold = size.width * 0.24f
                    if (dragOffset > threshold && swipeRight != SwipeTrackAction.NONE) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onSwipeAction?.invoke(swipeRight)
                    } else if (dragOffset < -threshold && swipeLeft != SwipeTrackAction.NONE) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onSwipeAction?.invoke(swipeLeft)
                    }
                    dragOffset = 0f
                },
                onDragCancel = { dragOffset = 0f }
            ) { _, amount ->
                val maxSlide = size.width * 0.32f
                dragOffset = (dragOffset + amount).coerceIn(-maxSlide, maxSlide)
            }
        }
    } else Modifier

    Box(modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))) {
        if (abs(dragOffset) > 12f) {
            val isRight = dragOffset > 0f
            val action = if (isRight) swipeRight else swipeLeft
            val icon = when (action) {
                SwipeTrackAction.FAVORITE -> if (track.isFavorite) Icons.Rounded.FavoriteBorder else Icons.Rounded.Favorite
                SwipeTrackAction.PLAY_NEXT -> Icons.Rounded.PlayArrow
                SwipeTrackAction.ADD_QUEUE -> Icons.Rounded.PlaylistAdd
                SwipeTrackAction.NONE -> Icons.Rounded.PlayArrow
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(accent.copy(alpha = 0.24f))
                    .padding(horizontal = 18.dp),
                contentAlignment = if (isRight) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(icon, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(18.dp))
                    Text(action.label, color = AureliaPalette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(dragOffset.roundToInt(), 0) }
                .then(swipeMod)
                .clip(RoundedCornerShape(16.dp))
                .background(rowBg)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongClick?.invoke()
                    }
                )
                .padding(horizontal = 8.dp, vertical = vPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (selectionMode) {
                Icon(
                    imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (selected) accent else AureliaPalette.inkTertiary,
                    modifier = Modifier.size(22.dp)
                )
            } else if (trackNumber != null) {
                Text(
                    text = trackNumber.toString(),
                    color = if (isCurrent) accent else AureliaPalette.inkTertiary,
                    fontSize = 13.sp,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(24.dp)
                )
            } else {
                TrackArt(track = track, size = artSize, corner = if (compact) 10 else 12)
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = if (isCurrent) accent else AureliaPalette.inkPrimary,
                    fontSize = if (compact) 13.5.sp else 14.5.sp,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                val subtitle = if (!compact && showAlbum && track.album.isNotBlank() && !track.album.equals("Unknown Album", true)) {
                    "${track.artist} • ${track.album}"
                } else {
                    track.artist
                }
                Text(
                    text = subtitle,
                    color = artistInk(),
                    fontSize = if (compact) 11.5.sp else 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (track.isFavorite && !selectionMode) {
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = "Favorite",
                    tint = AureliaPalette.favorite,
                    modifier = Modifier.size(14.dp)
                )
            }

            Text(
                text = formatDuration(track.durationMs),
                color = if (isCurrent) accent else AureliaPalette.inkTertiary,
                fontSize = 11.5.sp,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
            )

            InlineStarBadge(trackId = track.id, modifier = Modifier.padding(end = 4.dp))
            if (onMenuClick != null && !selectionMode) {
                IconButton(
                    onClick = onMenuClick,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Track options",
                        tint = AureliaPalette.inkTertiary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun AlbumGridCard(
    albumTitle: String,
    artist: String,
    year: Int,
    trackCount: Int,
    sampleTrack: Track,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidGlassPanel(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
        cornerRadius = 20.dp,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(10.dp),
        tier = GlassTier.SURFACE
    ) {
        ResponsiveTrackArt(track = sampleTrack, corner = 14)
        Spacer(Modifier.height(8.dp))
        Text(
            text = albumTitle.ifBlank { "Unknown Album" },
            color = AureliaPalette.inkPrimary,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = artist.ifBlank { "Unknown Artist" },
            color = AureliaPalette.inkSecondary,
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val meta = buildString {
            if (year > 0) append("$year • ")
            append("$trackCount ${if (trackCount == 1) "track" else "tracks"}")
        }
        Text(
            text = meta,
            color = AureliaPalette.inkTertiary,
            fontSize = 10.5.sp,
            maxLines = 1
        )
    }
}

@Composable
fun ArtistGridCard(
    artistName: String,
    trackCount: Int,
    albumCount: Int,
    sampleTrack: Track,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidGlassPanel(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
        cornerRadius = 22.dp,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
        tier = GlassTier.SURFACE
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(Modifier.fillMaxWidth(0.82f)) {
                ResponsiveTrackArt(track = sampleTrack, isCircular = true, modifier = Modifier.fillMaxWidth())
                ArtistPhoto(artistName, Modifier.matchParentSize().clip(androidx.compose.foundation.shape.CircleShape))
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = artistName.ifBlank { "Unknown Artist" },
                color = AureliaPalette.inkPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Text(
                text = "$albumCount ${if (albumCount == 1) "album" else "albums"} • $trackCount songs",
                color = AureliaPalette.inkTertiary,
                fontSize = 10.5.sp,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
    }
}

/** Downloaded cover, drawn under the embedded one so it only shows when the file has none. */
@Composable
internal fun SavedCover(uri: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val file = com.aurelia.player.media.ArtStore.trackArt(context, uri)
    if (file.exists()) AsyncImage(model = file, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
}
