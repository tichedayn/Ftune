package dev.ftune.player

import java.io.File

/** Файлы текста трека: расширение внутри архива → файл на диске. */
private fun lyricsFiles(cache: File) = listOf("lyr" to cache, "sync" to File(cache.path + ".sync"), "lrc" to ownFile(cache))

/** Ключ текста зависит от того, как плеер подписал трек, поэтому проверяются все варианты подписи. */
private fun caches(dir: File, artist: String, title: String): List<File> =
    listOf(artist, artist.ifEmpty { "null" }).distinct().flatMap { a ->
        listOf(title, shownTitle(title, artist)).distinct().map { lyricsFile(dir, a, it) }
    }

/** Что класть в архив: «расширение» to файл. Старые версии приложения эти расширения пропускают. */
internal fun lyricsForExport(dir: File, artist: String, title: String): List<Pair<String, File>> =
    caches(dir, artist, title).flatMap { lyricsFiles(it) }.filter { it.second.isFile }.distinctBy { it.first }

/** Кладёт файл из архива на место; уже имеющийся не перетирает. */
internal fun placeLyrics(dir: File, artist: String, title: String, ext: String, from: File) {
    for (cache in caches(dir, artist, title)) {
        val target = lyricsFiles(cache).first { it.first == ext }.second
        if (!target.exists()) {
            target.parentFile?.mkdirs()
            from.copyTo(target)
        }
    }
}
