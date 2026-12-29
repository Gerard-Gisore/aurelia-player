package com.aurelia.player.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.aurelia.player.ui.glass.GlassTier
import com.aurelia.player.ui.glass.LiquidGlassPanel

/** Drop-in replacement for AlertDialog, drawn on the app's liquid glass. */
@Composable
fun GlassAlertDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable () -> Unit = {}
) {
    Dialog(onDismissRequest = onDismissRequest) {
        LiquidGlassPanel(Modifier.fillMaxWidth(), cornerRadius = 28.dp,
            contentPadding = PaddingValues(20.dp), tier = GlassTier.FLOATING) {
            CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides AureliaPalette.inkPrimary) {
                ProvideTextStyle(MaterialTheme.typography.titleLarge) { title() }
                Spacer(Modifier.height(12.dp))
                Box(Modifier.heightIn(max = 380.dp)) { text() }
                Row(Modifier.align(Alignment.End)) { dismissButton(); confirmButton() }
            }
        }
    }
}
