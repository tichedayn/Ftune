package dev.ftune.player

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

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

private fun displayName(ctx: Context, uri: Uri): String {
    try {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0) c.getString(i)?.takeIf { it.isNotBlank() }?.let { return it }
            }
        }
    } catch (_: Exception) {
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
            target.delete()
            failed++
            continue
        }
        try {
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(target.absolutePath)
                val artist = (mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?: mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST))
                    ?.trim().orEmpty()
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
                try { mmr.release() } catch (_: Throwable) {}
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
