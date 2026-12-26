package com.aurelia.player.media

import android.content.Context
import java.io.File

data class Play(val at: Long, val trackId: Long, val ms: Long)

/** One line per listen; feeds the week, month, streak and time-of-day statistics. */
object PlayLog {
    private fun file(c: Context) = File(c.filesDir, "aurelia_plays.csv")

    fun add(c: Context, p: Play) {
        if (p.ms < 15_000) return
        runCatching { file(c).appendText("${p.at},${p.trackId},${p.ms}\n") }
    }

    fun read(c: Context): List<Play> = runCatching {
        file(c).readLines().mapNotNull { line ->
            val v = line.split(",").mapNotNull { it.toLongOrNull() }
            if (v.size == 3) Play(v[0], v[1], v[2]) else null
        }
    }.getOrDefault(emptyList())
}
