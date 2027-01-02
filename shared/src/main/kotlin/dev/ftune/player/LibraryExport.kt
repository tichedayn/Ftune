package dev.ftune.player

import java.io.BufferedOutputStream
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject

enum class ExportFormat(val ext: String) {
    ZIP("zip"),
    JSON("json"),
    CSV("csv")
}

/**
 * Экспорт библиотеки.
 *  ZIP  — аудио в tracks/, обложки в covers/, а также library.json (там и авторы) и library.csv.
 *         Импорт смотрит только на имя файла, не на папку, поэтому прежние архивы читаются как раньше.
 *         Структура совместима в обе стороны: новые поля только добавляются (старые версии их игнорируют),
 *         а импорт (LibraryImport) понимает и все прежние варианты. Не удаляйте и не переименовывайте поля
 *         "title", "artist", "url", "file", "playlists", "state" — их ждут старые версии приложения.
 *  JSON — список треков + настройки, плейлисты и история (формат совпадает с тем, что понимает импорт: title / artist / url).
 *  CSV  — таблица title, artist, url, file, format, size_bytes (UTF-8 с BOM, открывается в Excel).
 */
object LibraryExport {

    const val FORMAT_REVISION = 2

    private class Row(val track: Track, val url: String?, val groups: List<String>, val pinned: Boolean) {
        val format: String = track.file.extension.lowercase()
        val size: Long = track.file.length()
    }

    private fun rows(tracks: List<Track>, store: LibraryStore): List<Row> {
        val g = store.groups()
        val pins = store.pinned()
        // файл мог исчезнуть после того, как список треков был снят: такой трек пропускаем, а не обрываем весь экспорт
        return tracks.filter { it.file.isFile }.map { t ->
            Row(t, store.sourceUrl(t.title), g.filterValues { t.title in it }.keys.toList(), t.title in pins)
        }
    }

    private fun stamp(): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(Date())

    private fun buildJson(rows: List<Row>, filePrefix: String, store: LibraryStore): String {
        val arr = JSONArray()
        for (r in rows) {
            val o = JSONObject()
            o.put("title", r.track.title)
            o.put("artist", r.track.artist)
            if (r.url != null) o.put("url", r.url)
            o.put("file", filePrefix + r.track.file.name)
            o.put("format", r.format)
            // закреп и дата добавления (по ней работает «Сначала новые»)
            if (r.pinned) o.put("pinned", true)
            o.put("added", r.track.file.lastModified())
            // откуда взят трек, включая ссылку импорта
            sourceInfo(r.track.file)?.let { o.put("info", it) }
            o.put("sizeBytes", r.size)
            if (r.groups.isNotEmpty()) o.put("playlists", JSONArray(r.groups))
            arr.put(o)
        }
        return JSONObject()
            .put("app", "Ftune")
            // "version" оставлен для старых версий; "format" — редакция схемы: 2 = есть state, playlists и artist
            .put("version", 1)
            .put("format", FORMAT_REVISION)
            .put("exportedAt", stamp())
            .put("count", rows.size)
            // настройки, все плейлисты (в т.ч. пустые) и история — восстанавливаются при импорте
            .put("state", store.exportState())
            .put("tracks", arr)
            .toString(2)
    }

    private fun csvCell(raw: String): String {
        // Защита от формул в Excel: названия приходят из интернета
        val safe = if (raw.isNotEmpty() && raw[0] in "=+-@") "'$raw" else raw
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' })
            "\"" + safe.replace("\"", "\"\"") + "\""
        else safe
    }

    private fun buildCsv(rows: List<Row>): String {
        val sb = StringBuilder("\uFEFF")
        sb.append("title,artist,url,file,format,size_bytes,playlists\r\n")
        for (r in rows) {
            sb.append(
                listOf(
                    r.track.title, r.track.artist, r.url.orEmpty(),
                    r.track.file.name, r.format, r.size.toString(), r.groups.joinToString(";")
                ).joinToString(",") { csvCell(it) }
            ).append("\r\n")
        }
        return sb.toString()
    }

    private fun copyFile(f: File, zip: ZipOutputStream, entryName: String) {
        zip.putNextEntry(ZipEntry(entryName))
        f.inputStream().use { it.copyTo(zip, 64 * 1024) }
        zip.closeEntry()
    }

    fun write(format: ExportFormat, out: OutputStream, tracks: List<Track>, store: LibraryStore, lyricsDir: File? = null) {
        val rows = rows(tracks, store)
        when (format) {
            ExportFormat.JSON -> out.write(buildJson(rows, "", store).toByteArray(Charsets.UTF_8))
            ExportFormat.CSV -> out.write(buildCsv(rows).toByteArray(Charsets.UTF_8))
            ExportFormat.ZIP -> ZipOutputStream(BufferedOutputStream(out)).use { zip ->
                // текстовые файлы — со сжатием
                zip.putNextEntry(ZipEntry("library.json"))
                zip.write(buildJson(rows, "tracks/", store).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("library.csv"))
                zip.write(buildCsv(rows).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                // аудио и картинки уже сжаты — не тратим на них время
                zip.setLevel(Deflater.NO_COMPRESSION)
                for (r in rows) {
                    val t = r.track
                    copyFile(t.file, zip, "tracks/" + t.file.name)
                    t.cover?.takeIf { it.isFile }?.let { copyFile(it, zip, "covers/" + it.name) }
                    // тексты, сдвиги с вырезами и свои .lrc
                    if (lyricsDir != null) for ((ext, file) in lyricsForExport(lyricsDir, t.artist, t.title)) {
                        copyFile(file, zip, "lyrics/${t.title}.$ext")
                    }
                }
            }
        }
        out.flush()
    }
}
