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

            SpotifyExtractor.LINK.containsMatchIn(cleanUrl) ->
                spotify.extract(cleanUrl)

            isSoundCloudList(cleanUrl) ->
                soundcloud.extract(cleanUrl)

            cleanUrl.contains("soundcloud.com/") ->
                throw IllegalArgumentException(tr("Это ссылка на отдельный трек, а не плейлист"))

            else ->
                throw IllegalArgumentException(tr("Этот источник пока не поддерживается"))
        }
    }

    companion object {
        /** Плейлист, профиль или альбом SoundCloud (не отдельный трек). Определяется по самой ссылке, без запросов в сеть. */
        fun isSoundCloudList(u: String): Boolean {
            val url = u.trim().substringBefore("?").trimEnd('/')
            if (!url.contains("soundcloud.com/", true)) return false
            if (url.contains("/sets/", true)) return true
            return try {
                val service = org.schabi.newpipe.extractor.NewPipe.getServiceByUrl(url)
                val type = service.getLinkTypeByUrl(url)
                type == org.schabi.newpipe.extractor.StreamingService.LinkType.PLAYLIST ||
                        type == org.schabi.newpipe.extractor.StreamingService.LinkType.CHANNEL
            } catch (_: Throwable) {
                false
            }
        }

        /** Ссылки, которые разбирает этот импортёр (плейлист-вид): их надо вести через него, а не через обычный поиск. */
        fun supports(url: String): Boolean {
            val u = url.trim()
            return SpotifyExtractor.LINK.containsMatchIn(u) ||
                    isSoundCloudList(u) ||
                    YandexMusicExtractor.matches(u)
        }
    }
}
