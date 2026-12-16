package dev.ftune.player.importer

import dev.ftune.player.tr

class PlaylistExtractor {
    private val spotify = SpotifyExtractor()
    private val soundcloud = SoundCloudExtractor()
    private val yandex = YandexMusicExtractor()

    fun extract(url: String): List<PlaylistTrack> {
        val cleanUrl = url.substringBefore("?").trimEnd('/')

        return when {
            YandexMusicExtractor.matches(cleanUrl) ->
                yandex.extract(cleanUrl)

            cleanUrl.contains("open.spotify.com/playlist/") ->
                spotify.extract(cleanUrl)

            cleanUrl.contains("soundcloud.com/") &&
                    cleanUrl.contains("/sets/") ->
                soundcloud.extract(cleanUrl)

            cleanUrl.contains("soundcloud.com/") ->
                throw IllegalArgumentException(tr("Это ссылка на отдельный трек, а не плейлист"))

            else ->
                throw IllegalArgumentException(tr("Этот источник пока не поддерживается"))
        }
    }

    companion object {
        /** Ссылки, которые разбирает этот импортёр (плейлист-вид): их надо вести через него, а не через обычный поиск. */
        fun supports(url: String): Boolean {
            val u = url.trim()
            return u.contains("open.spotify.com/playlist/", true) ||
                    (u.contains("soundcloud.com/", true) && u.contains("/sets/", true)) ||
                    YandexMusicExtractor.matches(u)
        }
    }
}
