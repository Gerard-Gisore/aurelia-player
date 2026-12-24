package com.aurelia.player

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val perms = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.READ_MEDIA_AUDIO)
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            add(Manifest.permission.RECORD_AUDIO)
        }.toTypedArray()

        permissionsLauncher.launch(perms)
        handleNavigationIntent(intent)

        com.aurelia.player.ui.lightMode = getSharedPreferences("aurelia_theme", MODE_PRIVATE).getBoolean("light", false)
        setContent {
            val light = com.aurelia.player.ui.lightMode
            val panel = androidx.compose.ui.graphics.Color(if (light) 0xFFEAF1FB else 0xFF14233F)
            val ink = com.aurelia.player.ui.Ink
            val base = if (light) androidx.compose.material3.lightColorScheme() else androidx.compose.material3.darkColorScheme()
            androidx.compose.material3.MaterialTheme(colorScheme = base.copy(
                primary = ink, onSurface = ink, onSurfaceVariant = ink, surface = panel,
                surfaceContainerHigh = panel
            )) { AureliaRoot(viewModel = viewModel) }
        }
    }

    private fun handleNavigationIntent(intent: android.content.Intent?) {
        when (intent?.getStringExtra("aurelia_target_screen")) {
            "downloads" -> com.aurelia.player.ui.showDownloadsSheet = true
            "stats" -> com.aurelia.player.ui.showStatsSheet = true
            "lyrics" -> com.aurelia.player.ui.pendingOpenLyrics = true
            "player" -> com.aurelia.player.ui.pendingOpenPlayer = true
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleNavigationIntent(intent)
    }
}
