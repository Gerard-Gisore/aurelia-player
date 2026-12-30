package com.aurelia.player.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.zIndex
import com.aurelia.player.ui.components.LiquidGlassCard
import com.aurelia.player.ui.components.liquidTouchRipple
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Shared preference for double-tap skip duration (5s..60s).
 * Reactive so changing it in the More menu immediately updates both Full Player and Lockscreen.
 */
object SeekPrefs {
    private const val PREFS = "aurelia_seek_prefs"
    private const val KEY_SECONDS = "double_tap_seconds"
    val PRESETS = listOf(5, 10, 15, 20, 30, 45, 60)

    var seconds by mutableIntStateOf(10)
        private set

    @Volatile
    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_SECONDS, 10)
            .coerceIn(5, 60)
        seconds = saved
        loaded = true
    }

    fun setSeconds(context: Context, value: Int) {
        val clamped = value.coerceIn(5, 60)
        seconds = clamped
        loaded = true
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_SECONDS, clamped)
            .apply()
    }
}

/**
 * Transparent double-tap overlay for left (rewind) and right (fast-forward) seeking
 * with stacking skip totals and smooth expanding ripple animations.
 */
@Composable
fun DoubleTapSeekOverlay(
    onSeekDeltaSeconds: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    SeekPrefs.ensureLoaded(context)

    var activeSide by remember { mutableIntStateOf(0) } // -1 = left, +1 = right, 0 = hidden
    var stackedSeconds by remember { mutableIntStateOf(0) }
    var pulseToken by remember { mutableIntStateOf(0) }
    val rippleScale = remember { Animatable(0.5f) }
    val rippleAlpha = remember { Animatable(0f) }

    LaunchedEffect(pulseToken) {
        if (pulseToken == 0) return@LaunchedEffect
        launch {
            rippleScale.snapTo(0.55f)
            rippleScale.animateTo(1.25f, animationSpec = tween(520, easing = FastOutSlowInEasing))
        }
        launch {
            rippleAlpha.snapTo(0.95f)
            rippleAlpha.animateTo(0f, animationSpec = tween(680, easing = FastOutSlowInEasing))
        }
        delay(700L)
        activeSide = 0
        stackedSeconds = 0
    }

    fun trigger(side: Int) {
        val step = SeekPrefs.seconds
        val delta = side * step
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (activeSide == side) {
            stackedSeconds += step
        } else {
            activeSide = side
            stackedSeconds = step
        }
        pulseToken++
        onSeekDeltaSeconds(delta)
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Left double-tap zone (rewind)
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.38f)
                .align(Alignment.CenterStart)
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { trigger(-1) })
                },
            contentAlignment = Alignment.Center
        ) {
            if (activeSide == -1 && rippleAlpha.value > 0.01f) {
                Box(
                    modifier = Modifier
                        .size(132.dp)
                        .graphicsLayer {
                            scaleX = rippleScale.value
                            scaleY = rippleScale.value
                            alpha = rippleAlpha.value
                        }
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(Color(0x66FFFFFF), Color(0x226FA8FF), Color.Transparent)
                            )
                        )
                )
                LiquidGlassCard(
                    cornerRadius = 22.dp,
                    modifier = Modifier.graphicsLayer { alpha = rippleAlpha.value.coerceAtLeast(0.15f) }
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Rounded.FastRewind,
                            contentDescription = "Rewind",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            "-${stackedSeconds}s",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }

        // Right double-tap zone (fast forward)
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.38f)
                .align(Alignment.CenterEnd)
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { trigger(+1) })
                },
            contentAlignment = Alignment.Center
        ) {
            if (activeSide == 1 && rippleAlpha.value > 0.01f) {
                Box(
                    modifier = Modifier
                        .size(132.dp)
                        .graphicsLayer {
                            scaleX = rippleScale.value
                            scaleY = rippleScale.value
                            alpha = rippleAlpha.value
                        }
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(Color(0x66FFFFFF), Color(0x226FA8FF), Color.Transparent)
                            )
                        )
                )
                LiquidGlassCard(
                    cornerRadius = 22.dp,
                    modifier = Modifier.graphicsLayer { alpha = rippleAlpha.value.coerceAtLeast(0.15f) }
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Rounded.FastForward,
                            contentDescription = "Fast forward",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            "+${stackedSeconds}s",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}

/**
 * 3D Liquid Glass control for the More menu to pick double-tap skip duration (5s to 60s).
 */
@Composable
fun SkipDurationSettingCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    SeekPrefs.ensureLoaded(context)
    val current = SeekPrefs.seconds

    LiquidGlassCard(modifier = modifier.fillMaxWidth(), cornerRadius = 20.dp) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Double-tap skip time",
                    color = AureliaPalette.inkPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "${current}s",
                    color = AureliaPalette.inkSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SeekPrefs.PRESETS.chunked(4).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        row.forEach { sec ->
                            val selected = sec == current
                            LiquidGlassCard(
                                modifier = Modifier
                                    .weight(1f)
                                    .liquidTouchRipple(onClick = {
                                        SeekPrefs.setSeconds(context, sec)
                                        AureliaNotices.success("Double-tap skip set to ${sec}s")
                                    }),
                                cornerRadius = 12.dp
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (selected) Color(0x446FA8FF) else Color.Transparent)
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "${sec}s",
                                        color = AureliaPalette.inkPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                        if (row.size < 4) {
                            Spacer(modifier = Modifier.weight((4 - row.size).toFloat()))
                        }
                    }
                }
            }
        }
    }
}

enum class NoticeKind { INFO, SUCCESS, WARNING, ERROR }

data class AureliaNotice(
    val id: Long,
    val message: String,
    val kind: NoticeKind = NoticeKind.INFO,
    val durationMs: Long = 2800L
)

/**
 * Global Liquid Glass in-app notice bus for queue, download, timer, import, and rating feedback.
 */
object AureliaNotices {
    private val _current = MutableStateFlow<AureliaNotice?>(null)
    val current: StateFlow<AureliaNotice?> = _current.asStateFlow()

    fun show(message: String, kind: NoticeKind = NoticeKind.INFO, durationMs: Long = 2800L) {
        if (message.isBlank()) return
        _current.value = AureliaNotice(System.nanoTime(), message, kind, durationMs)
    }

    fun info(message: String) = show(message, NoticeKind.INFO)
    fun success(message: String) = show(message, NoticeKind.SUCCESS)
    fun warning(message: String) = show(message, NoticeKind.WARNING)
    fun error(message: String) = show(message, NoticeKind.ERROR, 3600L)
    fun dismiss() { _current.value = null }
}

/**
 * Floating 3D Liquid Glass notice banner rendered at the top of the app / lockscreen.
 */
@Composable
fun AureliaNoticeBannerHost(modifier: Modifier = Modifier) {
    val notice by AureliaNotices.current.collectAsState()

    LaunchedEffect(notice?.id) {
        val active = notice ?: return@LaunchedEffect
        delay(active.durationMs)
        if (AureliaNotices.current.value?.id == active.id) {
            AureliaNotices.dismiss()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .zIndex(50f),
        contentAlignment = Alignment.TopCenter
    ) {
        AnimatedVisibility(
            visible = notice != null,
            enter = slideInVertically { -it } + fadeIn(tween(220)),
            exit = slideOutVertically { -it } + fadeOut(tween(220))
        ) {
            val n = notice ?: return@AnimatedVisibility
            val tint = when (n.kind) {
                NoticeKind.SUCCESS -> Color(0xFF34D399)
                NoticeKind.WARNING -> Color(0xFFFBBF24)
                NoticeKind.ERROR -> Color(0xFFF87171)
                NoticeKind.INFO -> Color(0xFF60A5FA)
            }
            val icon = when (n.kind) {
                NoticeKind.SUCCESS -> Icons.Rounded.CheckCircle
                NoticeKind.WARNING -> Icons.Rounded.WarningAmber
                NoticeKind.ERROR -> Icons.Rounded.ErrorOutline
                NoticeKind.INFO -> Icons.Rounded.Info
            }
            LiquidGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { AureliaNotices.dismiss() },
                cornerRadius = 18.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
                    Text(
                        n.message,
                        color = AureliaPalette.inkPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        Icons.Rounded.Close,
                        "Dismiss",
                        tint = AureliaPalette.inkSecondary,
                        modifier = Modifier.size(16.dp).clickable { AureliaNotices.dismiss() }
                    )
                }
            }
        }
    }
}
