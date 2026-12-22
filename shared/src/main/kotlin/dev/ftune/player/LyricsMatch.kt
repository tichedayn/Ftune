package dev.ftune.player

/** Всё, что известно о треке: по этим данным ищется и оценивается текст. */
data class TrackMeta(
    val title: String,
    val artist: String,
    val album: String = "",
    val videoId: String = "",
    val videoTitle: String = ""
)

/** С этой оценки вариант считается тем самым треком. */
const val GOOD_MATCH = 70

private val VERSION = Regex("""(?i)(?<!\p{L})(remix|live|acoustic|instrumental|karaoke|sped[ -]?up|slowed|nightcore|cover|ремикс|акустика|кавер)(?!\p{L})""")

private fun versions(s: String) = VERSION.findAll(s).map { it.value.lowercase().replace("-", " ") }.toSet()

/** Найдена другая версия песни (ремикс, концерт и т. п.), чем играет. */
fun versionClash(meta: TrackMeta, found: String): Boolean =
    found.isNotBlank() && versions(found) != versions(meta.title + " " + meta.videoTitle)

/**
 * Оценка 0..100: название 40, исполнитель 30, длительность 20, альбом 10.
 * null — данных нет: даётся часть баллов, без штрафа и без полной награды.
 */
fun lyricsScore(title: Double?, artist: Boolean?, diffMs: Long?, album: Boolean?, clash: Boolean): Int {
    var score = title?.let { (it * 40).toInt() } ?: 30
    score += when (artist) { true -> 30; false -> 0; null -> 22 }
    score += when {
        diffMs == null -> 10
        diffMs <= 1000 -> 20
        diffMs <= 2000 -> 16
        diffMs <= 5000 -> 8
        else -> 0
    }
    score += when (album) { true -> 10; false -> 3; null -> 5 }
    if (clash) score -= 30
    return score.coerceIn(0, 100)
}
