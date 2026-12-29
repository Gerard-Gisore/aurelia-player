package com.aurelia.player.ui

import android.content.Context
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import com.aurelia.player.data.Track

/** Which preset belongs to which song ("track:id"), playlist ("list:id"), device ("device:name") or "speaker". */
object EqRules {
    val changes = MutableStateFlow(0)
    fun prefs(context: Context) = context.getSharedPreferences("aurelia_eq_rules", Context.MODE_PRIVATE)
    fun set(context: Context, key: String, preset: String?) {
        prefs(context).edit().apply { if (preset == null) remove(key) else putString(key, preset) }.apply()
        changes.value++
    }
}

/** Song rule wins over playlist rule, which wins over device or speaker. The old sound returns afterwards. */
fun PlayerViewModel.startEqRules() {
    viewModelScope.launch {
        kotlinx.coroutines.yield()
        var before: Any? = null
        combine(currentTrack.map { it?.id }, device, playlists, EqRules.changes) { id, dev, lists, _ ->
            val p = EqRules.prefs(getApplication())
            p.getString("track:$id", null)
                ?: lists.firstOrNull { id != null && id.toString() in it.trackIdsCsv.split(",") && p.contains("list:${it.id}") }
                    ?.let { p.getString("list:${it.id}", null) }
                ?: p.getString(if (dev == null) "speaker" else "device:$dev", null)
        }.distinctUntilChanged().collect { name ->
            val preset = (BUILT_IN_EQ_PRESETS + AureliaUiPrefs.customEqPresets).firstOrNull { it.name == name }
            if (preset != null) {
                if (before == null) before = eqSettings.value
                applyEqPreset(preset)
            } else {
                @Suppress("UNCHECKED_CAST")
                (before as? com.aurelia.player.data.EqSettings)?.let { updateEq(it) }
                before = null
            }
        }
    }
}

fun Modifier.onHoldFirst(onHold: () -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            waitForUpOrCancellation(PointerEventPass.Initial); true
        }
        if (ended == null) {
            onHold()
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
}

@Composable
fun EqAssignDialog(viewModel: PlayerViewModel, preset: EqPresetDef, onClose: () -> Unit) {
    val context = LocalContext.current
    val track by viewModel.currentTrack.collectAsState()
    val device by viewModel.device.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    @Composable
    fun choice(label: String, key: String) {
        val on = EqRules.prefs(context).getString(key, null) == preset.name
        TextButton(onClick = { EqRules.set(context, key, if (on) null else preset.name); onClose() }) {
            Text(if (on) "✓ $label (tap to remove)" else label)
        }
    }
    GlassAlertDialog(
        onDismissRequest = onClose,
        title = { Text("Assign ${preset.name}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TextButton(onClick = {
                    AureliaUiPrefs.saveCustomPreset(context, preset.copy(name = "${preset.name} copy", isCustom = true))
                    onClose()
                }) { Text("Save as my preset") }
                track?.let { choice("Playing song: ${it.title}", "track:${it.id}") }
                device?.let { choice("Connected device: $it", "device:$it") }
                choice("Phone speaker", "speaker")
                playlists.forEach { choice("Playlist: ${it.name}", "list:${it.id}") }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } }
    )
}
