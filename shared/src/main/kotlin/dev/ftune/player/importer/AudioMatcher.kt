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

        return searchBestMatches(query, 5)
    }
}