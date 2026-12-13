package dev.ftune.player.importer

data class PlaylistTrack(
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long = 0,
    val artworkUrl: String? = null,
    val sourceUrl: String,
    val source: String
)