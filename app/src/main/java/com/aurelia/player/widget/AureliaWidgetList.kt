package com.aurelia.player.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.aurelia.player.R
import com.aurelia.player.media.ArtStore
import org.json.JSONArray
import org.json.JSONObject

private val thumbs = android.util.LruCache<String, Bitmap>(60)

class AureliaWidgetListService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = Rows(applicationContext)

    private class Rows(private val context: Context) : RemoteViewsFactory {
        private var items = emptyList<JSONObject>()

        override fun onCreate() {}
        override fun onDestroy() {}
        override fun onDataSetChanged() {
            val prefs = context.getSharedPreferences("aurelia_session", Context.MODE_PRIVATE)
            val picked = WidgetState.tab != null
            val all = runCatching {
                val a = JSONArray(prefs.getString(if (picked) "widget_list" else "queue", "[]"))
                List(a.length()) { a.getJSONObject(it) }
            }.getOrDefault(emptyList())
            items = (if (picked) all else all.drop(prefs.getInt("index", 0) + 1)).take(30)
            // The rows on screen are ready before the list asks for them.
            items.take(6).forEach { art(it.optString("uri")) }
        }

        /** Memory first, then a small saved thumbnail; the song file is only opened the first time. */
        private fun art(uri: String): Bitmap? {
            thumbs.get(uri)?.let { return it }
            val saved = java.io.File(context.cacheDir, "wthumb_${uri.hashCode()}.png")
            BitmapFactory.decodeFile(saved.path)?.let { thumbs.put(uri, it); return it }
            val bytes = runCatching {
                val r = MediaMetadataRetriever()
                try { r.setDataSource(context, Uri.parse(uri)); r.embeddedPicture } finally { r.release() }
            }.getOrNull()
            val small = BitmapFactory.Options().apply { inSampleSize = 4 }
            var full = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size, small) }
            if (full == null) full = BitmapFactory.decodeFile(ArtStore.trackArt(context, uri).path, small)
            val thumb = full?.let { Bitmap.createScaledBitmap(it, 96, 96, true) } ?: return null
            runCatching { saved.outputStream().use { thumb.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            thumbs.put(uri, thumb)
            return thumb
        }

        override fun getViewAt(position: Int): RemoteViews {
            val row = RemoteViews(context.packageName, R.layout.widget_aurelia_row)
            val o = items.getOrNull(position) ?: return row
            row.setTextViewText(R.id.row_title, o.optString("title"))
            row.setTextViewText(R.id.row_artist, o.optString("artist"))
            row.setTextColor(R.id.row_artist, widgetArtistInk)
            val bitmap = art(o.optString("uri"))
            if (bitmap != null) row.setImageViewBitmap(R.id.row_art, bitmap)
            else row.setImageViewResource(R.id.row_art, android.R.drawable.ic_media_play)
            row.setOnClickFillInIntent(R.id.row_root, Intent().putExtra("track", o.toString()))
            return row
        }

        override fun getCount() = items.size
        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = 1
        override fun getItemId(position: Int) = items.getOrNull(position)?.optString("uri")?.hashCode()?.toLong() ?: position.toLong()
        override fun hasStableIds() = true
    }
}
