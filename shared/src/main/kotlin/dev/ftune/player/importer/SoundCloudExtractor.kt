
package dev.ftune.player.importer

import dev.ftune.player.tr
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

class SoundCloudExtractor {

    fun extract(url: String): List<PlaylistTrack> {
        val info = PlaylistInfo.getInfo(url)
        val result = mutableListOf<PlaylistTrack>()

        fun addItems(items: List<StreamInfoItem>) {
            for (item in items) {
                val title = item.name?.trim().orEmpty()
                val trackUrl = item.url.orEmpty()
                val artist = item.uploaderName?.trim().orEmpty()

                // Отбрасываем технические названия и URI
                if (title.isBlank()) continue
                if (title.equals("his his", ignoreCase = true)) continue
                if (title.startsWith("soundcloud:", ignoreCase = true)) continue

                // Нужна настоящая ссылка на страницу трека
                if (!trackUrl.startsWith("https://soundcloud.com/")) continue

                result.add(
                    PlaylistTrack(
                        title = title,
                        artist = artist,
                        durationMs = item.duration.coerceAtLeast(0) * 1000L,
                        artworkUrl = item.thumbnails.firstOrNull()?.url,
                        sourceUrl = trackUrl,
                        source = "SoundCloud"
                    )
                )
            }
        }

        addItems(info.relatedItems)

        val service = NewPipe.getService("SoundCloud")
        var nextPage = info.nextPage

        while (nextPage != null && result.size < 500) {
            val page = PlaylistInfo.getMoreItems(service, url, nextPage)
            addItems(page.items)
            nextPage = page.nextPage
        }

        if (result.isEmpty()) {
            throw Exception(tr("Не удалось получить реальные треки SoundCloud"))
        }

        return result.distinctBy { it.sourceUrl }
    }
}
