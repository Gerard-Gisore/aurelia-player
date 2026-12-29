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
        }

        private fun art(uri: String): Bitmap? {
            val bytes = runCatching {
                val r = MediaMetadataRetriever()
                try { r.setDataSource(context, Uri.parse(uri)); r.embeddedPicture } finally { r.release() }
            }.getOrNull()
            val full = if (bytes != null) BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                else BitmapFactory.decodeFile(ArtStore.trackArt(context, uri).path)
            return full?.let { Bitmap.createScaledBitmap(it, 96, 96, true) }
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
        override fun getItemId(position: Int) = position.toLong()
        override fun hasStableIds() = false
    }
}
