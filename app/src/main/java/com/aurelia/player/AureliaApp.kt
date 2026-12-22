package com.aurelia.player

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.aurelia.player.media.EmbeddedArtworkFetcher
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class AureliaApp : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(EmbeddedArtworkFetcher.Factory(this@AureliaApp))
            }
            .crossfade(true)
            .build()
    }
}
