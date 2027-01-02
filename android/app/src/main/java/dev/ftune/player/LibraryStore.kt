package dev.ftune.player

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** Одно прослушивание: имя файла трека (без расширения) и время в мс. */
data class HistoryEntry(val track: String, val at: Long)

/** Итог восстановления состояния из резервной копии / экспорта. */
data class StateResult(val settings: Boolean, val playlists: Int, val history: Int)

/**
 * Хранит настройки и «паспорт» каждого скачанного трека:
 * имя файла (без расширения) -> ссылка-источник + ключи, под которыми трек
 * отображался в поиске/плейлисте. По этим ключам в списках ставится отметка «скачано».
 * Удаление трека из библиотеки автоматически снимает отметку.
 */
class LibraryStore(ctx: Context) {
    private val musicDir = ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC)
    private val prefs = ctx.applicationContext.getSharedPreferences("library_store", Context.MODE_PRIVATE)
    private val coversDir = File(ctx.applicationContext.filesDir, "playlist_covers")

    /** Язык интерфейса: system, ru или en (как на ПК). */
    var language: String
        get() = prefs.getString("language", "system")?.takeIf { it in setOf("system", "ru", "en") } ?: "system"
        set(value) { prefs.edit().putString("language", value.takeIf { it in setOf("system", "ru", "en") } ?: "system").apply() }

    var copyToMusic: Boolean
        get() = prefs.getBoolean("copy_to_music", true)
        set(value) { prefs.edit().putBoolean("copy_to_music", value).apply() }

    /** 0 — выкл, 1 — весь список, 2 — один трек. По умолчанию плейлист играет по кругу. */
    var repeatMode: Int
        get() = prefs.getInt("repeat_mode", 1)
        set(value) { prefs.edit().putInt("repeat_mode", value).apply() }

    var shuffle: Boolean
        get() = prefs.getBoolean("shuffle", false)
        set(value) { prefs.edit().putBoolean("shuffle", value).apply() }

    var eqEnabled: Boolean
        get() = prefs.getBoolean("eq_on", false)
        set(value) { prefs.edit().putBoolean("eq_on", value).apply() }

    /** Усиление 10 полос через запятую, дБ (см. AudioFx.encode). */
    var eqGainsRaw: String
        get() = prefs.getString("eq_gains", "") ?: ""
        set(value) { prefs.edit().putString("eq_gains", value).apply() }

    val eqGains: FloatArray get() = AudioFx.decode(eqGainsRaw)

    var autoNames: Boolean
        get() = prefs.getBoolean("auto_names", true)
        set(value) { prefs.edit().putBoolean("auto_names", value).apply() }

    var pulseEnabled: Boolean
        get() = prefs.getBoolean("pulse_enabled", false)
        set(value) { prefs.edit().putBoolean("pulse_enabled", value).apply() }
    var pulseStrength: Float
        get() = prefs.getFloat("pulse_strength", 1f)
        set(value) { prefs.edit().putFloat("pulse_strength", value).apply() }
    var pulseSensitivity: Float
        get() = prefs.getFloat("pulse_sensitivity", 1f)
        set(value) { prefs.edit().putFloat("pulse_sensitivity", value).apply() }
    var pulseVocal: Boolean
        get() = prefs.getBoolean("pulse_vocal", true)
        set(value) { prefs.edit().putBoolean("pulse_vocal", value).apply() }
    var cleanDelaySec: Int
        get() = prefs.getInt("clean_delay", 30)
        set(value) { prefs.edit().putInt("clean_delay", value).apply() }
    var cleanPulse: Boolean
        get() = prefs.getBoolean("clean_pulse", true)
        set(value) { prefs.edit().putBoolean("clean_pulse", value).apply() }
    var coverBounce: Boolean
        get() = prefs.getBoolean("cover_bounce", true)
        set(value) { prefs.edit().putBoolean("cover_bounce", value).apply() }
    var normalize: Boolean
        get() = prefs.getBoolean("normalize", false)
        set(value) { prefs.edit().putBoolean("normalize", value).apply() }

    var crossfadeEnabled: Boolean
        get() = prefs.getBoolean("crossfade_on", false)
        set(value) { prefs.edit().putBoolean("crossfade_on", value).apply() }

    var crossfadeSec: Int
        get() = prefs.getInt("crossfade_sec", AudioFx.DEFAULT_FADE_SEC).coerceIn(AudioFx.MIN_FADE_SEC, AudioFx.MAX_FADE_SEC)
        set(value) { prefs.edit().putInt("crossfade_sec", value.coerceIn(AudioFx.MIN_FADE_SEC, AudioFx.MAX_FADE_SEC)).apply() }

    /** Порядок сортировки библиотеки (LibSort.id). */
    var librarySort: Int
        get() = prefs.getInt("library_sort", 0)
        set(value) { prefs.edit().putInt("library_sort", value).apply() }

    /** Закреплённые треки (имена файлов без расширения): в библиотеке они всегда сверху. */
    @Synchronized
    fun pinned(): Set<String> = runCatching {
        val arr = JSONArray(prefs.getString("pinned", "[]"))
        (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }.toCollection(LinkedHashSet())
    }.getOrDefault(linkedSetOf())

    @Synchronized
    fun setPinned(bases: Collection<String>, pin: Boolean) {
        val cur = pinned()
        val next = if (pin) cur + bases else cur - bases.toSet()
        if (next != cur) prefs.edit().putString("pinned", JSONArray(next.toList()).toString()).apply()
    }

    /** Последние запросы поиска, свежие первыми (не больше [SearchHistory.MAX]). */
    fun searchHistory(): List<String> = runCatching {
        val arr = org.json.JSONArray(prefs.getString("search_history", "[]"))
        (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }.take(SearchHistory.MAX)
    }.getOrDefault(emptyList())

    fun addSearchHistory(query: String) {
        val cur = searchHistory()
        val next = SearchHistory.add(cur, query)
        if (next != cur) prefs.edit().putString("search_history", org.json.JSONArray(next).toString()).apply()
    }

    fun clearSearchHistory() {
        prefs.edit().remove("search_history").apply()
    }

    /** null — ещё не выбирали (берём тему системы). */
    var dark: Boolean?
        get() = if (prefs.contains("dark")) prefs.getBoolean("dark", false) else null
        set(value) {
            val e = prefs.edit()
            if (value == null) e.remove("dark") else e.putBoolean("dark", value)
            e.apply()
        }

    /** Тема оформления (id из AppTheme); по умолчанию «classic». */
    /** Динамичные темы: отдельный переключатель, как на ПК. Старый выбор «dynamic» тоже включает его. */
    var dynamicThemes: Boolean
        get() = prefs.getBoolean("dynamic_themes", prefs.getString("theme", "") == "dynamic")
        set(value) { prefs.edit().putBoolean("dynamic_themes", value).apply() }

    var theme: String
        get() = prefs.getString("theme", "classic")?.ifEmpty { "classic" } ?: "classic"
        set(value) { prefs.edit().putString("theme", value).apply() }

    // ---------------- Запомненный трек: где остановились в прошлый раз ----------------

    /** Трек (имя файла без расширения), который играл последним, и позиция в нём, мс. */
    val lastTrack: String?
        get() = prefs.getString("last_track", null)?.ifEmpty { null }
    val lastPos: Long
        get() = prefs.getLong("last_pos", 0L).coerceAtLeast(0L)

    /** Откуда играли: имя плейлиста или null — вся библиотека. */
    var lastSource: String?
        get() = prefs.getString("last_source", null)?.ifEmpty { null }
        set(value) {
            if (value == lastSource) return
            val e = prefs.edit()
            if (value == null) e.remove("last_source") else e.putString("last_source", value)
            e.apply()
        }

    fun savePlayback(track: String, posMs: Long) {
        val pos = posMs.coerceAtLeast(0L)
        if (track == lastTrack && pos == lastPos) return
        prefs.edit().putString("last_track", track).putLong("last_pos", pos).apply()
    }

    private fun load(): JSONObject =
        try { JSONObject(prefs.getString("sources", "{}") ?: "{}") } catch (e: Exception) { JSONObject() }

    private fun save(o: JSONObject) {
        prefs.edit().putString("sources", o.toString()).apply()
    }

    @Synchronized
    fun record(base: String, url: String, keys: Collection<String>) {
        val o = load()
        o.put(base, JSONObject().put("url", url).put("keys", JSONArray(keys.distinct())))
        save(o)
    }

    /** Убирает сразу несколько треков: JSON читается и пишется один раз, а не по разу на каждый трек. */
    @Synchronized
    fun removeAll(bases: Collection<String>) {
        if (bases.isEmpty()) return
        val gone = bases.toSet()
        val o = load()
        var changed = false
        for (b in gone) if (o.has(b)) { o.remove(b); changed = true }
        if (changed) save(o)
        val pinNow = pinned()
        if (pinNow.any { it in gone }) setPinned(pinNow.filter { it in gone }, false)
        val g = loadGroups()
        var gChanged = false
        for (name in g.keys().asSequence().toList()) {
            val list = readList(g, name)
            val kept = list.filter { it !in gone }
            if (kept.size != list.size) { g.put(name, JSONArray(kept)); gChanged = true }
        }
        if (gChanged) saveGroups(g)
        val h = loadHistory()
        if (h.removeAll { it.track in gone }) saveHistory(h)
    }

    @Synchronized
    fun remove(base: String) {
        val o = load()
        if (o.has(base)) {
            o.remove(base)
            save(o)
        }
        if (base in pinned()) setPinned(listOf(base), false)
        val g = loadGroups()
        var changed = false
        for (name in g.keys().asSequence().toList()) {
            val list = readList(g, name)
            if (base in list) {
                g.put(name, JSONArray(list - base))
                changed = true
            }
        }
        if (changed) saveGroups(g)
        val h = loadHistory()
        if (h.removeAll { it.track == base }) saveHistory(h)
    }

    /**
     * Синхронизация с файлами: убирает «паспорта» и участие в плейлистах для треков,
     * файлов которых уже нет (удалили вручную, через менеджер файлов и т.п.).
     */
    @Synchronized
    fun prune(existing: Set<String>) {
        val o = load()
        var changed = false
        for (name in o.keys().asSequence().toList()) {
            if (name !in existing) { o.remove(name); changed = true }
        }
        if (changed) save(o)
        val g = loadGroups()
        var gChanged = false
        for (name in g.keys().asSequence().toList()) {
            val list = readList(g, name)
            val kept = list.filter { it in existing }
            if (kept.size != list.size) { g.put(name, JSONArray(kept)); gChanged = true }
        }
        if (gChanged) saveGroups(g)
        val h = loadHistory()
        if (h.removeAll { it.track !in existing }) saveHistory(h)
    }

    // ---------------- История прослушиваний ----------------

    private fun loadHistory(): ArrayList<HistoryEntry> {
        val out = ArrayList<HistoryEntry>()
        try {
            val arr = JSONArray(prefs.getString("history", "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val t = o.optString("t")
                val at = o.optLong("at")
                if (t.isNotBlank() && at > 0) out += HistoryEntry(t, at)
            }
        } catch (loggedError: Exception) { AppLog.error("Caught exception in LibraryStore.loadHistory", loggedError) }
        return out
    }

    private fun saveHistory(list: List<HistoryEntry>) {
        val arr = JSONArray()
        for (e in list) arr.put(JSONObject().put("t", e.track).put("at", e.at))
        prefs.edit().putString("history", arr.toString()).apply()
    }

    @Synchronized
    fun history(): List<HistoryEntry> = loadHistory()

    /** Повтор того же трека в течение 10 секунд (например, перемотка в начало) не считается. */
    @Synchronized
    fun addHistory(base: String, at: Long = System.currentTimeMillis()) {
        val h = loadHistory()
        val last = h.lastOrNull()
        if (last != null && last.track == base && at - last.at < 10_000) return
        h += HistoryEntry(base, at)
        while (h.size > MAX_HISTORY) h.removeAt(0)
        saveHistory(h)
    }

    @Synchronized
    fun clearHistory() {
        prefs.edit().remove("history").apply()
    }

    // ---------------- Переименование трека (редактирование) ----------------

    /** Переносит «паспорт», участие в плейлистах и историю на новое имя файла. */
    @Synchronized
    fun renameTrack(old: String, new: String) {
        if (old == new) return
        if (old in pinned()) { setPinned(listOf(old), false); setPinned(listOf(new), true) }
        val o = load()
        val src = o.optJSONObject(old)
        if (src != null) {
            o.remove(old)
            o.put(new, src)
            save(o)
        }
        val g = loadGroups()
        var changed = false
        for (name in g.keys().asSequence().toList()) {
            val list = readList(g, name)
            if (old in list) {
                g.put(name, JSONArray(list.map { if (it == old) new else it }.distinct()))
                changed = true
            }
        }
        if (changed) saveGroups(g)
        val h = loadHistory()
        var hChanged = false
        for (i in h.indices) if (h[i].track == old) { h[i] = HistoryEntry(new, h[i].at); hChanged = true }
        if (hChanged) saveHistory(h)
    }

    // ---------------- Резервная копия: настройки + плейлисты + история ----------------

    /**
     * Всё, что приложение помнит помимо самих файлов. Формат общий с ПК-версией:
     * повтор хранится словом (off/all/one).
     */
    @Synchronized
    fun exportState(): JSONObject {
        val settings = JSONObject()
            .put("copy_to_music", copyToMusic)
            .put("repeat", when (repeatMode) { 1 -> "all"; 2 -> "one"; else -> "off" })
            .put("shuffle", shuffle)
            .put("library_sort", librarySort)
            .put("language", language)
            .put("theme", theme)
            .put("dynamic_themes", dynamicThemes)
            .put("eq_on", eqEnabled)
            .put("normalize", normalize)
            .put("auto_names", autoNames)
            .put("eq_gains", eqGainsRaw)
            .put("crossfade_on", crossfadeEnabled)
            .put("crossfade_sec", crossfadeSec)
        dark?.let { settings.put("dark", it) }
        val pls = JSONArray()
        val covers = loadCovers()
        for ((name, tracks) in groups()) {
            val o = JSONObject().put("name", name).put("tracks", JSONArray(tracks))
            covers.optString(name).takeIf { it.isNotEmpty() }?.let { c ->
                try {
                    val f = File(coversDir, c)
                    if (f.exists()) o.put("cover", android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP))
                } catch (loggedError: Exception) { AppLog.error("Caught exception in LibraryStore.exportState", loggedError) }
            }
            pls.put(o)
        }
        val hist = JSONArray()
        for (e in loadHistory()) hist.put(JSONObject().put("track", e.track).put("at", e.at))
        return JSONObject().put("settings", settings).put("playlists", pls).put("history", hist)
    }

    /** Настройки перезаписываются, плейлисты и история объединяются с уже имеющимися. */
    @Synchronized
    fun importState(st: JSONObject): StateResult {
        var settingsApplied = false
        st.optJSONObject("settings")?.let { s ->
            if (s.has("copy_to_music")) copyToMusic = s.optBoolean("copy_to_music", copyToMusic)
            if (s.has("shuffle")) shuffle = s.optBoolean("shuffle", shuffle)
            if (s.has("library_sort")) librarySort = s.optInt("library_sort", librarySort)
            if (s.has("dark")) dark = s.optBoolean("dark")
            if (s.has("theme")) {
                val id = s.optString("theme")
                if (id == "dynamic") dynamicThemes = true else theme = AppTheme.byId(id).id
            }
            if (s.has("dynamic_themes")) dynamicThemes = s.optBoolean("dynamic_themes", dynamicThemes)
            if (s.has("language")) language = s.optString("language", language)
            if (s.has("auto_names")) autoNames = s.optBoolean("auto_names", autoNames)
            if (s.has("normalize")) normalize = s.optBoolean("normalize", normalize)
            if (s.has("eq_on")) eqEnabled = s.optBoolean("eq_on", eqEnabled)
            if (s.has("eq_gains")) eqGainsRaw = s.optString("eq_gains", eqGainsRaw)
            if (s.has("crossfade_on")) crossfadeEnabled = s.optBoolean("crossfade_on", crossfadeEnabled)
            if (s.has("crossfade_sec")) crossfadeSec = s.optInt("crossfade_sec", crossfadeSec)
            when (s.optString("repeat")) {
                "off" -> repeatMode = 0
                "all" -> repeatMode = 1
                "one" -> repeatMode = 2
            }
            settingsApplied = true
        }
        var newPlaylists = 0
        st.optJSONArray("playlists")?.let { arr ->
            val g = loadGroups()
            for (i in 0 until arr.length()) {
                val pl = arr.optJSONObject(i) ?: continue
                val name = pl.optString("name").trim()
                if (name.isEmpty()) continue
                val tr = pl.optJSONArray("tracks")
                val incoming = if (tr == null) emptyList() else (0 until tr.length()).map { tr.optString(it) }
                val existed = g.has(name)
                g.put(name, JSONArray((readList(g, name) + incoming).distinct()))
                if (!existed) newPlaylists++
                val b64 = pl.optString("cover")
                if (b64.isNotEmpty()) {
                    val covers = loadCovers()
                    if (!covers.has(name)) {
                        try {
                            coversDir.mkdirs()
                            val fresh = "cover_${System.nanoTime()}.jpg"
                            File(coversDir, fresh).writeBytes(android.util.Base64.decode(b64, android.util.Base64.DEFAULT))
                            covers.put(name, fresh)
                            saveCovers(covers)
                        } catch (loggedError: Exception) { AppLog.error("Caught exception in LibraryStore.importState", loggedError) }
                    }
                }
            }
            saveGroups(g)
        }
        var newHistory = 0
        st.optJSONArray("history")?.let { arr ->
            val h = loadHistory()
            val have = HashSet<Pair<String, Long>>()
            for (e in h) have += e.track to e.at
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val t = o.optString("track")
                val at = o.optLong("at")
                if (t.isBlank() || at <= 0) continue
                if (have.add(t to at)) {
                    h += HistoryEntry(t, at)
                    newHistory++
                }
            }
            h.sortBy { it.at }
            while (h.size > MAX_HISTORY) h.removeAt(0)
            saveHistory(h)
        }
        return StateResult(settingsApplied, newPlaylists, newHistory)
    }

    companion object {
        const val MAX_HISTORY = 1000
    }

    // ---------------- Плейлисты (в коде «группы»): имя группы -> имена файлов (без расширения) ----------------
    private fun loadGroups(): JSONObject =
        try { JSONObject(prefs.getString("groups", "{}") ?: "{}") } catch (e: Exception) { JSONObject() }

    private fun saveGroups(o: JSONObject) {
        prefs.edit().putString("groups", o.toString()).apply()
    }

    private fun readList(o: JSONObject, name: String): List<String> {
        val arr = o.optJSONArray(name) ?: return emptyList()
        return (0 until arr.length()).map { arr.optString(it) }
    }

    @Synchronized
    fun groups(): Map<String, List<String>> {
        val g = loadGroups()
        val out = LinkedHashMap<String, List<String>>()
        for (name in g.keys()) out[name] = readList(g, name)
        return out
    }

    @Synchronized
    fun addToGroup(name: String, bases: Collection<String>) {
        val g = loadGroups()
        g.put(name, JSONArray((readList(g, name) + bases).distinct()))
        saveGroups(g)
    }

    @Synchronized
    fun removeFromGroup(name: String, bases: Collection<String>) {
        val g = loadGroups()
        if (g.has(name)) {
            g.put(name, JSONArray(readList(g, name) - bases.toSet()))
            saveGroups(g)
        }
    }

    @Synchronized
    fun deleteGroup(name: String) {
        val g = loadGroups()
        g.remove(name)
        saveGroups(g)
        clearGroupCover(name)
    }

    /** Переименование; если группа с таким именем уже есть — треки объединяются. */
    @Synchronized
    fun renameGroup(old: String, new: String) {
        if (old == new) return
        val g = loadGroups()
        val merged = (readList(g, new) + readList(g, old)).distinct()
        g.remove(old)
        g.put(new, JSONArray(merged))
        saveGroups(g)
        val covers = loadCovers()
        val moved = covers.optString(old)
        if (moved.isNotEmpty()) {
            covers.remove(old)
            if (covers.has(new)) File(coversDir, moved).delete() else covers.put(new, moved)
            saveCovers(covers)
        }
    }

    // ---------------- Свои обложки плейлистов (только у плейлистов) ----------------

    private fun loadCovers(): JSONObject =
        try { JSONObject(prefs.getString("group_covers", "{}") ?: "{}") } catch (e: Exception) { JSONObject() }

    private fun saveCovers(o: JSONObject) {
        prefs.edit().putString("group_covers", o.toString()).apply()
    }

    /** Существующие свои обложки: имя плейлиста -> файл. */
    @Synchronized
    fun groupCovers(): Map<String, File> {
        val c = loadCovers()
        val groups = loadGroups()
        val out = LinkedHashMap<String, File>()
        for (name in c.keys()) {
            val f = File(coversDir, c.optString(name))
            if (groups.has(name) && f.exists()) out[name] = f
        }
        return out
    }

    /** Ставит свою обложку плейлисту (картинка сохраняется как JPEG). Бросает исключение при ошибке. */
    @Synchronized
    fun setGroupCover(name: String, src: File) {
        coversDir.mkdirs()
        // каждый раз новое имя файла, чтобы кэш картинок не показал старую обложку
        val fresh = "cover_${System.currentTimeMillis()}.jpg"
        saveCoverAsJpeg(src, File(coversDir, fresh))
        val c = loadCovers()
        val old = c.optString(name)
        c.put(name, fresh)
        saveCovers(c)
        if (old.isNotEmpty()) File(coversDir, old).delete()
    }

    @Synchronized
    fun clearGroupCover(name: String) {
        val c = loadCovers()
        val old = c.optString(name)
        if (c.has(name)) {
            c.remove(name)
            saveCovers(c)
        }
        if (old.isNotEmpty()) File(coversDir, old).delete()
    }

    @Synchronized
    fun sourceUrl(base: String): String? =
        load().optJSONObject(base)?.optString("url")?.takeIf { it.isNotBlank() }

    @Synchronized
    fun downloadedKeys(): Set<String> {
        val o = load()
        val out = HashSet<String>()
        for (name in o.keys()) {
            val arr = o.optJSONObject(name)?.optJSONArray("keys") ?: continue
            for (i in 0 until arr.length()) out += arr.optString(i)
        }
        musicDir?.let { out += infoSources(it, o.keys().asSequence().toSet()) }
        return SourceKeys(out)
    }

    /** Полный сброс: настройки, плейлисты, история, отметки, запомненный трек. Файлы треков не трогает. */
    @Synchronized
    fun resetAll() {
        for (f in coversDir.listFiles() ?: emptyArray()) f.delete()
        prefs.edit().clear().apply()
    }

    /** Снимает отметки «скачано», сами файлы и ссылки-источники остаются. */
    @Synchronized
    fun clearMarks() {
        val o = load()
        for (name in o.keys().asSequence().toList()) {
            o.optJSONObject(name)?.put("keys", JSONArray())
        }
        save(o)
    }
}
