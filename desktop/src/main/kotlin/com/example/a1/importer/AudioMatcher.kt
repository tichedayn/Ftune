package com.example.a1.importer

import com.example.a1.Found
import com.example.a1.searchBestMatches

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