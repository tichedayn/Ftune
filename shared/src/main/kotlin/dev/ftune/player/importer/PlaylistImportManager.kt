package dev.ftune.player.importer

class PlaylistImportManager {
    private val extractor = PlaylistExtractor()
    private val matcher = AudioMatcher()

    fun importPlaylist(url: String): List<PlaylistTrack> {
        return extractor.extract(url)
    }

    fun findAudio(track: PlaylistTrack) =
        matcher.find(track)
}