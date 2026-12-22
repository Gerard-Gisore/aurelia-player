package com.aurelia.player.media

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.request.Options

/**
 * Extracts real embedded album artwork directly from FLAC, MP3, M4A, OGG, and WAV files
 * using MediaMetadataRetriever, eliminating missing/generic artwork on yt-dlp downloads.
 */
data class EmbeddedArtRequest(val uri: String)

class EmbeddedArtworkFetcher(
    private val context: Context,
    private val data: EmbeddedArtRequest,
    private val options: Options
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, Uri.parse(data.uri))
            val bytes = retriever.embeddedPicture ?: return null
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            DrawableResult(
                drawable = BitmapDrawable(context.resources, bitmap),
                isSampled = false,
                dataSource = DataSource.DISK
            )
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    class Factory(private val context: Context) : Fetcher.Factory<EmbeddedArtRequest> {
        override fun create(
            data: EmbeddedArtRequest,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher = EmbeddedArtworkFetcher(context, data, options)
    }
}
