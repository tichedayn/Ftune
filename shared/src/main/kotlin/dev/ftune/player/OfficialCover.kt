package dev.ftune.player

/**
 * Квадратная обложка альбома из «Песен» YouTube Music для только что скачиваемого трека.
 * Берётся, только если это тот же ролик или совпали название (с пометками версии), исполнитель и длительность:
 * лучше оставить кадр из ролика, чем поставить чужую обложку.
 */
fun officialCoverUrl(sourceUrl: String, title: String, artist: String, durationSec: Long): String? {
    if (title.isBlank()) return null
    return try {
        pickOfficialCover(searchMusicDirect("$artist $title".trim()).items, sourceUrl, title, artist, durationSec)
    } catch (e: Exception) {
        AppLog.error("Official cover search failed", e)
        null
    }
}

private val VIDEO_ID = Regex("""(?:[?&]v=|youtu\.be/)([\w-]{11})""")
private val THUMB_SIZE = Regex("""=w\d+-h\d+[^/]*$""")

private fun letters(s: String) = s.lowercase().replace('ё', 'е').filter { it.isLetterOrDigit() }

// название без «feat.», но с пометками версии: ремикс не должен получить обложку оригинала
private fun songKey(title: String, artist: String): String {
    val (main, marks) = splitVersionMarks(shownTitle(stripNameJunk(title), artist))
    return letters(main) + "|" + marks.filterNot { it.startsWith("feat. ") }.map { letters(it) }.sorted().joinToString()
}

private fun artistKeys(s: String): Set<String> =
    s.split(Regex("""(?i)\s*(?:,|&|;|\bfeat\.?|\bft\.?|\s(?:x|и|and)\s)\s*"""))
        .map { letters(cleanArtistName(it)) }.filter { it.isNotEmpty() }.toSet()

internal fun pickOfficialCover(found: List<Found>, sourceUrl: String, title: String, artist: String, durationSec: Long): String? {
    val id = VIDEO_ID.find(sourceUrl)?.groupValues?.get(1)
    val wanted = songKey(title, artist)
    val who = artistKeys(artist)
    val match = found.firstOrNull { id != null && VIDEO_ID.find(it.url)?.groupValues?.get(1) == id }
        ?: found.firstOrNull {
            songKey(it.title, it.artist) == wanted &&
                artistKeys(it.artist).any { a -> a in who } &&
                durationSec > 0 && it.durationSec > 0 && kotlin.math.abs(it.durationSec - durationSec) <= 7
        }
    val thumb = match?.thumb ?: return null
    // только квадратные обложки альбомов: у них размер задаётся в адресе, просим покрупнее
    return if (THUMB_SIZE.containsMatchIn(thumb)) THUMB_SIZE.replace(thumb, "=w1200-h1200-l90-rj") else null
}
