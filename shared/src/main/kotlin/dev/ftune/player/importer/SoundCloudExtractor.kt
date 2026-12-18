package dev.ftune.player.importer

import dev.ftune.player.CollectionImporter
import dev.ftune.player.tr

/**
 * Списки SoundCloud (плейлисты, альбомы, профили). Разбор идёт тем же кодом, что и импорт из настроек,
 * поэтому результат одинаков с обеих кнопок импорта.
 */
class SoundCloudExtractor {

    fun extract(url: String): List<PlaylistTrack> {
        val result = CollectionImporter.importUrl(url)
            .filter { f ->
                // Отбрасываем технические названия и заглушки вместо реальных треков
                f.title.isNotBlank() &&
                        !f.title.equals("his his", ignoreCase = true) &&
                        !f.title.startsWith("soundcloud:", ignoreCase = true) &&
                        f.url.startsWith("http")
            }
            .map { f ->
                PlaylistTrack(
                    title = f.title.trim(),
                    artist = f.artist.trim(),
                    durationMs = f.durationSec.coerceAtLeast(0) * 1000L,
                    artworkUrl = f.thumb,
                    sourceUrl = f.url,
                    source = "SoundCloud"
                )
            }
            .take(500)

        if (result.isEmpty()) {
            throw Exception(tr("Не удалось получить реальные треки SoundCloud"))
        }
        return result.distinctBy { it.sourceUrl }
    }
}
