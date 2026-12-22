package dev.ftune.player

import org.json.JSONObject
import java.io.File

/** Откуда скачан трек: лежит рядом с ним в файле «название.info». */
fun writeSourceInfo(dir: File, base: String, url: String, title: String, uploader: String?) {
    runCatching {
        File(dir, "$base.info").writeText(JSONObject().put("url", url).put("title", title)
            .put("uploader", uploader.orEmpty()).put("saved", System.currentTimeMillis()).toString())
    }
}

fun sourceInfo(track: File): JSONObject? = runCatching {
    JSONObject(File(track.parentFile, track.nameWithoutExtension + ".info").readText())
}.getOrNull()

/** Добавляет к .info исходную ссылку и метаданные записи из импортированного плейлиста. */
fun writeImportSourceInfo(dir: File, base: String, track: dev.ftune.player.importer.PlaylistTrack) {
    runCatching {
        val file = File(dir, "$base.info")
        val info = if (file.isFile) runCatching { JSONObject(file.readText()) }.getOrElse { JSONObject() } else JSONObject()
        info.put("importUrl", track.sourceUrl)
            .put("importSource", track.source)
            .put("importTitle", track.title)
            .put("importArtist", track.artist)
        if (info.optString("url").isBlank()) info.put("url", track.sourceUrl)
        if (info.optString("title").isBlank()) info.put("title", track.title)
        if (info.optString("uploader").isBlank()) info.put("uploader", track.artist)
        file.writeText(info.toString())
    }
}

fun videoId(url: String): String =
    Regex("""(?:[?&]v=|youtu\.be/|/shorts/)([\w-]{11})""").find(url)?.groupValues?.get(1).orEmpty()