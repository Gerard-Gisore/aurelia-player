package com.aurelia.player.ui
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val GoldStarColor = Color(0xFFFFD54F)
val GoldStarDeep = Color(0xFFFFB300)

/**
 * Persistent 1-5 gold star rating store (independent of Favorite hearts).
 */
object SongRatings {
    private const val PREFS = "aurelia_song_ratings"
    private var loaded = false
    val ratings = mutableStateMapOf<Long, Int>()

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        runCatching {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs.all.forEach { (k, v) ->
                val id = k.toLongOrNull() ?: return@forEach
                val value = (v as? Int) ?: return@forEach
                if (value in 1..5) ratings[id] = value
            }
        }
    }

    fun get(context: Context, trackId: Long): Int {
        ensureLoaded(context)
        return ratings[trackId] ?: 0
    }

    fun set(context: Context, trackId: Long, stars: Int) {
        ensureLoaded(context)
        val clamped = stars.coerceIn(0, 5)
        if (clamped == 0) {
            ratings.remove(trackId)
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(trackId.toString()).apply()
        } else {
            ratings[trackId] = clamped
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(trackId.toString(), clamped).apply()
        }
    }
}

/**
 * Poweramp-style vertical sliding Liquid Glass 1-5 Gold Star Rating bar.
 * Top star = 5, bottom star = 1. Supports tap or smooth vertical sliding with haptic feedback.
 */
@Composable
fun VerticalStarRatingBar(
    trackId: Long,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    SongRatings.ensureLoaded(context)
    val currentRating = SongRatings.ratings[trackId] ?: 0

    fun starsFromY(y: Float, height: Float): Int {
        if (height <= 0f) return currentRating
        val fraction = (1f - (y / height)).coerceIn(0f, 1f)
        return ((fraction * 5f).toInt() + 1).coerceIn(1, 5)
    }

    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.16f),
                        Color(0xFF14182D).copy(alpha = 0.65f)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.55f),
                        GoldStarColor.copy(alpha = if (currentRating > 0) 0.55f else 0.18f),
                        Color.White.copy(alpha = 0.30f)
                    )
                ),
                shape = shape
            )
            .pointerInput(trackId) {
                detectTapGestures { offset ->
                    val tapped = starsFromY(offset.y, size.height.toFloat())
                    val next = if (tapped == currentRating) 0 else tapped
                    SongRatings.set(context, trackId, if (SongRatings.get(context, trackId) == next) 0 else next)
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
            .pointerInput(trackId) {
                detectVerticalDragGestures { change, _ ->
                    change.consume()
                    val dragged = starsFromY(change.position.y, size.height.toFloat())
                    if (dragged != SongRatings.ratings[trackId]) {
                        SongRatings.set(context, trackId, if (SongRatings.get(context, trackId) == dragged) 0 else dragged)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }
            }
            .padding(horizontal = 7.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            for (star in 5 downTo 1) {
                val active = star <= currentRating
                val scale by animateFloatAsState(
                    targetValue = if (active) 1.18f else 0.92f,
                    animationSpec = spring(dampingRatio = 0.45f, stiffness = 460f),
                    label = "star_$star"
                )
                Icon(
                    imageVector = if (active) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    contentDescription = "$star stars",
                    tint = if (active) GoldStarColor else Color.White.copy(alpha = 0.42f),
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                )
            }
        }
    }
}

/** Compact gold star badge for song rows across Home, Library, Search, Queue, Genres, and Countries. */
@Composable
fun InlineStarBadge(trackId: Long, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    SongRatings.ensureLoaded(context)
    val rating = SongRatings.ratings[trackId] ?: 0
    if (rating <= 0) return
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(GoldStarDeep.copy(alpha = 0.22f))
            .border(0.75.dp, GoldStarColor.copy(alpha = 0.55f), RoundedCornerShape(50))
            .padding(horizontal = 5.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Star,
            contentDescription = null,
            tint = GoldStarColor,
            modifier = Modifier.size(10.dp)
        )
        Text(
            text = "$rating",
            color = GoldStarColor,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold
        )
    }
}


@androidx.compose.runtime.Composable
fun HorizontalStarRatingBar(
    trackId: Long,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    androidx.compose.runtime.LaunchedEffect(trackId) { SongRatings.ensureLoaded(context) }
    val savedStars = SongRatings.ratings[trackId] ?: SongRatings.get(context, trackId)
    var dragPreview by androidx.compose.runtime.remember(trackId) { androidx.compose.runtime.mutableStateOf<Int?>(null) }
    val displayStars = dragPreview ?: savedStars

    fun starsFromX(x: Float, widthPx: Float): Int {
        if (widthPx <= 0f) return savedStars
        val ratio = (x / widthPx).coerceIn(0f, 1f)
        return if (ratio < 0.06f) 0 else kotlin.math.ceil(ratio * 5f).toInt().coerceIn(1, 5)
    }

    androidx.compose.foundation.layout.Row(
        modifier = modifier
            .pointerInput(trackId) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val next = starsFromX(offset.x, size.width.toFloat())
                        dragPreview = next
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val next = starsFromX(change.position.x, size.width.toFloat())
                        if (next != dragPreview) {
                            dragPreview = next
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        }
                    },
                    onDragEnd = {
                        dragPreview?.let { SongRatings.set(context, trackId, it) }
                        dragPreview = null
                    },
                    onDragCancel = { dragPreview = null }
                )
            },
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        for (i in 1..5) {
            val active = i <= displayStars
            val scale by androidx.compose.animation.core.animateFloatAsState(
                targetValue = if (active && dragPreview == i) 1.28f else if (active) 1.08f else 0.94f,
                animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.52f, stiffness = 420f),
                label = "starScale"
            )
            val tint by androidx.compose.animation.animateColorAsState(
                targetValue = if (active) androidx.compose.ui.graphics.Color(0xFFFBBF24)
                    else AureliaPalette.inkTertiary.copy(alpha = 0.28f),
                animationSpec = androidx.compose.animation.core.tween(140),
                label = "starTint"
            )
            androidx.compose.material3.Icon(
                imageVector = androidx.compose.material.icons.Icons.Rounded.Star,
                contentDescription = "Rate $i stars",
                tint = tint,
                modifier = androidx.compose.ui.Modifier
                    .size(24.dp)
                    .graphicsLayer(scaleX = scale, scaleY = scale)
                    .clickable {
                        val next = if (savedStars == i) 0 else i
                        SongRatings.set(context, trackId, next)
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    }
            )
        }
    }
}
