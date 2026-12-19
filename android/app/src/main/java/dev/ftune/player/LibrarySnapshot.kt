package dev.ftune.player

import java.io.File

/** Immutable snapshot used to publish a background library refresh atomically. */
data class LibrarySnapshot(
    val tracks: List<Track>,
    val downloaded: Set<String>,
    val groups: Map<String, List<String>>,
    val covers: Map<String, File>,
    val history: List<HistoryEntry>
)
