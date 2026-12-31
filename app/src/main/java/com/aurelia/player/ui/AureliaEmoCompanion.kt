package com.aurelia.player.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.aurelia.player.data.Track
import com.aurelia.player.ui.glass.GlassTier
import com.aurelia.player.ui.glass.LiquidGlassCapsule
import com.aurelia.player.ui.glass.LiquidGlassPanel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class EmoMood(val label: String, val badge: String) {
    HYPE_DANCE("Hype Dance", "♪"),
    HEADBOB_GROOVE("Groove", "♫"),
    LONELY_SIT("Lonely Sit", "…"),
    RAINY_BLUE("Rainy Mood", "🌧"),
    LOVE_GLOW("Love Glow", "♥"),
    CHILL_SLEEP("Chill Sleep", "Z"),
    STARSTRUCK_HYPE("Starstruck", "★")
}

object EmoPrefs {
    private const val PREF = "aurelia_emo_v1"

    var enabled by mutableStateOf(true)
    var showInApp by mutableStateOf(true)
    var showOverOtherApps by mutableStateOf(false)
    var keepInAppWhenPaused by mutableStateOf(true)
    var sizeScale by mutableFloatStateOf(1.0f)
    var previewMood by mutableStateOf<EmoMood?>(null)
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        enabled = p.getBoolean("enabled", true)
        showInApp = p.getBoolean("show_in_app", true)
        showOverOtherApps = p.getBoolean("show_other_apps", false)
        keepInAppWhenPaused = p.getBoolean("keep_paused_app", true)
        sizeScale = p.getFloat("size_scale", 1.0f).coerceIn(0.7f, 1.35f)
        loaded = true
    }

    fun save(context: Context) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", enabled)
            .putBoolean("show_in_app", showInApp)
            .putBoolean("show_other_apps", showOverOtherApps)
            .putBoolean("keep_paused_app", keepInAppWhenPaused)
            .putFloat("size_scale", sizeScale)
            .apply()
    }

    fun canDrawOverlay(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun openOverlayPermission(context: Context) {
        runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }
}

fun detectEmoMood(track: Track?, isPlaying: Boolean, context: Context? = null): EmoMood {
    EmoPrefs.previewMood?.let { return it }
    if (!isPlaying) return EmoMood.CHILL_SLEEP
    if (track == null) return EmoMood.HEADBOB_GROOVE

    val stars = if (context != null) SongRatings.get(context, track.id) else 0
    if (track.isFavorite && stars >= 5) return EmoMood.STARSTRUCK_HYPE

    val text = "${track.title} ${track.genre} ${track.album}".lowercase()
    return when {
        listOf("rain", "storm", "tears", "cry", "crying", "pain", "broken", "sorry", "cold").any { it in text } ->
            EmoMood.RAINY_BLUE
        listOf("sad", "lonely", "alone", "miss", "bye", "heartbreak", "hurt", "empty", "goodbye", "lost").any { it in text } ->
            EmoMood.LONELY_SIT
        listOf("love", "heart", "baby", "kiss", "forever", "sweet", "darling", "romance", "valentine", "r&b").any { it in text } ->
            EmoMood.LOVE_GLOW
        listOf("sleep", "calm", "ambient", "lullaby", "soft", "classical", "acoustic", "piano", "chill").any { it in text } ->
            EmoMood.CHILL_SLEEP
        listOf("hip-hop", "hip hop", "rap", "afro", "dance", "edm", "electro", "club", "party", "trap", "amapiano", "pop", "drill").any { it in text } ->
            EmoMood.HYPE_DANCE
        listOf("whisper", "night", "moon", "dream", "shadow", "dark", "slow").any { it in text } -> EmoMood.LONELY_SIT
        listOf("fire", "sun", "star", "gold", "crown", "king", "queen", "shine").any { it in text } -> EmoMood.STARSTRUCK_HYPE
        else -> {
            val pool = listOf(EmoMood.HYPE_DANCE, EmoMood.HEADBOB_GROOVE, EmoMood.LOVE_GLOW, EmoMood.STARSTRUCK_HYPE, EmoMood.LONELY_SIT, EmoMood.RAINY_BLUE)
            pool[kotlin.math.abs(track.id.hashCode() + track.title.hashCode()) % pool.size]
        }
    }
}

@Composable
fun EmoBotCanvas(
    mood: EmoMood,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "emo")
    val beat by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (mood) {
                    EmoMood.HYPE_DANCE, EmoMood.STARSTRUCK_HYPE -> 540
                    EmoMood.HEADBOB_GROOVE -> 760
                    EmoMood.LOVE_GLOW -> 1100
                    EmoMood.RAINY_BLUE, EmoMood.LONELY_SIT -> 1900
                    EmoMood.CHILL_SLEEP -> 2400
                },
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "emoBeat"
    )
    val rainPhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "emoRain"
    )
    val blink by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "emoBlink"
    )

    val eyeColor = when (mood) {
        EmoMood.HYPE_DANCE -> Color(0xFF4CF2FF)
        EmoMood.HEADBOB_GROOVE -> Color(0xFF56E4FF)
        EmoMood.LONELY_SIT -> Color(0xFF7CB7E8)
        EmoMood.RAINY_BLUE -> Color(0xFF60A5FA)
        EmoMood.LOVE_GLOW -> Color(0xFFFF6CA8)
        EmoMood.CHILL_SLEEP -> Color(0xFF8BE9FD)
        EmoMood.STARSTRUCK_HYPE -> Color(0xFFFDE047)
    }

    val isSitting = mood == EmoMood.LONELY_SIT || mood == EmoMood.RAINY_BLUE
    val blinkClosed = blink > 0.94f && mood != EmoMood.CHILL_SLEEP

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f

        val bounceY = when {
            isSitting -> h * 0.04f + beat * h * 0.015f
            mood == EmoMood.HYPE_DANCE || mood == EmoMood.STARSTRUCK_HYPE -> -beat * h * 0.075f
            mood == EmoMood.HEADBOB_GROOVE -> -beat * h * 0.04f
            mood == EmoMood.LOVE_GLOW -> -sin(beat * PI).toFloat() * h * 0.04f
            else -> beat * h * 0.018f
        }
        val tiltDeg = when {
            mood == EmoMood.HYPE_DANCE -> (beat - 0.5f) * 14f
            mood == EmoMood.STARSTRUCK_HYPE -> (beat - 0.5f) * 18f
            mood == EmoMood.HEADBOB_GROOVE -> (beat - 0.5f) * 9f
            mood == EmoMood.LONELY_SIT -> -7f + beat * 3f
            mood == EmoMood.RAINY_BLUE -> -10f + beat * 4f
            mood == EmoMood.LOVE_GLOW -> (beat - 0.5f) * 10f
            else -> -4f + beat * 2f
        }

        // Hoverboard shadow
        drawOval(
            color = Color(0x38000000),
            topLeft = Offset(cx - w * 0.34f, h * 0.855f),
            size = Size(w * 0.68f, h * 0.075f)
        )

        // Mini white hoverboard / skateboard (from reference)
        val boardTop = h * 0.77f
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFDCE5F2))),
            topLeft = Offset(cx - w * 0.39f, boardTop),
            size = Size(w * 0.78f, h * 0.115f),
            cornerRadius = CornerRadius(h * 0.06f, h * 0.06f)
        )
        drawRoundRect(
            color = eyeColor.copy(alpha = 0.55f),
            topLeft = Offset(cx - w * 0.33f, boardTop + h * 0.088f),
            size = Size(w * 0.66f, h * 0.018f),
            cornerRadius = CornerRadius(h * 0.01f, h * 0.01f)
        )

        // Feet & legs
        val legLiftL = if (isSitting) h * 0.06f else if (mood == EmoMood.HYPE_DANCE) -beat * h * 0.045f else 0f
        val legLiftR = if (isSitting) h * 0.06f else if (mood == EmoMood.HYPE_DANCE) -(1f - beat) * h * 0.045f else 0f
        val footY = boardTop - h * 0.025f
        val legColor = Brush.verticalGradient(listOf(Color(0xFFF6F9FF), Color(0xFFD5DFEE)))

        // Left leg + foot
        drawRoundRect(
            brush = legColor,
            topLeft = Offset(cx - w * 0.21f, h * 0.56f + bounceY * 0.6f + legLiftL),
            size = Size(w * 0.11f, h * 0.19f - (if (isSitting) h * 0.07f else 0f)),
            cornerRadius = CornerRadius(w * 0.05f, w * 0.05f)
        )
        drawRoundRect(
            color = Color(0xFFF8FBFF),
            topLeft = Offset(cx - w * 0.255f, footY - h * 0.03f + legLiftL),
            size = Size(w * 0.20f, h * 0.07f),
            cornerRadius = CornerRadius(w * 0.035f, w * 0.035f)
        )
        drawRoundRect(
            color = eyeColor.copy(alpha = 0.8f),
            topLeft = Offset(cx - w * 0.245f, footY + h * 0.028f + legLiftL),
            size = Size(w * 0.18f, h * 0.014f),
            cornerRadius = CornerRadius(w * 0.01f, w * 0.01f)
        )

        // Right leg + foot
        drawRoundRect(
            brush = legColor,
            topLeft = Offset(cx + w * 0.10f, h * 0.56f + bounceY * 0.6f + legLiftR),
            size = Size(w * 0.11f, h * 0.19f - (if (isSitting) h * 0.07f else 0f)),
            cornerRadius = CornerRadius(w * 0.05f, w * 0.05f)
        )
        drawRoundRect(
            color = Color(0xFFF8FBFF),
            topLeft = Offset(cx + w * 0.055f, footY - h * 0.03f + legLiftR),
            size = Size(w * 0.20f, h * 0.07f),
            cornerRadius = CornerRadius(w * 0.035f, w * 0.035f)
        )
        drawRoundRect(
            color = eyeColor.copy(alpha = 0.8f),
            topLeft = Offset(cx + w * 0.065f, footY + h * 0.028f + legLiftR),
            size = Size(w * 0.18f, h * 0.014f),
            cornerRadius = CornerRadius(w * 0.01f, w * 0.01f)
        )

        // Head + Headphones group
        val headYOffset = if (isSitting) h * 0.07f else 0f
        val headCenter = Offset(cx, h * 0.40f + bounceY + headYOffset)
        rotate(degrees = tiltDeg, pivot = headCenter) {
            val headW = w * 0.56f
            val headH = h * 0.40f
            val headLeft = cx - headW / 2f
            val headTop = headCenter.y - headH / 2f

            // Headband arc
            drawArc(
                color = Color(0xFFF9FBFF),
                startAngle = 190f,
                sweepAngle = 160f,
                useCenter = false,
                topLeft = Offset(cx - w * 0.34f, headTop - h * 0.09f),
                size = Size(w * 0.68f, h * 0.42f),
                style = Stroke(width = w * 0.048f, cap = StrokeCap.Round)
            )

            // Earcups with cyan/mood glow rings
            listOf(headLeft - w * 0.065f, headLeft + headW - w * 0.015f).forEach { ex ->
                drawRoundRect(
                    color = Color(0xFFF3F7FC),
                    topLeft = Offset(ex, headCenter.y - h * 0.09f),
                    size = Size(w * 0.08f, h * 0.18f),
                    cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
                )
                drawRoundRect(
                    color = eyeColor,
                    topLeft = Offset(ex + w * 0.022f, headCenter.y - h * 0.06f),
                    size = Size(w * 0.036f, h * 0.12f),
                    cornerRadius = CornerRadius(w * 0.02f, w * 0.02f),
                    style = Stroke(width = w * 0.016f)
                )
            }

            // White rounded cube head
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFE3EBF6))),
                topLeft = Offset(headLeft, headTop),
                size = Size(headW, headH),
                cornerRadius = CornerRadius(w * 0.13f, w * 0.13f)
            )

            // Silver bezel & dark OLED face screen
            val pad = w * 0.042f
            drawRoundRect(
                color = Color(0xFFC9D5E6),
                topLeft = Offset(headLeft + pad * 0.7f, headTop + pad * 0.75f),
                size = Size(headW - pad * 1.4f, headH - pad * 1.5f),
                cornerRadius = CornerRadius(w * 0.10f, w * 0.10f)
            )
            val fLeft = headLeft + pad
            val fTop = headTop + pad * 1.05f
            val fW = headW - pad * 2f
            val fH = headH - pad * 2.1f
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Color(0xFF10151F), Color(0xFF04060A))),
                topLeft = Offset(fLeft, fTop),
                size = Size(fW, fH),
                cornerRadius = CornerRadius(w * 0.085f, w * 0.085f)
            )

            // Expressive LED eyes
            val eyeY = fTop + fH * 0.50f
            val lx = fLeft + fW * 0.31f
            val rx = fLeft + fW * 0.69f
            val ew = fW * 0.24f
            val eh = fH * 0.34f

            if (blinkClosed || mood == EmoMood.CHILL_SLEEP) {
                listOf(lx, rx).forEach { ex ->
                    drawLine(
                        color = eyeColor,
                        start = Offset(ex - ew * 0.45f, eyeY),
                        end = Offset(ex + ew * 0.45f, eyeY),
                        strokeWidth = fH * 0.08f,
                        cap = StrokeCap.Round
                    )
                }
            } else when (mood) {
                EmoMood.LOVE_GLOW -> {
                    listOf(lx, rx).forEach { ex -> drawHeartEye(Offset(ex, eyeY), ew * 0.55f, eyeColor) }
                }
                EmoMood.HYPE_DANCE -> {
                    listOf(lx, rx).forEach { ex ->
                        drawArc(
                            color = eyeColor,
                            startAngle = 200f,
                            sweepAngle = 140f,
                            useCenter = false,
                            topLeft = Offset(ex - ew * 0.48f, eyeY - eh * 0.38f),
                            size = Size(ew * 0.96f, eh * 0.85f),
                            style = Stroke(width = fH * 0.11f, cap = StrokeCap.Round)
                        )
                    }
                }
                EmoMood.STARSTRUCK_HYPE -> {
                    listOf(lx, rx).forEach { ex -> drawStarEye(Offset(ex, eyeY), ew * 0.56f, eyeColor) }
                }
                EmoMood.LONELY_SIT, EmoMood.RAINY_BLUE -> {
                    listOf(lx to 16f, rx to -16f).forEach { (ex, ang) ->
                        rotate(ang, Offset(ex, eyeY)) {
                            drawRoundRect(
                                color = eyeColor.copy(alpha = 0.9f),
                                topLeft = Offset(ex - ew * 0.44f, eyeY - eh * 0.24f),
                                size = Size(ew * 0.88f, eh * 0.52f),
                                cornerRadius = CornerRadius(ew * 0.25f, ew * 0.25f)
                            )
                        }
                    }
                }
                else -> {
                    listOf(lx, rx).forEach { ex ->
                        drawRoundRect(
                            color = eyeColor,
                            topLeft = Offset(ex - ew * 0.46f, eyeY - eh * 0.48f),
                            size = Size(ew * 0.92f, eh * 0.96f),
                            cornerRadius = CornerRadius(ew * 0.36f, ew * 0.36f)
                        )
                    }
                }
            }
        }

        // Mood weather / particle overlays
        if (mood == EmoMood.RAINY_BLUE) {
            for (i in 0..8) {
                val rx = w * (0.12f + i * 0.095f)
                val ry = ((rainPhase + i * 0.27f) % 1f) * h * 0.92f
                drawLine(
                    color = Color(0xCC93C5FD),
                    start = Offset(rx, ry),
                    end = Offset(rx - w * 0.025f, ry + h * 0.09f),
                    strokeWidth = w * 0.016f,
                    cap = StrokeCap.Round
                )
            }
        } else if (mood == EmoMood.HYPE_DANCE || mood == EmoMood.STARSTRUCK_HYPE) {
            val ny = h * (0.18f - beat * 0.09f)
            drawCircle(eyeColor, radius = w * 0.025f, center = Offset(w * 0.84f, ny))
            drawLine(eyeColor, Offset(w * 0.86f, ny), Offset(w * 0.86f, ny - h * 0.09f), strokeWidth = w * 0.018f)
        } else if (mood == EmoMood.LOVE_GLOW) {
            val hy = h * (0.20f - beat * 0.11f)
            drawHeartEye(Offset(w * 0.84f, hy), w * 0.055f, Color(0xFFFF5C8A))
        }
    }
}

private fun DrawScope.drawHeartEye(center: Offset, r: Float, color: Color) {
    val p = Path().apply {
        moveTo(center.x, center.y + r * 0.65f)
        cubicTo(center.x - r * 1.15f, center.y - r * 0.05f, center.x - r * 0.85f, center.y - r * 0.95f, center.x, center.y - r * 0.30f)
        cubicTo(center.x + r * 0.85f, center.y - r * 0.95f, center.x + r * 1.15f, center.y - r * 0.05f, center.x, center.y + r * 0.65f)
        close()
    }
    drawPath(p, color)
}

private fun DrawScope.drawStarEye(center: Offset, r: Float, color: Color) {
    val p = Path()
    for (i in 0 until 10) {
        val rad = if (i % 2 == 0) r else r * 0.45f
        val a = (i * 36.0 - 90.0) * PI / 180.0
        val x = center.x + (rad * cos(a)).toFloat()
        val y = center.y + (rad * sin(a)).toFloat()
        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    p.close()
    drawPath(p, color)
}

@Composable
fun InAppEmoOverlay(viewModel: PlayerViewModel) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { EmoPrefs.load(context) }

    val track by viewModel.currentTrack.collectAsState()
    val playing by viewModel.isPlaying.collectAsState()

    if (!EmoPrefs.enabled || !EmoPrefs.showInApp) return
    if (!playing && !EmoPrefs.keepInAppWhenPaused) return

    val prefs = remember { context.getSharedPreferences("aurelia_emo_v1", Context.MODE_PRIVATE) }
    var offX by remember { mutableFloatStateOf(prefs.getFloat("pos_x", 24f)) }
    var offY by remember { mutableFloatStateOf(prefs.getFloat("pos_y", 520f)) }
    var tapPulse by remember { mutableIntStateOf(0) }

    val mood = detectEmoMood(track, playing, context)
    val botSize = (94f * EmoPrefs.sizeScale).dp

    Box(modifier = Modifier.fillMaxSize().zIndex(18f)) {
        EmoBotCanvas(
            mood = if (tapPulse > 0) EmoMood.STARSTRUCK_HYPE else mood,
            isPlaying = playing,
            modifier = Modifier
                .offset { IntOffset(offX.roundToInt(), offY.roundToInt()) }
                .size(botSize)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = {
                            prefs.edit().putFloat("pos_x", offX).putFloat("pos_y", offY).apply()
                        }
                    ) { change, drag ->
                        change.consume()
                        offX = (offX + drag.x).coerceAtLeast(0f)
                        offY = (offY + drag.y).coerceAtLeast(0f)
                    }
                }
                .clickable { tapPulse++ }
        )
    }
    LaunchedEffect(tapPulse) {
        if (tapPulse > 0) {
            kotlinx.coroutines.delay(950)
            tapPulse = 0
        }
    }
}

@Composable
fun EmoCompanionSettingsCard() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { EmoPrefs.load(context) }

    LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), tier = GlassTier.SURFACE) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "EMO Dancing Companion",
                        color = AureliaPalette.inkPrimary,
                        fontFamily = DisplayFont,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        "Draggable robot that dances & reacts with rain, hearts, and moods",
                        color = AureliaPalette.inkSecondary,
                        fontSize = 11.5.sp
                    )
                }
                Switch(
                    checked = EmoPrefs.enabled,
                    onCheckedChange = {
                        EmoPrefs.enabled = it
                        EmoPrefs.save(context)
                        com.aurelia.player.overlay.AureliaEmoOverlayService.sync(context)
                    }
                )
            }

            if (EmoPrefs.enabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Show inside Aurelia", color = AureliaPalette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Switch(
                        checked = EmoPrefs.showInApp,
                        onCheckedChange = { EmoPrefs.showInApp = it; EmoPrefs.save(context) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Keep when paused in app", color = AureliaPalette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Switch(
                        checked = EmoPrefs.keepInAppWhenPaused,
                        onCheckedChange = { EmoPrefs.keepInAppWhenPaused = it; EmoPrefs.save(context) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Show over other apps", color = AureliaPalette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Auto-hides when music stops", color = AureliaPalette.accentMeta, fontSize = 10.5.sp)
                    }
                    Switch(
                        checked = EmoPrefs.showOverOtherApps,
                        onCheckedChange = { want ->
                            if (want && !EmoPrefs.canDrawOverlay(context)) {
                                EmoPrefs.openOverlayPermission(context)
                            } else {
                                EmoPrefs.showOverOtherApps = want
                                EmoPrefs.save(context)
                                com.aurelia.player.overlay.AureliaEmoOverlayService.sync(context)
                            }
                        }
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Small" to 0.78f, "Medium" to 1.0f, "Large" to 1.28f).forEach { (label, sc) ->
                        LiquidGlassCapsule(
                            selected = kotlin.math.abs(EmoPrefs.sizeScale - sc) < 0.05f,
                            onClick = { EmoPrefs.sizeScale = sc; EmoPrefs.save(context) }
                        ) {
                            Text(label, color = AureliaPalette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Text("Preview moods:", color = AureliaPalette.accentSection, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        LiquidGlassCapsule(
                            selected = EmoPrefs.previewMood == null,
                            onClick = { EmoPrefs.previewMood = null }
                        ) {
                            Text("Auto", color = AureliaPalette.inkPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    items(EmoMood.values()) { m ->
                        LiquidGlassCapsule(
                            selected = EmoPrefs.previewMood == m,
                            onClick = { EmoPrefs.previewMood = m }
                        ) {
                            Text("${m.badge} ${m.label}", color = AureliaPalette.inkPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
            }
        }
    }
}
