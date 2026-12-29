package com.aurelia.player.media

import com.aurelia.player.data.Track
import java.util.Calendar

/** Time-of-day and day-of-week mixes. Moods come from genre and title words, reshuffled daily. */
object AureliaMoments {
    data class Moment(val key: String, val title: String, val call: String, val words: List<String>)

    private fun part(key: String, title: String, words: String) =
        Moment(key, title, "come and start your " + title.lowercase(), words.split(","))

    fun morning(c: Calendar = Calendar.getInstance()) = part("morning",
        c.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.LONG, java.util.Locale.ENGLISH) + " Morning Mix",
        "acoustic,soul,gospel,jazz,soft,classical,chill,worship,morning,sun")
    fun afternoon() = part("afternoon", "Afternoon Mix", "pop,afro,amapiano,dance,funk,reggae")
    fun evening() = part("evening", "Evening Mix", "r&b,rnb,soul,slow,love,jazz,lofi,night")

    /** The weekend or a special date; null on an ordinary day. */
    fun special(c: Calendar = Calendar.getInstance()): Moment? {
        val date = (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH)
        val day = c.get(Calendar.DAY_OF_WEEK)
        return when {
            date == 1225 || date == 1224 -> part("event", "Christmas Mix", "christmas,noel,gospel,carol")
            date == 1231 || date == 101 -> part("event", "New Year Party Mix", "dance,afro,amapiano,party,pop")
            date == 214 -> part("event", "Valentine Mix", "love,r&b,rnb,soul")
            day == Calendar.SATURDAY || day == Calendar.SUNDAY ||
                (day == Calendar.FRIDAY && c.get(Calendar.HOUR_OF_DAY) >= 17) ->
                part("weekend", "Weekend Vibes", "afro,amapiano,dance,party,hip,reggae,pop")
            else -> null
        }
    }

    /** The next event left in today's calendar, or null without permission or events. */
    fun calendar(context: android.content.Context): Moment? = runCatching {
        val now = System.currentTimeMillis()
        val end = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59) }.timeInMillis
        val uri = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(now.toString()).appendPath(maxOf(end, now + 1).toString()).build()
        context.contentResolver.query(uri, arrayOf("title"), "visible = 1", null, "begin ASC")?.use {
            if (!it.moveToFirst()) return@use null
            val event = it.getString(0)?.take(40)?.takeIf(String::isNotBlank) ?: return@use null
            val low = event.lowercase()
            val words = when {
                listOf("exam", "study", "class", "revision").any { w -> w in low } -> "classical,instrumental,lofi,piano,jazz"
                listOf("party", "birthday", "wedding").any { w -> w in low } -> "party,dance,afro,amapiano,love"
                listOf("church", "prayer", "worship").any { w -> w in low } -> "gospel,worship"
                listOf("gym", "training", "match", "run").any { w -> w in low } -> "dance,hip,rap,amapiano,workout"
                else -> "pop,soul,afro"
            }
            Moment("cal", "$event Mix", "$event is today, come and start your mix", words.split(","))
        }
    }.getOrNull()

    fun all(context: android.content.Context) = listOfNotNull(calendar(context), special(), morning(), afternoon(), evening())
    fun of(key: String, context: android.content.Context) =
        all(context).let { list -> list.firstOrNull { it.key == key } ?: list.first() }

    fun tracks(m: Moment, library: List<Track>): List<Track> {
        val random = java.util.Random((m.key + Calendar.getInstance().get(Calendar.DAY_OF_YEAR)).hashCode().toLong())
        val fits = library.filter { t -> m.words.any { t.genre.contains(it, true) || t.title.contains(it, true) } }
            .shuffled(random).sortedByDescending { it.isFavorite }.take(30)
        // Small libraries or untagged songs: top up from favourites and most played.
        return (fits + library.sortedByDescending { it.playCount + if (it.isFavorite) 100 else 0 }).distinctBy { it.id }.take(25)
    }
}
