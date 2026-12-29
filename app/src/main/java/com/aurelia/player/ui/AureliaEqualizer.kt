package com.aurelia.player.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.aurelia.player.ui.glass.GlassTier
import com.aurelia.player.ui.glass.LiquidGlassCapsule
import com.aurelia.player.ui.glass.LiquidGlassDivider
import com.aurelia.player.ui.glass.LiquidGlassPanel
import com.aurelia.player.ui.glass.LiquidGlassSectionHeader
import com.aurelia.player.ui.glass.LocalAdaptiveAccent

/**
 * Premium Poweramp-inspired Equalizer DSP console.
 * Preserves 100% of real hardware AudioEffect DSP bindings via PlayerViewModel.
 */
@Composable
fun EqualizerScreen(viewModel: PlayerViewModel) {
    val caps by viewModel.dspCaps.collectAsState()
    val eq by viewModel.eqSettings.collectAsState()
    val accent = LocalAdaptiveAccent.current
    val context = LocalContext.current
    var showSavePreset by remember { mutableStateOf(false) }
    var assigning by remember { mutableStateOf<EqPresetDef?>(null) }
    assigning?.let { EqAssignDialog(viewModel, it) { assigning = null } }

    val audio = androidx.compose.ui.platform.LocalContext.current.getSystemService(android.media.AudioManager::class.java)
    val devicePresets = remember {
        runCatching {
            val probe = android.media.audiofx.Equalizer(0, audio.generateAudioSessionId())
            val list = (0 until probe.numberOfPresets).map { p ->
                probe.usePreset(p.toShort())
                probe.getPresetName(p.toShort()) to (0 until probe.numberOfBands).map { probe.getBandLevel(it.toShort()).toInt() }
            }
            probe.release()
            list
        }.getOrDefault(emptyList())
    }
    val allPresets = remember(AureliaUiPrefs.customEqPresets) {
        BUILT_IN_EQ_PRESETS + AureliaUiPrefs.customEqPresets
    }

    if (showSavePreset) {
        var name by remember { mutableStateOf("") }
        Dialog(onDismissRequest = { showSavePreset = false }) {
            LiquidGlassPanel(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 26.dp,
                contentPadding = PaddingValues(20.dp),
                tier = GlassTier.PROMINENT
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Save Custom Preset", color = AureliaPalette.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Icon(Icons.Rounded.Close, "Close", tint = AureliaPalette.inkSecondary, modifier = Modifier.size(20.dp).clickable { showSavePreset = false })
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Preset name", color = AureliaPalette.inkSecondary) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accent,
                        unfocusedBorderColor = AureliaPalette.divider,
                        focusedTextColor = AureliaPalette.inkPrimary,
                        unfocusedTextColor = AureliaPalette.inkPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    LiquidGlassCapsule(selected = false, onClick = { showSavePreset = false }) {
                        Text("Cancel", color = AureliaPalette.inkSecondary, fontSize = 13.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    LiquidGlassCapsule(selected = true, onClick = {
                        if (name.isNotBlank()) {
                            val ratios = eq.bandsMb.map { mb ->
                                if (mb >= 0 && caps.maxMb > 0) mb.toFloat() / caps.maxMb
                                else if (mb < 0 && caps.minMb < 0) -(mb.toFloat() / caps.minMb)
                                else 0f
                            }
                            AureliaUiPrefs.saveCustomPreset(
                                context,
                                EqPresetDef(
                                    name = name.trim(),
                                    ratios = ratios,
                                    bassBoost = eq.bassBoostStrength,
                                    virtualizer = eq.virtualizerStrength,
                                    preamp = eq.preampMb,
                                    isCustom = true
                                )
                            )
                            viewModel.updateEq(eq.copy(presetName = name.trim()))
                            showSavePreset = false
                        }
                    }) {
                        Text("Save", color = AureliaPalette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text("Equalizer", color = AureliaPalette.inkPrimary, fontSize = 28.sp, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold)
                Text("Persistent Hardware AudioEffect DSP", color = AureliaPalette.inkSecondary, fontSize = 12.5.sp)
            }
        }

        // Master DSP Status Card
        item {
            LiquidGlassPanel(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 24.dp,
                tier = GlassTier.SURFACE
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = if (eq.enabled) accent else AureliaPalette.inkTertiary,
                        modifier = Modifier.size(28.dp)
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "DSP Engine • ${eq.presetName}",
                            color = AureliaPalette.inkPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (caps.hasEqualizer) "Active on session #${caps.attachedSessionId} (${caps.numBands} bands)"
                            else "Play a track to attach hardware audio session",
                            color = if (caps.hasEqualizer) AureliaPalette.positive else AureliaPalette.inkTertiary,
                            fontSize = 11.5.sp
                        )
                    }
                    Switch(checked = eq.enabled, onCheckedChange = { viewModel.updateEq(eq.copy(enabled = it)) })
                }
            }
        }

        // Presets Carousel
        item {
            LiquidGlassSectionHeader(
                title = "Presets",
                actionLabel = "Reset",
                onAction = { viewModel.resetEq() }
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(devicePresets.size) { n ->
                    val (name, bands) = devicePresets[n]
                    val label = "Phone: $name"
                    LiquidGlassCapsule(selected = eq.presetName == label,
                        onClick = { viewModel.updateEq(eq.copy(bandsMb = bands, presetName = label, enabled = true)) }) {
                        Text(label, color = accent, fontSize = 12.sp)
                    }
                }
                item {
                    LiquidGlassCapsule(selected = false, onClick = { showSavePreset = true }) {
                        Icon(Icons.Rounded.BookmarkAdd, null, tint = accent, modifier = Modifier.size(15.dp))
                        Text("Save", color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                items(allPresets, key = { "eqp_${it.isCustom}_${it.name}" }) { preset ->
                    val active = eq.presetName.equals(preset.name, true)
                    LiquidGlassCapsule(
                        selected = active,
                        onClick = { viewModel.applyEqPreset(preset) },
                        modifier = Modifier.onHoldFirst { assigning = preset }
                    ) {
                        Text(
                            text = preset.name,
                            color = if (active) AureliaPalette.inkPrimary else AureliaPalette.inkSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        )
                        if (preset.isCustom) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete preset",
                                tint = AureliaPalette.favorite,
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable { AureliaUiPrefs.deleteCustomPreset(context, preset.name) }
                            )
                        }
                    }
                }
            }
        }

        // Interactive Frequency Bands Card
        item {
            LiquidGlassPanel(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 24.dp,
                tier = GlassTier.SURFACE
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Frequency Bands", color = AureliaPalette.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Flat",
                        tint = AureliaPalette.inkTertiary,
                        modifier = Modifier.size(18.dp).clickable { viewModel.resetEq() }
                    )
                }
                Spacer(Modifier.height(10.dp))
                eq.bandsMb.forEachIndexed { idx, mb ->
                    val hz = caps.centerFreqHz.getOrNull(idx) ?: 1000
                    val label = if (hz >= 1000) "${"%.1f".format(hz / 1000f).removeSuffix(".0")} kHz" else "$hz Hz"
                    val db = mb / 100f
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                        Text(label, color = AureliaPalette.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.width(62.dp))
                        Slider(
                            value = mb.toFloat(),
                            onValueChange = { v ->
                                val next = eq.bandsMb.toMutableList().apply { this[idx] = v.toInt() }
                                viewModel.updateEq(eq.copy(bandsMb = next, presetName = "Custom"))
                            },
                            valueRange = caps.minMb.toFloat()..caps.maxMb.toFloat(),
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = accent,
                                activeTrackColor = accent,
                                inactiveTrackColor = AureliaPalette.divider
                            )
                        )
                        Text(
                            text = "%+.1f dB".format(db),
                            color = if (mb == 0) AureliaPalette.inkTertiary else AureliaPalette.inkPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.width(54.dp)
                        )
                    }
                }
            }
        }

        // Spatial & Dynamics Controls
        item {
            LiquidGlassPanel(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 24.dp,
                tier = GlassTier.SURFACE
            ) {
                Text("Enhancement & Dynamics", color = AureliaPalette.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))

                EffectSliderRow(
                    label = "Bass Boost",
                    valueText = "${eq.bassBoostStrength / 10}%",
                    value = eq.bassBoostStrength.toFloat(),
                    range = 0f..1000f,
                    accent = accent
                ) { viewModel.updateEq(eq.copy(bassBoostStrength = it.toInt())) }

                LiquidGlassDivider(Modifier.padding(vertical = 8.dp))

                EffectSliderRow(
                    label = "Stereo Virtualizer",
                    valueText = "${eq.virtualizerStrength / 10}%",
                    value = eq.virtualizerStrength.toFloat(),
                    range = 0f..1000f,
                    accent = accent
                ) { viewModel.updateEq(eq.copy(virtualizerStrength = it.toInt())) }

                LiquidGlassDivider(Modifier.padding(vertical = 8.dp))

                EffectSliderRow(
                    label = "Preamp / Loudness",
                    valueText = "+${eq.preampMb / 100} dB",
                    value = eq.preampMb.toFloat(),
                    range = 0f..1200f,
                    accent = accent
                ) { viewModel.updateEq(eq.copy(preampMb = it.toInt())) }
            }
        }

        item { Spacer(Modifier.height(14.dp)) }
    }
}

@Composable
private fun EffectSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: androidx.compose.ui.graphics.Color,
    onValueChange: (Float) -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = AureliaPalette.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            Text(valueText, color = accent, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = AureliaPalette.divider
            )
        )
    }
}
