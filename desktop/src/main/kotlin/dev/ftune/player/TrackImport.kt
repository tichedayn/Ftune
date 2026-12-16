package dev.ftune.player

import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File
import java.util.logging.Level
import java.util.logging.Logger

/** Итог добавления своих треков. bases — имена добавленных треков (без расширения). */
data class AddResult(val bases: List<String>, val withCover: Int, val skipped: Int, val failed: Int) {
    fun summary(): String {
        if (bases.isEmpty()) {
            return if (skipped > 0 && failed == 0) tr("Эти файлы не поддерживаются. Подходят: {0}", AUDIO_EXT.sorted().joinToString(", "))
            else tr("Не удалось добавить треки")
        }
        val sb = StringBuilder(if (bases.size == 1) tr("Добавлен трек: {0}", bases[0]) else tr("Добавлено треков: {0}", bases.size))
        if (withCover > 0 && bases.size > 1) sb.append(tr(" (обложек: {0})", withCover))
        if (skipped > 0) sb.append(tr(" · пропущено неподдерживаемых: {0}", skipped))
        if (failed > 0) sb.append(tr(" · с ошибкой: {0}", failed))
        return sb.toString()
    }
}

private val FORBIDDEN = Regex("[\\\\/:*?\"<>|]")

/**
 * Копирует выбранные аудиофайлы в библиотеку. Название трека = имя файла. Исполнитель и встроенная
 * обложка берутся из тегов (mp3, m4a, flac, ogg…), если они есть. Файлы с занятым именем получают
 * суффикс « (2)», чужие треки никогда не перезаписываются.
 */
fun importAudioFiles(files: List<File>, dir: File): AddResult {
    try {
        Logger.getLogger("org.jaudiotagger").level = Level.OFF
    } catch (_: Throwable) {
    }
    dir.mkdirs()
    val added = ArrayList<String>()
    var covers = 0
    var skipped = 0
    var failed = 0
    for (src in files) {
        val ext = src.extension.lowercase()
        if (ext !in AUDIO_EXT || !src.isFile) {
            skipped++
            continue
        }
        val wanted = src.nameWithoutExtension.replace(FORBIDDEN, "_").trim().take(100).ifEmpty { "track" }
        var base = wanted
        var n = 2
        while (isTaken(dir, base)) base = "$wanted ($n)".also { n++ }
        val target = File(dir, "$base.$ext")
        try {
            src.copyTo(target, overwrite = false)
        } catch (e: Exception) {
            target.delete()
            failed++
            continue
        }
        try {
            val tag = AudioFileIO.read(target).tag
            val artist = tag?.getFirst(FieldKey.ARTIST)?.trim().orEmpty()
            if (artist.isNotEmpty()) File(dir, "$base.txt").writeText(artist)
            val art = tag?.firstArtwork?.binaryData
            if (art != null && art.isNotEmpty() && decodeImage(art) != null) {
                File(dir, "$base.jpg").writeBytes(art) // Skia определяет формат по содержимому
                covers++
            }
        } catch (_: Throwable) {
            // теги не прочитались — трек всё равно добавлен
        }
        added += base
    }
    return AddResult(added, covers, skipped, failed)
}

private fun isTaken(dir: File, base: String): Boolean =
    AUDIO_EXT.any { File(dir, "$base.$it").exists() } ||
            File(dir, "$base.jpg").exists() || File(dir, "$base.txt").exists()
