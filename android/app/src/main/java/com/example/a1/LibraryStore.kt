package com.example.a1

import android.content.Context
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
    private val prefs = ctx.applicationContext.getSharedPreferences("library_store", Context.MODE_PRIVATE)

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

    /** Порядок сортировки библиотеки (LibSort.id). */
    var librarySort: Int
        get() = prefs.getInt("library_sort", 0)
        set(value) { prefs.edit().putInt("library_sort", value).apply() }

    /** null — ещё не выбирали (берём тему системы). */
    var dark: Boolean?
        get() = if (prefs.contains("dark")) prefs.getBoolean("dark", false) else null
        set(value) {
            val e = prefs.edit()
            if (value == null) e.remove("dark") else e.putBoolean("dark", value)
            e.apply()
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

    @Synchronized
    fun remove(base: String) {
        val o = load()
        if (o.has(base)) {
            o.remove(base)
            save(o)
        }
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
        } catch (_: Exception) {
        }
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
        dark?.let { settings.put("dark", it) }
        val pls = JSONArray()
        for ((name, tracks) in groups()) pls.put(JSONObject().put("name", name).put("tracks", JSONArray(tracks)))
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
        return out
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
