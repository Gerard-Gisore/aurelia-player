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

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra("open")?.let { com.aurelia.player.ui.openPlayerRequest = it }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshInternetSection(force = false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) com.aurelia.player.ui.openPlayerRequest = intent.getStringExtra("open")
        enableEdgeToEdge()

        val perms = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.READ_MEDIA_AUDIO)
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
                if (Build.VERSION.SDK_INT <= 28) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
            add(Manifest.permission.RECORD_AUDIO)
        }.toTypedArray()

        permissionsLauncher.launch(perms)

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
}
