package com.aurelia.player.ui

import androidx.compose.foundation.background
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aurelia.player.ui.glass.LiquidGlassCapsule

var lightMode by mutableStateOf(true)

/** Semantic ink color kept for backwards compatibility with existing screens. */
val Ink: Color get() = if (lightMode) Color(0xFF0E1B2E) else Color(0xFFF6F9FF)

/**
 * Semantic tonal helper that preserves proper elevation contrast in BOTH dark and light mode.
 */
fun shade(c: Long): Color {
    if (!lightMode) return Color(c)
    val a = (c ushr 24) and 0xFFL
    val r = (c ushr 16) and 0xFFL
    val g = (c ushr 8) and 0xFFL
    val b = c and 0xFFL
    val lum = (r * 299 + g * 587 + b * 114) / 1000
    return when {
        lum < 22 -> Color(alpha = a.toInt(), red = 238, green = 242, blue = 249)
        lum < 45 -> Color(alpha = a.toInt(), red = 228, green = 235, blue = 246)
        lum < 85 -> Color(alpha = a.toInt(), red = 212, green = 223, blue = 240)
        else -> Color(c)
    }
}

/** Single design-system color palette shared across every Aurelia screen. */
object AureliaPalette {
    val backgroundBase: Color
        get() = if (lightMode) Color(0xFFEEF2F8) else Color(0xFF070B14)

    val backgroundMid: Color
        get() = if (lightMode) Color(0xFFE3EAF4) else Color(0xFF0D1424)

    val inkPrimary: Color
        get() = if (lightMode) Color(0xFF0F172A) else Color(0xFFF7FAFF)

    val inkSecondary: Color
        get() = if (lightMode) Color(0xFF1E293B) else Color(0xDDE4ECF9)

    val inkTertiary: Color
        get() = if (lightMode) Color(0xFF475569) else Color(0xB3CBD8EE)

    val divider: Color
        get() = if (lightMode) Color(0x180E1B2E) else Color(0x1AFFFFFF)

    val sheetScrim: Color
        get() = if (lightMode) Color(0x520E1B2E) else Color(0x9E04070E)

    val elevatedSheet: Color
        get() = if (lightMode) Color(0xF5F2F6FC) else Color(0xF00D1422)

    val favorite: Color = Color(0xFFFF5C8A)
    val positive: Color = Color(0xFF34D399)
    val warning: Color = Color(0xFFFBBF24)

    // Distinct highlight tokens for sections, actions, lyrics, queue, playlists, videos, meta & artists
    val accentSection: Color
        get() = if (lightMode) Color(0xFF1D4ED8) else Color(0xFF7DD3FC)
    val accentAction: Color
        get() = if (lightMode) Color(0xFF4F46E5) else Color(0xFFA5B4FC)
    val accentLyric: Color
        get() = if (lightMode) Color(0xFF0F172A) else Color(0xFFFFF4E0)
    val accentQueue: Color
        get() = if (lightMode) Color(0xFF047857) else Color(0xFF6EE7B7)
    val accentPlaylist: Color
        get() = if (lightMode) Color(0xFF6D28D9) else Color(0xFFC4B5FD)
    val accentVideo: Color
        get() = if (lightMode) Color(0xFFBE123C) else Color(0xFFFDA4AF)
    val accentMeta: Color
        get() = if (lightMode) Color(0xFFB45309) else Color(0xFFFCD34D)
    val accentArtist: Color
        get() = if (lightMode) Color(0xFF0369A1) else Color(0xFF7DD3FC)
}

/** 0 means "follow the album artwork". */
var userAccent by mutableStateOf(0L)
private val accentChoices = listOf(0L, 0xFF8B5CF6, 0xFF2F7BFF, 0xFF00A88F, 0xFF22A447, 0xFFE8A100, 0xFFF4623A, 0xFFE5397F)

@Composable
fun AccentPicker() {
    val prefs = LocalContext.current.getSharedPreferences("aurelia_theme", Context.MODE_PRIVATE)
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
        items(accentChoices.size) { i ->
            val c = accentChoices[i]
            LiquidGlassCapsule(selected = userAccent == c, onClick = { userAccent = c; prefs.edit().putLong("accent", c).apply() },
                contentPadding = PaddingValues(8.dp)) {
                if (c == 0L) androidx.compose.material3.Text("Auto", color = Ink)
                else androidx.compose.foundation.layout.Box(Modifier.size(22.dp)
                    .background(Color(c), androidx.compose.foundation.shape.CircleShape))
            }
        }
    }
}

@Composable
fun ThemeToggle(modifier: Modifier = Modifier) {
    val prefs = LocalContext.current.getSharedPreferences("aurelia_theme", Context.MODE_PRIVATE)
    LiquidGlassCapsule(
        selected = false,
        onClick = {
            lightMode = !lightMode
            prefs.edit().putBoolean("light", lightMode).apply()
        },
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = if (lightMode) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                contentDescription = null,
                tint = AureliaPalette.inkPrimary,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = if (lightMode) "Dark Glass" else "Light Glass",
                color = AureliaPalette.inkPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
