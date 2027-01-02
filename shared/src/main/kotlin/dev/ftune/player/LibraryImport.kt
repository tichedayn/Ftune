package dev.ftune.player

import java.io.File
import java.io.InputStream
import java.nio.charset.Charset
import java.util.zip.ZipFile
import org.json.JSONArray
import org.json.JSONObject

/**
 * Импорт ZIP, созданного экспортом библиотеки (аудио + обложки + авторы + library.json).
 *
 * Читает архивы всех версий формата:
 *  - library.json может лежать в любой папке архива и называться в любом регистре;
 *  - пути в нём могут быть с «/» и с «\», плейлисты — в "playlists" (новый вид) или "groups" (старый);
 *  - блока "state" (настройки, плейлисты, история) может не быть — тогда восстанавливаются только треки и ссылки;
 *  - порядок файлов в архиве не важен: обложки и авторы собираются отдельно и привязываются к трекам после аудио.
 *
 * Правила для файлов:
 *  - такой же трек (то же содержимое) под любым именем не копируется — все ссылки на него переводятся на уже имеющийся;
 *  - другой трек с занятым именем не теряется, а сохраняется как «имя (2)»;
 *  - символы, недопустимые в Windows ( \ / : * ? " < > | ), заменяются на «_», поэтому архив с Android открывается на ПК;
 *  - существующие файлы никогда не перезаписываются, а один сбойный файл не обрывает весь импорт.
 */
object LibraryImport {

    data class Result(
        /** Новые треки, скопированные в библиотеку. */
        val imported: Int,
        /** Треки из архива, которые уже были в библиотеке (по содержимому). */
        val skipped: Int,
        val groupsRestored: Int,
        /** Имена файлов в библиотеке, соответствующие трекам архива после дедупликации. */
        val bases: Set<String> = emptySet(),
        /** Что восстановлено из блока state (настройки, плейлисты, история); null — в архиве его не было. */
        val state: StateResult? = null,
        /** Сколько треков сохранено под другим именем (занятое имя или недопустимые символы). */
        val renamed: Int = 0,
        /** Сколько файлов не удалось сохранить; причины записаны в журнал. */
        val failed: Int = 0
    )

    private const val STAGE_DIR = ".ftune_import"
    private val LYRICS_EXT = setOf("lyr", "sync", "lrc")
    private val SIDE_EXT = setOf("jpg", "jpeg", "txt")
    private val ILLEGAL_CHARS = Regex("""[\\/:*?"<>|\u0000-\u001F]""")
    private val RESERVED_NAMES = Regex("""(?i)(con|prn|aux|nul|com[1-9]|lpt[1-9])(\..*)?""")

    /** Имена в архивах других программ бывают в кодировках Windows; наши архивы всегда в UTF-8. */
    private val ENTRY_CHARSETS: List<Charset> = listOfNotNull(
        Charsets.UTF_8,
        runCatching { Charset.forName("IBM866") }.getOrNull(),
        runCatching { Charset.forName("windows-1251") }.getOrNull()
    )

    private class BadEntryName(cause: Throwable) : Exception("Unreadable file name in ZIP", cause)

    private class Decision(val source: String, val base: String, val isNew: Boolean)

    private class Sidecar(val sourceBase: String, val ext: String, val file: File)

    fun importZip(input: InputStream, dir: File, store: LibraryStore, lyricsDir: File? = null): Result =
        input.use { run(it, ENTRY_CHARSETS.first(), dir, store, lyricsDir) }

    /**
     * То же, но при нечитаемых именах файлов архив открывается заново в другой кодировке.
     * Повторный проход безопасен: уже скопированные треки распознаются по содержимому.
     */
    fun importZip(open: () -> InputStream, dir: File, store: LibraryStore, lyricsDir: File? = null): Result {
        var last: BadEntryName? = null
        for (charset in ENTRY_CHARSETS) {
            try {
                return open().use { run(it, charset, dir, store, lyricsDir) }
            } catch (error: BadEntryName) {
                AppLog.error("ZIP entry names are not ${charset.name()}", error)
                last = error
            }
        }
        throw IllegalStateException(tr("Не удалось прочитать имена файлов в архиве"), last)
    }

    private fun run(input: InputStream, charset: Charset, dir: File, store: LibraryStore, lyricsDir: File?): Result {
        dir.mkdirs()
        val stage = File(dir, STAGE_DIR)
        stage.deleteRecursively()
        if (!stage.mkdirs() && !stage.isDirectory) throw IllegalStateException(tr("Не удалось сохранить {0}", STAGE_DIR))
        try {
            return importStaged(input, charset, dir, stage, store, lyricsDir)
        } finally {
            stage.deleteRecursively()
        }
    }

    private fun importStaged(input: InputStream, charset: Charset, dir: File, stage: File, store: LibraryStore, lyricsDir: File?): Result {
        val lyrics = ArrayList<Sidecar>()
        val audioByHash = existingAudioFilesByHash(dir, AUDIO_EXT)
            .mapValues { it.value.nameWithoutExtension }
            .toMutableMap()
        // имя в архиве -> куда трек попал в библиотеке
        val byBase = LinkedHashMap<String, Decision>()
        val byFile = HashMap<String, Decision>()
        val all = ArrayList<Decision>()
        val sidecars = ArrayList<Sidecar>()
        var meta: JSONObject? = null
        var failed = 0
        var lastError: Exception? = null
        var seq = 0

        // Читаем по оглавлению в конце файла (ZipFile), а не потоком: поток тихо обрывается на архивах
        // с нестандартным началом, а оглавление читает любые корректные ZIP (в т.ч. от 7-Zip, проводника, старых версий).
        val archiveFile = File(stage, "archive.zip")
        archiveFile.outputStream().use { out -> input.copyTo(out, 64 * 1024) }
        val zipFile = try {
            ZipFile(archiveFile, charset)
        } catch (error: IllegalArgumentException) {
            throw BadEntryName(error)
        } catch (error: java.util.zip.ZipException) {
            // Если архив открывается в «всеядной» кодировке ISO-8859-1, то это настоящий ZIP, а не читаются только имена
            // (старый архив Windows): пробуем следующую кодировку. Иначе файл не ZIP или повреждён.
            val isZip = try {
                ZipFile(archiveFile, Charsets.ISO_8859_1).close()
                true
            } catch (ignored: Exception) {
                false
            }
            if (isZip) throw BadEntryName(error)
            throw IllegalStateException(tr("Файл не является ZIP-архивом или повреждён"), error)
        }
        val seenExt = java.util.TreeSet<String>()
        var seenFiles = 0
        zipFile.use { zip ->
            val entries = try {
                zip.entries().toList()
            } catch (error: IllegalArgumentException) {
                throw BadEntryName(error)
            }
            for (entry in entries) {
                if (entry.isDirectory) continue
                // только имя файла: защита от «../» в путях архива
                val name = archiveFileName(entry.name)
                if (name.isBlank() || name == "." || name == "..") continue

                if (name.equals("library.json", ignoreCase = true)) {
                    if (meta == null) {
                        meta = try {
                            JSONObject(String(zip.getInputStream(entry).use { it.readBytes() }, Charsets.UTF_8).removePrefix("\uFEFF"))
                        } catch (error: Exception) {
                            AppLog.error("Invalid library.json in imported ZIP", error)
                            null
                        }
                    }
                    continue
                }
                val ext = name.substringAfterLast('.', "").lowercase()
                val sourceBase = name.substringBeforeLast('.')
                seenFiles++
                if (seenExt.size < 8) seenExt += ext.ifEmpty { "—" }
                val staged = File(stage, "${seq++}.part")
                try {
                    when {
                        ext in AUDIO_EXT -> {
                            staged.outputStream().use { out -> zip.getInputStream(entry).use { it.copyTo(out, 64 * 1024) } }
                            val hash = sha256(staged)
                            val existing = audioByHash[hash]
                            val decision = if (existing != null) {
                                Decision(sourceBase, existing, isNew = false)
                            } else {
                                val base = freeBase(dir, safeBase(sourceBase))
                                moveTo(staged, File(dir, "$base.$ext"))
                                audioByHash[hash] = base
                                Decision(sourceBase, base, isNew = true)
                            }
                            all += decision
                            byBase.putIfAbsent(sourceBase, decision)
                            byFile["$sourceBase.$ext".lowercase()] = decision
                        }
                        ext in LYRICS_EXT -> {
                            staged.outputStream().use { out -> zip.getInputStream(entry).use { it.copyTo(out, 64 * 1024) } }
                            lyrics += Sidecar(sourceBase, ext, staged)
                        }
                        ext in SIDE_EXT -> {
                            staged.outputStream().use { out -> zip.getInputStream(entry).use { it.copyTo(out, 64 * 1024) } }
                            sidecars += Sidecar(sourceBase, if (ext == "jpeg") "jpg" else ext, staged)
                        }
                    }
                } catch (error: Exception) {
                    failed++
                    lastError = error
                    AppLog.error("Failed to import $name from ZIP", error)
                    staged.delete()
                }
            }
        }

        val imported = all.count { it.isNew }
        val skipped = all.size - imported
        if (failed > 0 && all.isEmpty()) throw lastError ?: IllegalStateException("ZIP import failed")

        placeSidecars(dir, sidecars, byBase)

        val lowerBase = HashMap<String, Decision>().also { map ->
            for ((key, value) in byBase) map.putIfAbsent(key.lowercase(), value)
        }
        fun lookup(fileName: String, title: String): Decision? {
            val base = fileName.substringBeforeLast('.')
            return byFile[fileName.lowercase()]
                ?: byBase[base] ?: lowerBase[base.lowercase()]
                ?: byBase[title] ?: lowerBase[title.lowercase()]
        }

        var groupsRestored = 0
        val tracks = meta?.optJSONArray("tracks")
        if (tracks != null) {
            for (i in 0 until tracks.length()) {
                val o = tracks.optJSONObject(i) ?: continue
                val title = o.optString("title")
                val fileName = archiveFileName(o.optString("file"))
                val decision = lookup(fileName, title)
                val base = decision?.base ?: run {
                    // в архиве аудио нет (например, JSON без файлов) — подходит уже имеющийся трек с тем же именем
                    val candidate = safeBase(fileName.substringBeforeLast('.').ifBlank { title })
                    candidate.takeIf { c -> AUDIO_EXT.any { File(dir, "$c.$it").exists() } }
                } ?: continue
                val url = o.optString("url")
                if (url.startsWith("http") && store.sourceUrl(base) == null) {
                    store.record(base, url, emptyList())
                }
                if (decision != null) restoreArtist(dir, base, o.optString("artist"))
                o.optJSONObject("info")?.let { restoreInfo(dir, base, it) }
                if (o.optBoolean("pinned")) store.setPinned(listOf(base), true)
                // дату меняем только у добавленных этим импортом: уже имевшиеся треки не трогаем
                val added = o.optLong("added")
                if (decision?.isNew == true && added > 0) {
                    AUDIO_EXT.map { File(dir, "$base.$it") }.firstOrNull { it.isFile }?.setLastModified(added)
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

        // после авторов: ключ текста строится из автора и названия
        if (lyricsDir != null) for (sc in lyrics) {
            val base = byBase[sc.sourceBase]?.base ?: continue
            val artist = readArtist(dir, base)
            AppLog.logged("LibraryImport.lyrics") { placeLyrics(lyricsDir, artist, base, sc.ext, sc.file) }
        }

        val aliases = HashMap<String, String>()
        for ((key, value) in byBase) aliases[key] = value.base
        val state = meta?.optJSONObject("state")?.let {
            store.importState(remapState(LibraryState.normalize(it), aliases))
        }
        if (all.isEmpty() && groupsRestored == 0 && state == null) {
            throw IllegalStateException(
                tr("В архиве не найдено аудиофайлов (файлов внутри: {0}, форматы: {1})", seenFiles, seenExt.joinToString(", ").ifEmpty { "—" })
            )
        }
        return Result(
            imported = imported,
            skipped = skipped,
            groupsRestored = groupsRestored,
            bases = all.map { it.base }.toSet(),
            state = state,
            renamed = all.count { it.isNew && it.base != it.source },
            failed = failed
        )
    }

    /**
     * Обложки и авторы привязываются к треку уже после того, как известно его итоговое имя.
     * Новому треку они достаются всегда; у трека, который уже был, заполняются только отсутствующие.
     * Обложка или автор без аудио в библиотеке не нужны и отбрасываются.
     */
    private fun placeSidecars(dir: File, sidecars: List<Sidecar>, byBase: Map<String, Decision>) {
        val lower = HashMap<String, Decision>()
        for ((key, value) in byBase) lower.putIfAbsent(key.lowercase(), value)
        for (sc in sidecars) {
            val decision = byBase[sc.sourceBase] ?: lower[sc.sourceBase.lowercase()]
            val base = decision?.base ?: safeBase(sc.sourceBase)
            if (decision == null && AUDIO_EXT.none { File(dir, "$base.$it").exists() }) {
                sc.file.delete()
                continue
            }
            if (sc.ext == "txt") {
                restoreArtist(dir, base, sc.file.readText())
                sc.file.delete()
                continue
            }
            val target = coverFile(dir, base)
            if (decision?.isNew == true || !target.exists()) {
                try {
                    moveTo(sc.file, target)
                } catch (error: Exception) {
                    AppLog.error("Failed to place ${target.name} from ZIP", error)
                }
            } else {
                sc.file.delete()
            }
        }
    }

    private fun restoreArtist(dir: File, base: String, artist: String) {
        val text = artist.trim()
        if (text.isEmpty() || readArtist(dir, base).isNotEmpty()) return
        try {
            writeArtist(dir, base, text)
        } catch (error: Exception) {
            AppLog.error("Failed to restore artist for $base", error)
        }
    }

    /** Восстанавливает ссылки-источники в .info; уже заполненные поля не трогает. */
    private fun restoreInfo(dir: File, base: String, saved: JSONObject) {
        val target = infoFile(dir, base)
        try {
            val info = if (target.isFile) runCatching { JSONObject(target.readText()) }.getOrElse { JSONObject() }
                else JSONObject()
            for (key in saved.keys()) if (info.optString(key).isBlank()) info.put(key, saved.get(key))
            target.writeText(info.toString())
        } catch (error: Exception) {
            AppLog.error("Failed to restore source info for $base", error)
        }
    }

    private fun moveTo(from: File, to: File) {
        if (to.exists()) to.delete()
        if (from.renameTo(to)) return
        from.copyTo(to, overwrite = true)
        from.delete()
        if (!to.exists()) throw IllegalStateException(tr("Не удалось сохранить {0}", to.name))
    }

    /** Имя без недопустимых в Windows символов и зарезервированных имён устройств. */
    internal fun safeBase(raw: String): String {
        var s = raw.replace(ILLEGAL_CHARS, "_").trim().trimEnd('.', ' ')
        if (s.isEmpty()) s = "track"
        if (RESERVED_NAMES.matches(s)) s = "_$s"
        return s
    }

    /** Если имя занято другим треком — добавляет « (2)», « (3)» и так далее. */
    private fun freeBase(dir: File, wanted: String): String {
        fun taken(base: String) = AUDIO_EXT.any { File(dir, "$base.$it").exists() }
        if (!taken(wanted)) return wanted
        var n = 2
        while (taken("$wanted ($n)")) n++
        return "$wanted ($n)"
    }

    private fun archiveFileName(path: String): String =
        path.substringAfterLast('/').substringAfterLast('\\')

    private fun remapState(state: JSONObject, aliases: Map<String, String>): JSONObject {
        val copy = JSONObject(state.toString())
        copy.optJSONArray("playlists")?.let { playlists ->
            for (index in 0 until playlists.length()) {
                val playlist = playlists.optJSONObject(index) ?: continue
                playlist.optJSONArray("tracks")?.let { tracks ->
                    val remapped = JSONArray()
                    for (trackIndex in 0 until tracks.length()) {
                        val base = tracks.optString(trackIndex)
                        remapped.put(aliases[base] ?: base)
                    }
                    playlist.put("tracks", remapped)
                }
            }
        }
        copy.optJSONArray("history")?.let { history ->
            for (index in 0 until history.length()) {
                val entry = history.optJSONObject(index) ?: continue
                val base = entry.optString("track")
                aliases[base]?.let { entry.put("track", it) }
            }
        }
        return copy
    }
}

/** Итоговое сообщение об импорте ZIP — одно и то же на ПК и на Android. [target] — плейлист назначения или null (библиотека). */
fun LibraryImport.Result.summaryText(target: String?): String =
    tr("Импортировано треков: {0}", imported) +
            (if (skipped > 0) tr(", уже были: {0}", skipped) else "") +
            (if (groupsRestored > 0) tr(", плейлистов восстановлено: {0}", groupsRestored) else "") +
            (if (target != null) tr(". Добавлено в плейлист «{0}»", target) else tr(". Добавлено в библиотеку")) +
            (if (state?.settings == true) tr(". Настройки, плейлисты и история восстановлены") else "")
