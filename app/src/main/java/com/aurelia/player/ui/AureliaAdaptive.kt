package com.aurelia.player.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Full width on phones; centred with a comfortable limit on tablets, foldables and landscape. */
fun Modifier.readableWidth(max: Dp = 840.dp): Modifier =
    fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = max).fillMaxWidth()

/** A phone on its side, or a small split-screen window. */
@Composable
fun isShortScreen(): Boolean = LocalConfiguration.current.screenHeightDp < 500

/** Stacked when upright; side by side on a short screen, so lists keep their height. */
@Composable
fun BarStack(content: @Composable () -> Unit) {
    val side = isShortScreen()
    androidx.compose.ui.layout.Layout(content = content) { items, limits ->
        val width = limits.maxWidth
        val each = if (side && items.isNotEmpty()) width / items.size else width
        val placed = items.map { it.measure(androidx.compose.ui.unit.Constraints(maxWidth = each, minWidth = each)) }
        val height = if (side) placed.maxOfOrNull { it.height } ?: 0 else placed.sumOf { it.height }
        layout(width, height) {
            var x = 0
            var y = 0
            placed.forEach {
                if (side) { it.placeRelative(x, height - it.height); x += each }
                else { it.placeRelative(0, y); y += it.height }
            }
        }
    }
}
