package com.aurelia.player.ui

import android.app.Activity
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.aurelia.player.data.Track

/** Returns an action that deletes a song file; Android (or our own dialog on old phones) asks first. */
@Composable
fun rememberDeleteFromDevice(viewModel: PlayerViewModel): (Track) -> Unit {
    val context = LocalContext.current
    var confirm by remember { mutableStateOf<Track?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) viewModel.scanLibrary()
    }
    confirm?.let { track ->
        GlassAlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Delete from device?") },
            text = { Text("${track.title} will be removed permanently.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    runCatching { check(context.contentResolver.delete(Uri.parse(track.uri), null, null) > 0) }
                        .onSuccess { viewModel.scanLibrary() }
                        .onFailure { Toast.makeText(context, "Couldn't delete this file", Toast.LENGTH_SHORT).show() }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } }
        )
    }
    return { track ->
        if (Build.VERSION.SDK_INT >= 30) runCatching {
            val request = MediaStore.createDeleteRequest(context.contentResolver, listOf(Uri.parse(track.uri)))
            launcher.launch(IntentSenderRequest.Builder(request.intentSender).build())
        }.onFailure { Toast.makeText(context, "Couldn't delete this file", Toast.LENGTH_SHORT).show() }
        else { confirm = track }
    }
}
