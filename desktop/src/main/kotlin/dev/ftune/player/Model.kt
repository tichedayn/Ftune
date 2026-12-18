package dev.ftune.player

import java.io.File

// ====================== Модель и файлы ======================

/** stamp меняется при замене обложки/автора, чтобы интерфейс перерисовал трек, даже если пути те же. */
data class Track(val file: File, val title: String, val artist: String, val cover: File?, val stamp: Long = 0L)

val AUDIO_EXT = setOf("m4a", "webm", "opus", "ogg", "oga", "mp3", "flac", "wav", "aac")

fun loadTracks(dir: File): List<Track> {
    val pending = PendingDelete.paths()
    return (dir.listFiles() ?: emptyArray())
        .filter { it.extension.lowercase() in AUDIO_EXT && it.absolutePath !in pending }
        .sortedBy { it.name.lowercase() }
        .map { f ->
            val base = f.nameWithoutExtension
            val cover = File(dir, "$base.jpg").takeIf { it.exists() }
            val txt = File(dir, "$base.txt").takeIf { it.exists() }
            val artist = try {
                txt?.readText()?.trim() ?: ""
            } catch (e: Exception) {
                ""
            }
            Track(f, base, artist, cover, (cover?.lastModified() ?: 0L) + (txt?.lastModified() ?: 0L))
        }
}


fun Track.toItem(): MediaItem =
    MediaItem(
        mediaId = file.absolutePath,
        file = file,
        title = title,
        artist = artist.ifEmpty { null }
    )

fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}


/**
 * Длительность из заголовка файла (jaudiotagger), считается в фоне и запоминается.
 * Нужна как страховка: встроенные движки иногда неверно определяют длительность.
 */
object DurationProbe {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val busy = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val exec = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "duration-probe").apply { isDaemon = true }
    }

    fun get(id: String): Long = cache[id] ?: -1L

    fun request(id: String, file: File) {
        if (cache.containsKey(id) || !busy.add(id)) return
        exec.execute {
            try {
                try {
                    java.util.logging.Logger.getLogger("org.jaudiotagger").level = java.util.logging.Level.OFF
                } catch (loggedError: Throwable) { AppLog.error("Caught exception in Model.kt:64", loggedError) }
                val h = org.jaudiotagger.audio.AudioFileIO.read(file).audioHeader
                val ms = (h.preciseTrackLength * 1000.0).toLong()
                cache[id] = if (ms > 0) ms else h.trackLength * 1000L
            } catch (_: Throwable) {
                cache[id] = -1L
            } finally {
                busy.remove(id)
            }
        }
    }

    /** Файл изменился (перекодирован, переименован): забываем старое значение. */
    fun forget(id: String) {
        cache.remove(id)
    }
}

/**
 * Файлы, которые не удалось стереть (на Windows их может держать открытыми плеер или проводник).
 * Они скрываются из библиотеки и удаляются при следующей возможности.
 */
object PendingDelete {
    private val file = File(AppPaths.dataDir, "pending_delete.txt")

    @Synchronized
    fun paths(): Set<String> = try {
        if (file.exists()) file.readLines().map { it.trim() }.filter { it.isNotEmpty() }.toSet() else emptySet()
    } catch (_: Exception) {
        emptySet()
    }

    @Synchronized
    fun add(files: Collection<File>) {
        if (files.isEmpty()) return
        try {
            file.parentFile?.mkdirs()
            file.writeText((paths() + files.map { it.absolutePath }).joinToString("\n"))
        } catch (loggedError: Exception) { AppLog.error("Caught exception in Model.kt:103", loggedError) }
    }

    /** Пробует удалить всё, что осталось с прошлых раз. */
    @Synchronized
    fun retry() {
        val all = paths()
        if (all.isEmpty()) return
        val left = all.filter { p ->
            val f = File(p)
            f.exists() && !f.delete()
        }
        try {
            if (left.isEmpty()) file.delete() else file.writeText(left.joinToString("\n"))
        } catch (loggedError: Exception) { AppLog.error("Caught exception in Model.kt:118", loggedError) }
    }
}

/** Стирает файл, при необходимости несколько раз: после остановки плеера Windows отпускает его не сразу. */
suspend fun deleteFileReliably(f: File): Boolean {
    repeat(14) { attempt ->
        if (!f.exists() || f.delete()) return true
        if (attempt == 4) System.gc()
        kotlinx.coroutines.delay(100L * (attempt + 1).coerceAtMost(5))
    }
    return !f.exists()
}
