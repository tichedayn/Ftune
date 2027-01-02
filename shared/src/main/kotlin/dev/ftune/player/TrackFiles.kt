package dev.ftune.player

import org.json.JSONObject
import java.io.File

/*
 * Раскладка библиотеки: в самой папке только аудио, обложки в covers/,
 * всё остальное о треке (ссылки и исполнитель) — одним файлом в info/.
 */
fun coverFile(dir: File, base: String): File = File(File(dir, "covers").apply { mkdirs() }, "$base.jpg")

fun infoFile(dir: File, base: String): File = File(File(dir, "info").apply { mkdirs() }, "$base.info")

private fun readInfo(file: File): JSONObject =
    runCatching { JSONObject(file.readText()) }.getOrElse { JSONObject() }

fun readArtist(dir: File, base: String): String = readInfo(infoFile(dir, base)).optString("artist").trim()

fun writeArtist(dir: File, base: String, artist: String) {
    val file = infoFile(dir, base)
    file.writeText(readInfo(file).put("artist", artist.trim()).toString())
}

/**
 * Переносит файлы старой раскладки (всё вперемешку в одной папке) на новые места.
 * Обложки, тексты и .info без аудио — мусор от прежних удалений, они стираются.
 */
fun migrateLibrary(dir: File, audioExt: Collection<String>) {
    val files = dir.listFiles()?.filter { it.isFile } ?: return
    val old = files.filter { it.extension in setOf("jpg", "info", "txt") }
    if (old.isEmpty()) return
    val audio = files.filter { it.extension.lowercase() in audioExt }.mapTo(HashSet()) { it.nameWithoutExtension }
    // .info раньше .txt: исполнитель дописывается в уже перенесённый файл
    for (file in old.sortedBy { it.extension != "info" }) {
        val base = file.nameWithoutExtension
        AppLog.logged("TrackFiles.migrate") {
            when {
                base !in audio -> file.delete()
                file.extension == "txt" -> {
                    writeArtist(dir, base, file.readText())
                    file.delete()
                }
                else -> {
                    val target = if (file.extension == "jpg") coverFile(dir, base) else infoFile(dir, base)
                    target.delete()
                    file.renameTo(target)
                }
            }
        }
    }
}
