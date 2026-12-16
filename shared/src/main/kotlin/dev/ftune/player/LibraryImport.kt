package dev.ftune.player

import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream
import org.json.JSONObject

/**
 * Импорт ZIP, созданного экспортом библиотеки (аудио + обложки + авторы + library.json).
 * Существующие файлы не перезаписываются. Группы и ссылки-источники восстанавливаются из library.json.
 */
object LibraryImport {

    data class Result(
        val imported: Int,
        val skipped: Int,
        val groupsRestored: Int,
        /** Имена (без расширения) всех аудио из архива, и новых, и уже существовавших. */
        val bases: Set<String> = emptySet(),
        /** Что восстановлено из блока state (настройки, плейлисты, история); null — в архиве его не было. */
        val state: StateResult? = null
    )

    private val SIDE_EXT = setOf("jpg", "txt")

    fun importZip(input: InputStream, dir: File, store: LibraryStore): Result {
        dir.mkdirs()
        val importedBases = HashSet<String>()
        val skippedBases = HashSet<String>()
        var meta: JSONObject? = null

        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                // только имя файла: защита от «../» в путях архива
                val name = entry.name.substringAfterLast('/').substringAfterLast('\\')
                if (name.isBlank() || name == "." || name == "..") continue

                if (name == "library.json") {
                    meta = try { JSONObject(String(zip.readBytes(), Charsets.UTF_8)) } catch (e: Exception) { null }
                    continue
                }
                val ext = name.substringAfterLast('.', "").lowercase()
                val base = name.substringBeforeLast('.')
                val isAudio = ext in AUDIO_EXT
                if (!isAudio && ext !in SIDE_EXT) continue

                val target = File(dir, name)
                val write = when {
                    isAudio -> {
                        if (target.exists()) { skippedBases += base; false } else true
                    }
                    else -> base !in skippedBases && (base in importedBases || !target.exists())
                }
                if (!write) continue

                val tmp = File(dir, "$name.part")
                try {
                    tmp.outputStream().use { out -> zip.copyTo(out, 64 * 1024) }
                    if (target.exists()) target.delete()
                    if (!tmp.renameTo(target)) throw IllegalStateException(tr("Не удалось сохранить {0}", name))
                } finally {
                    if (tmp.exists()) tmp.delete()
                }
                if (isAudio) importedBases += base
            }
        }

        var groupsRestored = 0
        val tracks = meta?.optJSONArray("tracks")
        if (tracks != null) {
            for (i in 0 until tracks.length()) {
                val o = tracks.optJSONObject(i) ?: continue
                val fileName = o.optString("file").substringAfterLast('/')
                val base = fileName.substringBeforeLast('.')
                if (base.isBlank() || !File(dir, fileName).exists()) continue
                val url = o.optString("url")
                if (url.startsWith("http") && store.sourceUrl(base) == null) {
                    store.record(base, url, emptyList())
                }
                val gs = o.optJSONArray("playlists") ?: o.optJSONArray("groups")
                if (gs != null) {
                    for (k in 0 until gs.length()) {
                        val g = gs.optString(k).trim()
                        if (g.isNotEmpty()) {
                            store.addToGroup(g, listOf(base))
                            groupsRestored++
                        }
                    }
                }
            }
        }
        val state = meta?.optJSONObject("state")?.let { store.importState(it) }
        return Result(importedBases.size, skippedBases.size, groupsRestored, importedBases + skippedBases, state)
    }
}
