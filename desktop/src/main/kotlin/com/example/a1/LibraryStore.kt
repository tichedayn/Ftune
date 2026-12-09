package com.example.a1

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Хранит настройки и «паспорт» каждого скачанного трека:
 * имя файла (без расширения) -> ссылка-источник + ключи, под которыми трек
 * отображался в поиске/плейлисте. По этим ключам в списках ставится отметка «скачано».
 * Удаление трека из библиотеки автоматически снимает отметку.
 *
 * На Android это был SharedPreferences, здесь — один JSON-файл (AppPaths.storeFile).
 * Плейлисты («группы» в коде) хранятся массивом, чтобы сохранялся порядок.
 */
/** Одно прослушивание: имя файла трека (без расширения) и время в мс. */
data class HistoryEntry(val track: String, val at: Long)

/** Итог восстановления состояния из резервной копии / экспорта. */
data class StateResult(val settings: Boolean, val playlists: Int, val history: Int)

class LibraryStore(private val file: File) {
    private class Source(var url: String, var keys: List<String>)

    private val sources = LinkedHashMap<String, Source>()
    private val groups = LinkedHashMap<String, List<String>>()
    private var copyToMusicV = true
    private var repeatModeV = 1
    private var shuffleV = false
    private var volumeV = 100
    private var darkV: Boolean? = null
    private var trayV = true
    private var globalKeysV = false
    private var librarySortV = 0
    private var hotkeysV = JSONObject()
    private val history = ArrayList<HistoryEntry>()

    init {
        load()
    }

    var copyToMusic: Boolean
        get() = copyToMusicV
        set(value) { copyToMusicV = value; save() }

    /** 0 — выкл, 1 — весь список, 2 — один трек. По умолчанию плейлист играет по кругу. */
    var repeatMode: Int
        get() = repeatModeV
        set(value) { repeatModeV = value; save() }

    var volume: Int
        get() = volumeV
        set(value) { volumeV = value; save() }

    var shuffle: Boolean
        get() = shuffleV
        set(value) { shuffleV = value; save() }

    /** Крестик окна сворачивает приложение в трей, а не закрывает его. */
    var trayOnClose: Boolean
        get() = trayV
        set(value) { trayV = value; save() }

    /** Горячие клавиши целиком (сочетания в окне, «Везде» и медиаклавиши). По умолчанию выключены. */
    var globalHotkeys: Boolean
        get() = globalKeysV
        set(value) { globalKeysV = value; save() }

    /**
     * Свои сочетания клавиш: ключ вида «play_pause.win» / «play_pause.global».
     * null — не менялось (берётся значение по умолчанию), пустая строка — сочетание снято.
     */
    @Synchronized
    fun hotkeyRaw(key: String): String? = if (hotkeysV.has(key)) hotkeysV.optString(key) else null

    @Synchronized
    fun setHotkeyRaw(key: String, value: String) {
        hotkeysV.put(key, value)
        save()
    }

    @Synchronized
    fun clearHotkeys() {
        hotkeysV = JSONObject()
        save()
    }

    /** Порядок сортировки библиотеки (LibSort.id). */
    var librarySort: Int
        get() = librarySortV
        set(value) { librarySortV = value; save() }

    /** null — ещё не выбирали (берём тему системы). */
    var dark: Boolean?
        get() = darkV
        set(value) { darkV = value; save() }

    // ---------------- Файл ----------------

    @Synchronized
    private fun load() {
        try {
            if (!file.exists()) return
            val root = JSONObject(file.readText(Charsets.UTF_8))
            copyToMusicV = root.optBoolean("copy_to_music", true)
            repeatModeV = root.optInt("repeat_mode", 1)
            shuffleV = root.optBoolean("shuffle", false)
            trayV = root.optBoolean("tray_on_close", true)
            globalKeysV = root.optBoolean("hotkeys_on", false)
            volumeV = root.optInt("volume", 100).coerceIn(0, 100)
            darkV = if (root.has("dark")) root.optBoolean("dark") else null
            librarySortV = root.optInt("library_sort", 0)
            root.optJSONObject("hotkeys")?.let { hotkeysV = it }
            root.optJSONArray("history")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val t = o.optString("t")
                    val at = o.optLong("at")
                    if (t.isNotBlank() && at > 0) history += HistoryEntry(t, at)
                }
            }
            root.optJSONObject("sources")?.let { o ->
                for (name in o.keys()) {
                    val s = o.optJSONObject(name) ?: continue
                    val arr = s.optJSONArray("keys")
                    val keys = if (arr == null) emptyList() else (0 until arr.length()).map { arr.optString(it) }
                    sources[name] = Source(s.optString("url"), keys)
                }
            }
            root.optJSONArray("groups")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val g = arr.optJSONObject(i) ?: continue
                    val name = g.optString("name")
                    if (name.isBlank()) continue
                    groups[name] = readList(g.optJSONArray("tracks"))
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    @Synchronized
    private fun save() {
        try {
            val root = JSONObject()
            root.put("copy_to_music", copyToMusicV)
            root.put("repeat_mode", repeatModeV)
            root.put("shuffle", shuffleV)
            root.put("tray_on_close", trayV)
            root.put("hotkeys_on", globalKeysV)
            root.put("volume", volumeV)
            darkV?.let { root.put("dark", it) }
            root.put("library_sort", librarySortV)
            root.put("hotkeys", hotkeysV)
            val hist = JSONArray()
            for (e in history) hist.put(JSONObject().put("t", e.track).put("at", e.at))
            root.put("history", hist)
            val src = JSONObject()
            for ((name, s) in sources) src.put(name, JSONObject().put("url", s.url).put("keys", JSONArray(s.keys)))
            root.put("sources", src)
            val arr = JSONArray()
            for ((name, tracks) in groups) arr.put(JSONObject().put("name", name).put("tracks", JSONArray(tracks)))
            root.put("groups", arr)

            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            try {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (e: Exception) {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun readList(arr: JSONArray?): List<String> =
        if (arr == null) emptyList() else (0 until arr.length()).map { arr.optString(it) }

    // ---------------- Треки ----------------

    @Synchronized
    fun record(base: String, url: String, keys: Collection<String>) {
        sources[base] = Source(url, keys.distinct())
        save()
    }

    @Synchronized
    fun remove(base: String) {
        var changed = sources.remove(base) != null
        if (history.removeAll { it.track == base }) changed = true
        for (name in groups.keys.toList()) {
            val list = groups[name] ?: continue
            if (base in list) {
                groups[name] = list - base
                changed = true
            }
        }
        if (changed) save()
    }

    /**
     * Синхронизация с файлами: убирает «паспорта» и участие в плейлистах для треков,
     * файлов которых уже нет (удалили вручную, через проводник и т.п.).
     */
    @Synchronized
    fun prune(existing: Set<String>) {
        var changed = false
        for (name in sources.keys.toList()) {
            if (name !in existing) { sources.remove(name); changed = true }
        }
        for (name in groups.keys.toList()) {
            val list = groups[name] ?: continue
            val kept = list.filter { it in existing }
            if (kept.size != list.size) { groups[name] = kept; changed = true }
        }
        if (history.removeAll { it.track !in existing }) changed = true
        if (changed) save()
    }

    // ---------------- История прослушиваний ----------------

    @Synchronized
    fun history(): List<HistoryEntry> = ArrayList(history)

    /** Повтор того же трека в течение 10 секунд (например, перемотка в начало) не считается. */
    @Synchronized
    fun addHistory(base: String, at: Long = System.currentTimeMillis()) {
        val last = history.lastOrNull()
        if (last != null && last.track == base && at - last.at < 10_000) return
        history += HistoryEntry(base, at)
        while (history.size > MAX_HISTORY) history.removeAt(0)
        save()
    }

    @Synchronized
    fun clearHistory() {
        if (history.isEmpty()) return
        history.clear()
        save()
    }

    // ---------------- Переименование трека (редактирование) ----------------

    /** Переносит «паспорт», участие в плейлистах и историю на новое имя файла. */
    @Synchronized
    fun renameTrack(old: String, new: String) {
        if (old == new) return
        sources.remove(old)?.let { sources[new] = it }
        for (name in groups.keys.toList()) {
            val list = groups[name] ?: continue
            if (old in list) groups[name] = list.map { if (it == old) new else it }.distinct()
        }
        for (i in history.indices) if (history[i].track == old) history[i] = HistoryEntry(new, history[i].at)
        save()
    }

    // ---------------- Резервная копия: настройки + плейлисты + история ----------------

    /**
     * Всё, что приложение помнит помимо самих файлов. Повтор хранится словом (off/all/one),
     * потому что на Android числа для режимов повтора другие.
     */
    @Synchronized
    fun exportState(): JSONObject {
        val settings = JSONObject()
            .put("copy_to_music", copyToMusicV)
            .put("repeat", when (repeatModeV) { 1 -> "all"; 2 -> "one"; else -> "off" })
            .put("shuffle", shuffleV)
            .put("tray_on_close", trayV)
            .put("volume", volumeV)
            .put("library_sort", librarySortV)
        darkV?.let { settings.put("dark", it) }
        val pls = JSONArray()
        for ((name, tracks) in groups) pls.put(JSONObject().put("name", name).put("tracks", JSONArray(tracks)))
        val hist = JSONArray()
        for (e in history) hist.put(JSONObject().put("track", e.track).put("at", e.at))
        return JSONObject().put("settings", settings).put("playlists", pls).put("history", hist)
    }

    /** Настройки перезаписываются, плейлисты и история объединяются с уже имеющимися. */
    @Synchronized
    fun importState(st: JSONObject): StateResult {
        var settingsApplied = false
        st.optJSONObject("settings")?.let { s ->
            if (s.has("copy_to_music")) copyToMusicV = s.optBoolean("copy_to_music", copyToMusicV)
            if (s.has("shuffle")) shuffleV = s.optBoolean("shuffle", shuffleV)
            if (s.has("tray_on_close")) trayV = s.optBoolean("tray_on_close", trayV)
            if (s.has("volume")) volumeV = s.optInt("volume", volumeV).coerceIn(0, 100)
            if (s.has("library_sort")) librarySortV = s.optInt("library_sort", librarySortV)
            if (s.has("dark")) darkV = s.optBoolean("dark")
            when (s.optString("repeat")) {
                "off" -> repeatModeV = 0
                "all" -> repeatModeV = 1
                "one" -> repeatModeV = 2
            }
            settingsApplied = true
        }
        var newPlaylists = 0
        st.optJSONArray("playlists")?.let { arr ->
            for (i in 0 until arr.length()) {
                val g = arr.optJSONObject(i) ?: continue
                val name = g.optString("name").trim()
                if (name.isEmpty()) continue
                val before = groups[name]
                groups[name] = ((before ?: emptyList()) + readList(g.optJSONArray("tracks"))).distinct()
                if (before == null) newPlaylists++
            }
        }
        var newHistory = 0
        st.optJSONArray("history")?.let { arr ->
            val have = HashSet<Pair<String, Long>>()
            for (e in history) have += e.track to e.at
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val t = o.optString("track")
                val at = o.optLong("at")
                if (t.isBlank() || at <= 0) continue
                if (have.add(t to at)) {
                    history += HistoryEntry(t, at)
                    newHistory++
                }
            }
            history.sortBy { it.at }
            while (history.size > MAX_HISTORY) history.removeAt(0)
        }
        save()
        return StateResult(settingsApplied, newPlaylists, newHistory)
    }

    // ---------------- Плейлисты (в коде «группы»): имя группы -> имена файлов (без расширения) ----------------

    @Synchronized
    fun groups(): Map<String, List<String>> = LinkedHashMap(groups)

    @Synchronized
    fun addToGroup(name: String, bases: Collection<String>) {
        groups[name] = ((groups[name] ?: emptyList()) + bases).distinct()
        save()
    }

    @Synchronized
    fun removeFromGroup(name: String, bases: Collection<String>) {
        val list = groups[name] ?: return
        groups[name] = list - bases.toSet()
        save()
    }

    @Synchronized
    fun deleteGroup(name: String) {
        groups.remove(name)
        save()
    }

    /** Переименование; если группа с таким именем уже есть — треки объединяются. */
    @Synchronized
    fun renameGroup(old: String, new: String) {
        if (old == new) return
        val merged = ((groups[new] ?: emptyList()) + (groups[old] ?: emptyList())).distinct()
        groups.remove(old)
        groups[new] = merged
        save()
    }

    companion object {
        const val MAX_HISTORY = 1000
    }

    @Synchronized
    fun sourceUrl(base: String): String? =
        sources[base]?.url?.takeIf { it.isNotBlank() }

    @Synchronized
    fun downloadedKeys(): Set<String> {
        val out = HashSet<String>()
        for (s in sources.values) out += s.keys
        return out
    }

    /** Снимает отметки «скачано», сами файлы и ссылки-источники остаются. */
    @Synchronized
    fun clearMarks() {
        for (s in sources.values) s.keys = emptyList()
        save()
    }
}
