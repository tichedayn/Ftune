package dev.ftune.player

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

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

private fun displayName(ctx: Context, uri: Uri): String {
    try {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0) c.getString(i)?.takeIf { it.isNotBlank() }?.let { return it }
            }
        }
    } catch (error: Exception) {
        AppLog.error("Unable to read selected audio name for $uri", error)
    }
    return uri.lastPathSegment?.substringAfterLast('/').orEmpty()
}

/**
 * Копирует выбранные аудиофайлы в библиотеку. Название трека = имя файла. Исполнитель и встроенная
 * обложка берутся из тегов, если они есть. Файлы с занятым именем получают суффикс « (2)»,
 * чужие треки никогда не перезаписываются.
 */
fun importAudioUris(ctx: Context, uris: List<Uri>, dir: File): AddResult {
    dir.mkdirs()
    val added = ArrayList<String>()
    var covers = 0
    var skipped = 0
    var failed = 0
    var duplicates = 0
    val knownHashes = existingAudioHashes(dir, AUDIO_EXT)
    for (uri in uris) {
        val name = displayName(ctx, uri)
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext !in AUDIO_EXT) {
            skipped++
            continue
        }
        val wanted = name.substringBeforeLast('.').replace(FORBIDDEN, "_").trim().take(100).ifEmpty { "track" }
        var base = wanted
        var n = 2
        while (isTaken(dir, base)) base = "$wanted ($n)".also { n++ }
        val target = File(dir, "$base.$ext")
        try {
            val input = ctx.contentResolver.openInputStream(uri) ?: throw IllegalStateException("open")
            input.use { i -> target.outputStream().use { o -> i.copyTo(o) } }
        } catch (e: Exception) {
            AppLog.error("Unable to import audio URI $uri", e)
            target.delete()
            failed++
            continue
        }
        val hash = try {
            sha256(target)
        } catch (error: Exception) {
            AppLog.error("Unable to hash imported audio $name", error)
            target.delete()
            failed++
            continue
        }
        if (!knownHashes.add(hash)) {
            target.delete()
            duplicates++
            continue
        }
        var tagTitle: String? = null
        var tagArtist: String? = null
        try {
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(target.absolutePath)
                val artist = (mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?: mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST))
                    ?.trim().orEmpty()
                tagTitle = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                tagArtist = artist
                if (artist.isNotEmpty()) File(dir, "$base.txt").writeText(artist)
                val art = mmr.embeddedPicture
                if (art != null && art.isNotEmpty()) {
                    // убеждаемся, что это картинка, которую можно показать
                    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeByteArray(art, 0, art.size, bounds)
                    if (bounds.outWidth > 0) {
                        File(dir, "$base.jpg").writeBytes(art)
                        covers++
                    }
                }
            } finally {
                try {
                    mmr.release()
                } catch (error: Throwable) {
                    AppLog.error("Unable to release media metadata reader for ${target.name}", error)
                }
            }
        } catch (error: Throwable) {
            AppLog.error("Unable to read tags for imported audio ${target.name}", error)
            // теги не прочитались — трек всё равно добавлен
        }
        if (AutoNames.enabled) {
            // чистое название (из тега или имени файла) и исполнитель, если в тегах его нет
            val parsed = cleanImportName(name.substringBeforeLast('.'), tagTitle, tagArtist)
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
