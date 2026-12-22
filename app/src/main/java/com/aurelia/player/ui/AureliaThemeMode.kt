package com.aurelia.player.ui

import android.content.Context
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

var lightMode by mutableStateOf(false)
val Ink: Color get() = if (lightMode) Color(0xFF0A1A33) else Color.White
fun shade(c: Long): Color = if (lightMode) Color((c and 0xFF000000L) or 0xEAF1FBL) else Color(c)

@Composable
fun ThemeToggle(modifier: Modifier = Modifier) {
    val prefs = LocalContext.current.getSharedPreferences("aurelia_theme", Context.MODE_PRIVATE)
    TextButton(modifier = modifier, onClick = { lightMode = !lightMode; prefs.edit().putBoolean("light", lightMode).apply() }) {
        Text(if (lightMode) "Switch to dark" else "Switch to light", color = Ink)
    }
}
