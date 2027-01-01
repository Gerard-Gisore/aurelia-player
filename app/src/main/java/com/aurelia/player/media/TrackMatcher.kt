package com.aurelia.player.media

import kotlin.math.abs
import kotlin.math.log10

/** Pure ranking of YouTube search hits, so the plain audio release beats videos, live takes and edits. */
object TrackMatcher {
    data class Candidate(val id: String, val title: String, val channel: String, val durationSec: Int = 0, val views: Long = 0)
    data class Match(val candidate: Candidate, val label: String, val score: Double) {
        val url get() = "https://www.youtube.com/watch?v=${candidate.id}"
    }

    private val variants = listOf(
        "live", "cover", "remix", "karaoke", "instrumental", "sped up", "slowed", "reverb", "nightcore",
        "8d", "mashup", "reaction", "concert", "performance", "acoustic", "teaser", "trailer", "full album"
    )

    private fun words(s: String): List<String> =
        s.lowercase().replace("'", "").replace("’", "").split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    private fun phrase(s: String) = " " + words(s).joinToString(" ") + " "

    private fun coverage(wanted: List<String>, have: Set<String>) =
        if (wanted.isEmpty()) 0.0 else wanted.count { it in have }.toDouble() / wanted.size

    /** True when catalogue data describes the song that was asked for. */
    fun sameSong(query: String, artist: String, title: String): Boolean {
        val asked = words(query).toSet()
        val core = title.replace(Regex("[(\\[].*?[)\\]]"), " ")
        val singer = words(artist)
        return coverage(words(core), asked) >= 0.8 && (singer.isEmpty() || singer.any { it in asked })
    }

    fun rank(artist: String, title: String, hits: List<Candidate>, expectedSec: Int = 0): Match? {
        val wantTitle = words(title.replace(Regex("[(\\[].*?[)\\]]"), " "))
        val wantArtist = words(artist)
        val asked = phrase("$artist $title")
        return hits.mapNotNull { c ->
            val channelName = c.channel.removeSuffix(" - Topic")
            val all = words("${c.title} $channelName").toSet()
            if (coverage(wantTitle, all) < 0.7 || c.durationSec > 900) return@mapNotNull null
            if (wantArtist.isNotEmpty() && wantArtist.none { it in all }) return@mapNotNull null

            val name = phrase(c.title)
            val byArtist = wantArtist.isNotEmpty() && coverage(wantArtist, words(channelName).toSet()) >= 0.5
            val topic = c.channel.endsWith(" - Topic")
            val officialAudio = " official audio " in name
            val unwanted = variants.count { " $it " in name && " $it " !in asked }
            val video = " music video " in name || " official video " in name
            val lyric = " lyrics " in name || " lyric " in name

            var score = coverage(wantTitle, all) * 30 + log10(c.views + 1.0)
            if (byArtist) score += 25
            if (topic) score += 35
            if (officialAudio) score += 25
            score -= unwanted * 60
            if (video) score -= 20
            if (lyric) score -= 15
            if (expectedSec > 0 && c.durationSec > 0) {
                val off = abs(expectedSec - c.durationSec)
                if (off <= 3) score += 15 else if (off > 20) score -= 30
            }
            // Deliberately never says "studio original": a search result cannot prove that.
            val label = when {
                unwanted == 0 && !video && !lyric && byArtist && topic -> "Official audio release (artist's Topic channel)"
                unwanted == 0 && byArtist && officialAudio -> "Official audio (artist's channel)"
                else -> "Unverified match: ${c.channel}"
            }
            Match(c, label, score)
        }.maxByOrNull { it.score }
    }
}
