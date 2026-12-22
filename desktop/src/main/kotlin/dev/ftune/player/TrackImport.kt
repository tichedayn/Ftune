package dev.ftune.player

import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File
import java.util.logging.Level
import java.util.logging.Logger

/** Итог добавления своих треков. bases — имена добавленных треков (без расширения). */
data class AddResult(
    val bases: List<String>,
    val withCover: Int,
    val skipped: Int,
    val failed: Int,
    val duplicates: Int = 0
) {
    fun summary(): String {
        if (bases.isEmpty()) {
            return when {
                duplicates > 0 && skipped == 0 && failed == 0 -> tr("Эти треки уже есть в библиотеке: {0}", duplicates)
                skipped > 0 && failed == 0 -> tr("Эти файлы не поддерживаются. Подходят: {0}", AUDIO_EXT.sorted().joinToString(", "))
                else -> tr("Не удалось добавить треки")
            }
        }
        val sb = StringBuilder(if (bases.size == 1) tr("Добавлен трек: {0}", bases[0]) else tr("Добавлено треков: {0}", bases.size))
        if (withCover > 0 && bases.size > 1) sb.append(tr(" (обложек: {0})", withCover))
        if (skipped > 0) sb.append(tr(" · пропущено неподдерживаемых: {0}", skipped))
        if (failed > 0) sb.append(tr(" · с ошибкой: {0}", failed))
        if (duplicates > 0) sb.append(tr(" · уже в библиотеке: {0}", duplicates))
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
    } catch (loggedError: Throwable) { AppLog.error("Caught exception in TrackImport.importAudioFiles", loggedError) }
    dir.mkdirs()
    val added = ArrayList<String>()
    var covers = 0
    var skipped = 0
    var failed = 0
    var duplicates = 0
    val knownHashes = existingAudioHashes(dir, AUDIO_EXT)
    for (src in files) {
        val ext = src.extension.lowercase()
        if (ext !in AUDIO_EXT || !src.isFile) {
            skipped++
            continue
        }
        val hash = try {
            sha256(src)
        } catch (error: Exception) {
            AppLog.error("Unable to hash imported audio ${src.name}", error)
            failed++
            continue
        }
        if (hash in knownHashes) {
            duplicates++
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
            AppLog.error("Unable to copy imported audio ${src.name}", e)
            target.delete()
            failed++
            continue
        }
        knownHashes += hash
        var tagTitle: String? = null
        var tagArtist: String? = null
        try {
            val tag = AudioFileIO.read(target).tag
            tagTitle = tag?.getFirst(FieldKey.TITLE)
            val artist = tag?.getFirst(FieldKey.ARTIST)?.trim().orEmpty()
            tagArtist = artist
            if (artist.isNotEmpty()) File(dir, "$base.txt").writeText(artist)
            val art = tag?.firstArtwork?.binaryData
            if (art != null && art.isNotEmpty() && decodeImage(art) != null) {
                File(dir, "$base.jpg").writeBytes(art) // Skia определяет формат по содержимому
                covers++
            }
        } catch (error: Throwable) {
            AppLog.error("Unable to read tags for imported audio ${target.name}", error)
            // теги не прочитались — трек всё равно добавлен
        }
        if (AutoNames.enabled) {
            // чистое название (из тега или имени файла) и исполнитель, если в тегах его нет
            val parsed = cleanImportName(src.nameWithoutExtension, tagTitle, tagArtist)
            base = renameImported(dir, base, ext, parsed.title, AUDIO_EXT)
            if (parsed.artist.isNotBlank()) runCatching { File(dir, "$base.txt").writeText(parsed.artist) }
        }
        added += base
    }
    return AddResult(added, covers, skipped, failed, duplicates)
}

private fun isTaken(dir: File, base: String): Boolean =
    AUDIO_EXT.any { File(dir, "$base.$it").exists() } ||
            File(dir, "$base.jpg").exists() || File(dir, "$base.txt").exists()
