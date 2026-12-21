package dev.ftune.player

/** Варианты сортировки библиотеки и плейлистов. id хранится в настройках. */
enum class LibSort(val id: Int, private val key: String) {
    NAME_ASC(0, "Название А–Я"),
    NAME_DESC(1, "Название Я–А"),
    ARTIST(2, "Исполнитель А–Я"),
    NEWEST(3, "Сначала новые"),
    OLDEST(4, "Сначала старые"),
    RECENT_PLAYED(5, "Недавно прослушанные"),
    MOST_PLAYED(6, "Чаще слушаемые"),
    SIZE(7, "Большие файлы сверху");

    /** Подпись на текущем языке: переводится при показе, а не один раз при запуске. */
    val label: String get() = tr(key)

    companion object {
        fun fromId(id: Int): LibSort = values().firstOrNull { it.id == id } ?: NAME_ASC
    }
}

/** Поиск по названию и исполнителю: каждое слово запроса должно встретиться где-то в «название + исполнитель». */
fun filterTracks(list: List<Track>, query: String): List<Track> {
    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return list
    return list.filter { t ->
        val hay = (t.title + " " + t.artist).lowercase()
        words.all { it in hay }
    }
}

fun sortTracks(list: List<Track>, sort: LibSort, history: List<HistoryEntry>): List<Track> {
    val byName = compareBy<Track, String>(String.CASE_INSENSITIVE_ORDER) { it.title }
    return when (sort) {
        LibSort.NAME_ASC -> list.sortedWith(byName)
        LibSort.NAME_DESC -> list.sortedWith(byName.reversed())
        LibSort.ARTIST -> list.sortedWith(
            compareBy<Track> { it.artist.isBlank() } // без исполнителя — в конец
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.artist }
                .then(byName)
        )
        LibSort.NEWEST, LibSort.OLDEST -> {
            val m = list.associateWith { it.file.lastModified() }
            val base = compareBy<Track> { m[it] ?: 0L }
            list.sortedWith((if (sort == LibSort.NEWEST) base.reversed() else base).then(byName))
        }
        LibSort.SIZE -> {
            val m = list.associateWith { it.file.length() }
            list.sortedWith(compareByDescending<Track> { m[it] ?: 0L }.then(byName))
        }
        LibSort.RECENT_PLAYED -> {
            val last = HashMap<String, Long>()
            for (e in history) last[e.track] = maxOf(last[e.track] ?: 0L, e.at)
            list.sortedWith(compareByDescending<Track> { last[it.title] ?: 0L }.then(byName))
        }
        LibSort.MOST_PLAYED -> {
            val count = history.groupingBy { it.track }.eachCount()
            list.sortedWith(compareByDescending<Track> { count[it.title] ?: 0 }.then(byName))
        }
    }
}

/** Возвращает треки выбранного плейлиста; null означает всю библиотеку. */
fun tracksInGroup(
    tracks: List<Track>,
    groups: Map<String, List<String>>,
    activeGroup: String?
): List<Track> {
    if (activeGroup == null) return tracks
    val titles = groups[activeGroup]?.toSet() ?: emptySet()
    return tracks.filter { it.title in titles }
}

/** Полный набор треков библиотеки после фильтрации по плейлисту, поиску и сортировке. */
fun visibleLibraryTracks(
    tracks: List<Track>,
    groups: Map<String, List<String>>,
    activeGroup: String?,
    query: String,
    sort: LibSort,
    history: List<HistoryEntry>,
    pinned: Set<String> = emptySet()
): List<Track> {
    val sorted = sortTracks(filterTracks(tracksInGroup(tracks, groups, activeGroup), query), sort, history)
    if (pinned.isEmpty()) return sorted
    // закреплённые всегда сверху (внутри каждой части сохраняется выбранная сортировка)
    val (top, rest) = sorted.partition { it.file.nameWithoutExtension in pinned }
    return top + rest
}
