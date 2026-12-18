package dev.ftune.player.importer

class PlaylistImportManager {
    private val extractor = PlaylistExtractor()
    private val matcher = AudioMatcher()

    fun importPlaylist(url: String): List<PlaylistTrack> {
        return extractor.extract(url)
    }

    fun findAudio(track: PlaylistTrack): List<dev.ftune.player.Found> {
        // У SoundCloud уже есть точная ссылка на трек: искать «похожее» на YouTube не нужно, оттуда приходят чужие версии
        if (track.sourceUrl.contains("soundcloud.com/", true)) {
            return listOf(
                dev.ftune.player.Found(
                    track.title, track.artist, track.sourceUrl,
                    track.durationMs / 1000, track.artworkUrl
                )
            )
        }
        return matcher.find(track)
    }
}