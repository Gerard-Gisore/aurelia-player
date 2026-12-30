package com.aurelia.player.ui

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import com.aurelia.player.data.EqSettings
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

/**
 * Stores EQ auto-assignment rules:
 * - "track:<id>"          -> specific song
 * - "list:<id>"           -> specific playlist
 * - "device:<normalized>" -> specific named output device (Bluetooth, USB, wired)
 * - "device_type:bt"      -> any Bluetooth / LE Audio device
 * - "device_type:wired"   -> any wired headphones / headset
 * - "device_type:usb"     -> any USB DAC / headset
 * - "speaker"             -> built-in phone speaker
 */
object EqRules {
    val changes = MutableStateFlow(0)

    fun prefs(context: Context) = context.getSharedPreferences("aurelia_eq_rules", Context.MODE_PRIVATE)

    fun normalizeDevice(name: String?): String? =
        name?.trim()?.lowercase()?.takeIf { it.isNotBlank() }

    fun set(context: Context, key: String, preset: String?) {
        val cleanKey = if (key.startsWith("device:")) {
            val raw = key.removePrefix("device:")
            "device:${normalizeDevice(raw) ?: return}"
        } else key
        prefs(context).edit().apply {
            if (preset == null) remove(cleanKey) else putString(cleanKey, preset)
        }.apply()
        changes.value++
    }

    /** Returns the active output device category ("bt", "wired", "usb", or null for speaker). */
    fun activeDeviceCategory(context: Context): String? {
        val am = context.getSystemService(AudioManager::class.java) ?: return null
        val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return when {
            outputs.any {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
            } -> "bt"
            outputs.any {
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_DEVICE
            } -> "usb"
            outputs.any {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
            } -> "wired"
            else -> null
        }
    }

    /** Looks up a preset rule matching either the normalized key or legacy raw casing. */
    fun lookupDevice(p: android.content.SharedPreferences, rawName: String?): String? {
        val norm = normalizeDevice(rawName) ?: return null
        p.getString("device:$norm", null)?.let { return it }
        p.getString("device:$rawName", null)?.let { return it }
        return null
    }
}

/**
 * Watches track, connected audio device, playlists, and rule changes.
 * Priority:
 *   1) Song rule
 *   2) Playlist rule
 *   3) Exact device name rule
 *   4) Device category rule (Bluetooth / USB / Wired)
 *   5) Phone speaker rule
 *
 * FIXES:
 * - Calls AureliaUiPrefs.ensureLoaded() before matching custom presets so startup rules never miss.
 * - Includes rule revision tick so reassigning the active rule immediately re-applies.
 * - Normalizes Bluetooth/wired device names and adds category-level fallbacks.
 * - Forces a real AudioDspController re-apply via updateEq() after applying preset.
 */
fun PlayerViewModel.startEqRules() {
    viewModelScope.launch {
        kotlinx.coroutines.yield()
        val app = getApplication<android.app.Application>()
        runCatching { AureliaUiPrefs.ensureLoaded(app) }
        var before: EqSettings? = null

        combine(
            currentTrack.map { it?.id },
            device,
            playlists,
            EqRules.changes
        ) { id, dev, lists, rev ->
            val p = EqRules.prefs(app)
            val category = EqRules.activeDeviceCategory(app)
            val matched = p.getString("track:$id", null)
                ?: lists.firstOrNull {
                    id != null &&
                        id.toString() in it.trackIdsCsv.split(",") &&
                        p.contains("list:${it.id}")
                }?.let { p.getString("list:${it.id}", null) }
                ?: EqRules.lookupDevice(p, dev)
                ?: category?.let { p.getString("device_type:$it", null) }
                ?: if (dev.isNullOrBlank() && category == null) p.getString("speaker", null) else null
            Triple(matched, rev, dev)
        }.collect { (name, _, _) ->
            val allPresets = BUILT_IN_EQ_PRESETS + AureliaUiPrefs.customEqPresets
            val preset = allPresets.firstOrNull { it.name == name }
            if (preset != null) {
                if (before == null) before = eqSettings.value
                runCatching {
                    applyEqPreset(preset)
                    // Ensure the DSP session picks up the updated values immediately
                    updateEq(eqSettings.value)
                }
            } else if (before != null) {
                val restore = before
                before = null
                restore?.let { runCatching { updateEq(it) } }
            }
        }
    }
}

fun Modifier.onHoldFirst(onHold: () -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            waitForUpOrCancellation(PointerEventPass.Initial)
            true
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
        val normKey = if (key.startsWith("device:")) {
            "device:${EqRules.normalizeDevice(key.removePrefix("device:")) ?: ""}"
        } else key
        val on = EqRules.prefs(context).getString(normKey, null) == preset.name ||
            EqRules.prefs(context).getString(key, null) == preset.name
        TextButton(onClick = {
            EqRules.set(context, key, if (on) null else preset.name)
            if (!on) {
                viewModel.applyEqPreset(preset)
                viewModel.updateEq(viewModel.eqSettings.value)
            }
            onClose()
        }) {
            Text(if (on) "✓ $label (tap to remove)" else label)
        }
    }

    GlassAlertDialog(
        onDismissRequest = onClose,
        title = { Text("Assign ${preset.name}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TextButton(onClick = {
                    AureliaUiPrefs.saveCustomPreset(
                        context,
                        preset.copy(name = "${preset.name} copy", isCustom = true)
                    )
                    onClose()
                }) { Text("Save as my preset") }

                TextButton(onClick = {
                    runCatching {
                        val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                            putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                        }
                        context.startActivity(intent)
                    }
                    onClose()
                }) {
                    Text("Open Device / System EQ", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }

                Spacer(Modifier.height(4.dp))
                track?.let { choice("Playing song: ${it.title}", "track:${it.id}") }
                device?.takeIf { it.isNotBlank() }?.let { choice("This device: $it", "device:$it") }
                choice("Any Bluetooth / LE Audio", "device_type:bt")
                choice("Any Wired headphones", "device_type:wired")
                choice("Any USB DAC / headset", "device_type:usb")
                choice("Phone speaker", "speaker")
                playlists.forEach { choice("Playlist: ${it.name}", "list:${it.id}") }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } }
    )
}
