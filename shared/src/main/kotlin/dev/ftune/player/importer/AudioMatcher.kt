package dev.ftune.player.importer

import dev.ftune.player.Found
import dev.ftune.player.searchBestMatches

class AudioMatcher {

    fun find(track: PlaylistTrack): List<Found> {

        val query = listOf(
            track.title,
            track.artist
        ).filter { it.isNotBlank() }
            .joinToString(" ")

        val found = searchBestMatches(query, 8)
        if (track.durationMs <= 0L) return found.take(5)
        // Сначала версии с длиной, близкой к оригиналу: так реже попадаются ремиксы, нарезки и концертные записи
        val want = track.durationMs / 1000
        return found.sortedBy { f ->
            val diff = kotlin.math.abs(f.durationSec - want)
            if (diff <= 10) 0 else if (diff <= 30) 1 else 2
        }.take(5)
    }
}