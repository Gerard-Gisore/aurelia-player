package com.aurelia.player.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import java.io.File

/** Tap to pick a profile picture; a private copy is kept inside the app. */
@Composable
fun ProfileAvatar() {
    val context = LocalContext.current.applicationContext
    fun saved() = context.filesDir.listFiles()?.filter { it.name.startsWith("avatar_") }?.maxByOrNull { it.name }
    var photo by remember { mutableStateOf(saved()) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runCatching {
            val file = File(context.filesDir, "avatar_${System.currentTimeMillis()}")
            context.contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
            photo?.delete()
            photo = file
        }
    }
    Box(Modifier.size(44.dp).clip(CircleShape).background(AureliaPalette.inkTertiary.copy(alpha = 0.3f))
        .clickable { pick.launch("image/*") }, contentAlignment = Alignment.Center) {
        if (photo == null) Icon(Icons.Rounded.Person, "Add profile picture", tint = AureliaPalette.inkPrimary)
        else AsyncImage(model = photo, contentDescription = "Profile picture",
            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}
