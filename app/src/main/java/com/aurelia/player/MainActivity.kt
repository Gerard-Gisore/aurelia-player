package com.aurelia.player

import androidx.compose.ui.unit.dp
import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.aurelia.player.ui.AureliaRoot
import com.aurelia.player.ui.PlayerViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: PlayerViewModel by viewModels()

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.scanLibrary()
    }

    private fun handleSpotifyCallback(i: android.content.Intent?) {
        val data = i?.data ?: return
        if (data.scheme == "aurelia" && data.host == "spotify-callback") {
            data.getQueryParameter("code")?.let { com.aurelia.player.ui.SpotifyAuthBus.onCallbackCode(it) }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra("open")?.let {
            com.aurelia.player.ui.openAutoPlayRequest = intent.getBooleanExtra("autoplay", false)
            com.aurelia.player.ui.openPlayerRequest = it
        }
        handleSpotifyCallback(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshInternetSection(force = false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            com.aurelia.player.ui.openAutoPlayRequest = intent.getBooleanExtra("autoplay", false)
            com.aurelia.player.ui.openPlayerRequest = intent.getStringExtra("open")
        }
        handleSpotifyCallback(intent)
        enableEdgeToEdge()
        com.aurelia.player.media.Countries.load(this)

        // Keep downloaded covers and photos on disk even when the server says not to.
        coil.Coil.setImageLoader(coil.Coil.imageLoader(this).newBuilder().respectCacheHeaders(false).build())

        runCatching {
            androidx.core.content.pm.ShortcutManagerCompat.setDynamicShortcuts(this,
                listOf("search" to "Search", "favorites" to "Favorites", "downloads" to "Downloads", "player" to "Now playing")
                    .map { (key, label) ->
                        androidx.core.content.pm.ShortcutInfoCompat.Builder(this, key).setShortLabel(label)
                            .setIcon(androidx.core.graphics.drawable.IconCompat.createWithResource(this, applicationInfo.icon))
                            .setIntent(android.content.Intent(this, MainActivity::class.java)
                                .setAction(android.content.Intent.ACTION_VIEW).putExtra("open", key))
                            .build()
                    })
        }

        val perms = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.READ_MEDIA_AUDIO)
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
                if (Build.VERSION.SDK_INT <= 28) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.READ_CALENDAR)
        }.toTypedArray()

        permissionsLauncher.launch(perms)

        com.aurelia.player.ui.userAccent = getSharedPreferences("aurelia_theme", MODE_PRIVATE).getLong("accent", 0L)
        com.aurelia.player.ui.lightMode = getSharedPreferences("aurelia_theme", MODE_PRIVATE).getBoolean("light", true)
        setContent {
            val light = com.aurelia.player.ui.lightMode
            val panel = androidx.compose.ui.graphics.Color(if (light) 0xFFEAF1FB else 0xFF14233F)
            val ink = com.aurelia.player.ui.Ink
            val base = if (light) androidx.compose.material3.lightColorScheme() else androidx.compose.material3.darkColorScheme()
            androidx.compose.material3.MaterialTheme(colorScheme = base.copy(
                primary = ink, onSurface = ink, onSurfaceVariant = ink, surface = panel,
                surfaceContainerHigh = if (com.aurelia.player.ui.lightMode) androidx.compose.ui.graphics.Color(0xF2DCEBFF) else androidx.compose.ui.graphics.Color(0xF217367A),
                surfaceContainer = if (com.aurelia.player.ui.lightMode) androidx.compose.ui.graphics.Color(0xF2DCEBFF) else androidx.compose.ui.graphics.Color(0xF017367A),
                surfaceContainerHighest = panel
            ),
                shapes = androidx.compose.material3.Shapes(extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(22.dp), extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(36.dp)),
                typography = aureliaTypography()
            ) {
                val show = com.aurelia.player.ui.AureliaUiPrefs.showStatusBar
                androidx.compose.runtime.LaunchedEffect(show) {
                    val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                    bars.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    val type = androidx.core.view.WindowInsetsCompat.Type.statusBars()
                    if (show) bars.show(type) else bars.hide(type)
                }
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.foundation.LocalIndication provides com.aurelia.player.ui.DropletIndication,
                    androidx.compose.material3.LocalTextStyle provides androidx.compose.material3.MaterialTheme.typography.bodyLarge
                        .copy(fontSize = androidx.compose.ui.unit.TextUnit.Unspecified, lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified)
                ) { AureliaRoot(viewModel = viewModel) }
            }
        }
    }
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
internal fun aureliaTypography(): androidx.compose.material3.Typography {
    val family = androidx.compose.ui.text.font.FontFamily(
        listOf(400, 500, 600, 700, 800).map { weight ->
            androidx.compose.ui.text.font.Font(
                R.font.plus_jakarta_sans,
                weight = androidx.compose.ui.text.font.FontWeight(weight),
                variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(
                    androidx.compose.ui.text.font.FontVariation.weight(weight))
            )
        }
    )
    val t = androidx.compose.material3.Typography()
    return t.copy(
        bodyLarge = t.bodyLarge.copy(fontFamily = family), bodyMedium = t.bodyMedium.copy(fontFamily = family),
        bodySmall = t.bodySmall.copy(fontFamily = family), titleLarge = t.titleLarge.copy(fontFamily = family),
        titleMedium = t.titleMedium.copy(fontFamily = family), labelLarge = t.labelLarge.copy(fontFamily = family),
        labelMedium = t.labelMedium.copy(fontFamily = family), labelSmall = t.labelSmall.copy(fontFamily = family),
        headlineSmall = t.headlineSmall.copy(fontFamily = family)
    )
}
