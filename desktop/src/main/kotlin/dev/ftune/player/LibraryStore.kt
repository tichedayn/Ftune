package dev.ftune.player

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

/** Громкость при самом первом запуске (и после сброса настроек): 25%, чтобы не оглушить. */
const val DEFAULT_VOLUME = 25

/** Итог восстановления состояния из резервной копии / экспорта. */
data class StateResult(val settings: Boolean, val playlists: Int, val history: Int)

class LibraryStore(private val file: File) {
    private class Source(var url: String, var keys: List<String>)

    private val sources = LinkedHashMap<String, Source>()
    private val groups = LinkedHashMap<String, List<String>>()
    /** Свои обложки плейлистов: имя плейлиста -> имя файла в папке AppPaths.groupCoversDir. */
    private val groupCoverFiles = LinkedHashMap<String, String>()
    private var copyToMusicV = true
    private var repeatModeV = 1
    private var shuffleV = false
    private var volumeV = DEFAULT_VOLUME
    private var preMuteV = DEFAULT_VOLUME
    private var darkV: Boolean? = null
    private var themeV = "classic"
    private var dynamicV = false
    private var languageV = "system"
    private var customFrameV = false
    private var trayV = true
    private var globalKeysV = true
    private var pulseV = false
    private var pulseStrengthV = 1f
    private var coverBounceV = true
    private var pulseSensV = 1f
    private var normalizeV = false
    private var pulseVocalV = true
    private var cleanDelayV = 30
    private var cleanPulseV = true
    private var autoNamesV = true
    private var eqOnV = false
    private var eqGainsV = ""
    private var xfadeOnV = false
    private var xfadeSecV = AudioFx.DEFAULT_FADE_SEC
    private var librarySortV = 0
    private var searchHistoryV = ArrayList<String>()
    private val pinnedV = LinkedHashSet<String>()
    private var hotkeysV = JSONObject()
    private var lastTrackV: String? = null
    private var lastPosV = 0L
    private var lastSourceV: String? = null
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

    /** С какой громкости выключили звук — на неё и возвращаемся, даже после перезапуска. */
    var preMuteVolume: Int
        get() = preMuteV
        set(value) { preMuteV = value.coerceIn(1, 100); save() }

    var shuffle: Boolean
        get() = shuffleV
        set(value) { shuffleV = value; save() }

    /** Крестик окна сворачивает приложение в трей, а не закрывает его. */
    var trayOnClose: Boolean
        get() = trayV
        set(value) { trayV = value; save() }

    /** Пульс фона большого плеера под бас. */
    var pulseEnabled: Boolean
        get() = pulseV
        set(value) { pulseV = value; save() }
    var pulseStrength: Float
        get() = pulseStrengthV
        set(value) { pulseStrengthV = value.coerceIn(0.25f, 2f); save() }
    var pulseSensitivity: Float
        get() = pulseSensV
        set(value) { pulseSensV = value.coerceIn(0.5f, 2f); save() }
    val normalize: Boolean get() = normalizeV
    var autoNames: Boolean
        get() = autoNamesV
        set(value) { autoNamesV = value; save() }
    var pulseVocal: Boolean
        get() = pulseVocalV
        set(value) { pulseVocalV = value; save() }
    var cleanDelaySec: Int
        get() = cleanDelayV
        set(value) { cleanDelayV = value.coerceIn(5, 120); save() }
    var cleanPulse: Boolean
        get() = cleanPulseV
        set(value) { cleanPulseV = value; save() }
    var coverBounce: Boolean
        get() = coverBounceV
        set(value) { coverBounceV = value; save() }

    val eqEnabled: Boolean get() = eqOnV
    val eqGains: FloatArray get() = AudioFx.decode(eqGainsV)
    val crossfadeEnabled: Boolean get() = xfadeOnV
    val crossfadeSec: Int get() = xfadeSecV

    /** Эквалайзер и кроссфейд одним сохранением: ползунки пишутся только когда их отпустили. */
    fun saveAudioFx(eq: Boolean, gains: FloatArray, crossfade: Boolean, crossfadeSec: Int, normalizeOn: Boolean) {
        normalizeV = normalizeOn
        eqOnV = eq
        eqGainsV = AudioFx.encode(gains)
        xfadeOnV = crossfade
        xfadeSecV = crossfadeSec.coerceIn(AudioFx.MIN_FADE_SEC, AudioFx.MAX_FADE_SEC)
        save()
    }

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

    /** Трек (имя файла без расширения), который играл при закрытии, и позиция в нём, мс. */
    val lastTrack: String?
        @Synchronized get() = lastTrackV
    val lastPos: Long
        @Synchronized get() = lastPosV

    /** Откуда играли: имя плейлиста или null — вся библиотека. */
    var lastSource: String?
        @Synchronized get() = lastSourceV
        @Synchronized set(value) {
            if (value == lastSourceV) return
            lastSourceV = value
            save()
        }

    @Synchronized
    fun savePlayback(track: String, posMs: Long) {
        val pos = posMs.coerceAtLeast(0L)
        if (track == lastTrackV && pos == lastPosV) return
        lastTrackV = track
        lastPosV = pos
        save()
    }

    /** Порядок сортировки библиотеки (LibSort.id). */
    var librarySort: Int
        get() = librarySortV
        set(value) { librarySortV = value; save() }

    /** Закреплённые треки (имена файлов без расширения): в библиотеке они всегда сверху. */
    @Synchronized
    fun pinned(): Set<String> = LinkedHashSet(pinnedV)

    @Synchronized
    fun setPinned(bases: Collection<String>, pin: Boolean) {
        val changed = if (pin) pinnedV.addAll(bases) else pinnedV.removeAll(bases.toSet())
        if (changed) save()
    }

    /** Последние запросы поиска, свежие первыми (не больше [SearchHistory.MAX]). */
    fun searchHistory(): List<String> = searchHistoryV.toList()

    fun addSearchHistory(query: String) {
        val next = SearchHistory.add(searchHistoryV, query)
        if (next == searchHistoryV) return
        searchHistoryV = ArrayList(next)
        save()
    }

    fun clearSearchHistory() {
        if (searchHistoryV.isEmpty()) return
        searchHistoryV = ArrayList()
        save()
    }

    /** Экспериментально: своя прозрачная верхняя полоса вместо системного заголовка (Windows, нужен перезапуск). */
    var customFrame: Boolean
        get() = customFrameV
        set(value) { customFrameV = value; save() }

    /** Тема оформления (id из AppTheme); по умолчанию «classic» — прежнее оформление. */
    var theme: String
        get() = themeV
        set(value) { themeV = value; save() }

    /** Динамичные темы: палитры плавно сменяют друг друга. Отдельный переключатель, выбранная тема не теряется. */
    var language: String
        get() = languageV
        set(value) { languageV = value.takeIf { it in setOf("system", "ru", "en") } ?: "system"; save() }

    var dynamicThemes: Boolean
        get() = dynamicV
        set(value) { dynamicV = value; save() }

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
            globalKeysV = root.optBoolean("hotkeys_enabled", true)
            pulseV = root.optBoolean("pulse_enabled", false)
            pulseStrengthV = root.optDouble("pulse_strength", 1.0).toFloat().coerceIn(0.25f, 2f)
            coverBounceV = root.optBoolean("cover_bounce", true)
            pulseSensV = root.optDouble("pulse_sensitivity", 1.0).toFloat().coerceIn(0.5f, 2f)
            normalizeV = root.optBoolean("normalize", false)
            pulseVocalV = root.optBoolean("pulse_vocal", true)
            cleanDelayV = root.optInt("clean_delay", 30).coerceIn(5, 120)
            cleanPulseV = root.optBoolean("clean_pulse", true)
            autoNamesV = root.optBoolean("auto_names", true)
            eqOnV = root.optBoolean("eq_on", false)
            eqGainsV = root.optString("eq_gains", "")
            xfadeOnV = root.optBoolean("crossfade_on", false)
            xfadeSecV = root.optInt("crossfade_sec", AudioFx.DEFAULT_FADE_SEC).coerceIn(AudioFx.MIN_FADE_SEC, AudioFx.MAX_FADE_SEC)
            volumeV = root.optInt("volume", DEFAULT_VOLUME).coerceIn(0, 100)
            preMuteV = root.optInt("pre_mute_volume", DEFAULT_VOLUME).coerceIn(1, 100)
            darkV = if (root.has("dark")) root.optBoolean("dark") else null
            themeV = root.optString("theme", "classic").ifEmpty { "classic" }
            dynamicV = root.optBoolean("dynamic_themes", false)
            languageV = root.optString("language", "system").takeIf { it in setOf("system", "ru", "en") } ?: "system"
            if (themeV == "dynamic") { themeV = "classic"; dynamicV = true } // прежняя тема «Динамичная» стала переключателем
            customFrameV = root.optBoolean("custom_frame", false)
            librarySortV = root.optInt("library_sort", 0)
            root.optJSONArray("pinned")?.let { arr ->
                for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let { pinnedV += it }
            }
            root.optJSONArray("search_history")?.let { arr ->
                searchHistoryV = ArrayList((0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }.take(SearchHistory.MAX))
            }
            root.optJSONObject("hotkeys")?.let { hotkeysV = it }
            lastTrackV = root.optString("last_track", "").ifEmpty { null }
            lastPosV = root.optLong("last_pos", 0L).coerceAtLeast(0L)
            lastSourceV = root.optString("last_source", "").ifEmpty { null }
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
            root.optJSONObject("group_covers")?.let { o ->
                for (name in o.keys()) {
                    val f = o.optString(name)
                    if (f.isNotBlank() && name in groups) groupCoverFiles[name] = f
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
            root.put("hotkeys_enabled", globalKeysV)
            root.put("pulse_enabled", pulseV)
            root.put("pulse_strength", pulseStrengthV.toDouble())
            root.put("cover_bounce", coverBounceV)
            root.put("pulse_sensitivity", pulseSensV.toDouble())
            root.put("normalize", normalizeV)
            root.put("pulse_vocal", pulseVocalV)
            root.put("clean_delay", cleanDelayV)
            root.put("clean_pulse", cleanPulseV)
            root.put("auto_names", autoNamesV)
            root.put("eq_on", eqOnV)
            root.put("eq_gains", eqGainsV)
            root.put("crossfade_on", xfadeOnV)
            root.put("crossfade_sec", xfadeSecV)
            root.put("volume", volumeV)
            root.put("pre_mute_volume", preMuteV)
            darkV?.let { root.put("dark", it) }
            root.put("theme", themeV)
            root.put("dynamic_themes", dynamicV)
            root.put("language", languageV)
            root.put("custom_frame", customFrameV)
            root.put("library_sort", librarySortV)
            root.put("search_history", JSONArray(searchHistoryV))
            root.put("pinned", JSONArray(pinnedV.toList()))
            root.put("hotkeys", hotkeysV)
            lastTrackV?.let { root.put("last_track", it) }
            root.put("last_pos", lastPosV)
            lastSourceV?.let { root.put("last_source", it) }
            val hist = JSONArray()
            for (e in history) hist.put(JSONObject().put("t", e.track).put("at", e.at))
            root.put("history", hist)
            val src = JSONObject()
            for ((name, s) in sources) src.put(name, JSONObject().put("url", s.url).put("keys", JSONArray(s.keys)))
            root.put("sources", src)
            val arr = JSONArray()
            for ((name, tracks) in groups) arr.put(JSONObject().put("name", name).put("tracks", JSONArray(tracks)))
            root.put("groups", arr)
            val gc = JSONObject()
            for ((name, f) in groupCoverFiles) gc.put(name, f)
            root.put("group_covers", gc)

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

    /** Убирает сразу несколько треков: библиотека сохраняется один раз, а не по разу на каждый трек. */
    @Synchronized
    fun removeAll(bases: Collection<String>) {
        if (bases.isEmpty()) return
        val gone = bases.toSet()
        var changed = false
        for (b in gone) if (sources.remove(b) != null) changed = true
        if (history.removeAll { it.track in gone }) changed = true
        if (pinnedV.removeAll(gone)) changed = true
        for (name in groups.keys.toList()) {
            val list = groups[name] ?: continue
            val kept = list.filter { it !in gone }
            if (kept.size != list.size) {
                groups[name] = kept
                changed = true
            }
        }
        if (lastTrackV?.let { it in gone } == true) {
            lastTrackV = null
            lastPosV = 0L
            changed = true
        }
        if (changed) save()
    }

    @Synchronized
    fun remove(base: String) {
        var changed = sources.remove(base) != null
        if (history.removeAll { it.track == base }) changed = true
        if (pinnedV.remove(base)) changed = true
        for (name in groups.keys.toList()) {
            val list = groups[name] ?: continue
            if (base in list) {
                groups[name] = list - base
                changed = true
            }
        }
        if (lastTrackV == base) { lastTrackV = null; lastPosV = 0L; changed = true }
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
        if (lastTrackV == old) lastTrackV = new
        sources.remove(old)?.let { sources[new] = it }
        if (pinnedV.remove(old)) pinnedV.add(new)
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
            .put("language", languageV)
            .put("tray_on_close", trayV)
            .put("volume", volumeV)
            .put("theme", themeV)
            .put("dynamic_themes", dynamicV)
            .put("library_sort", librarySortV)
            .put("eq_on", eqOnV)
            .put("normalize", normalizeV)
            .put("auto_names", autoNamesV)
            .put("eq_gains", eqGainsV)
            .put("crossfade_on", xfadeOnV)
            .put("crossfade_sec", xfadeSecV)
        darkV?.let { settings.put("dark", it) }
        val pls = JSONArray()
        for ((name, tracks) in groups) {
            val o = JSONObject().put("name", name).put("tracks", JSONArray(tracks))
            groupCoverFiles[name]?.let { c ->
                try {
                    val f = File(AppPaths.groupCoversDir, c)
                    if (f.exists()) o.put("cover", java.util.Base64.getEncoder().encodeToString(f.readBytes()))
                } catch (loggedError: Exception) { AppLog.error("Caught exception in LibraryStore.exportState", loggedError) }
            }
            pls.put(o)
        }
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
            if (s.has("language")) languageV = s.optString("language", languageV)
                .takeIf { it in setOf("system", "ru", "en") } ?: languageV
            if (s.has("tray_on_close")) trayV = s.optBoolean("tray_on_close", trayV)
            if (s.has("volume")) volumeV = s.optInt("volume", volumeV).coerceIn(0, 100)
            if (s.has("library_sort")) librarySortV = s.optInt("library_sort", librarySortV)
            if (s.has("auto_names")) autoNamesV = s.optBoolean("auto_names", autoNamesV)
            if (s.has("normalize")) normalizeV = s.optBoolean("normalize", normalizeV)
            if (s.has("eq_on")) eqOnV = s.optBoolean("eq_on", eqOnV)
            if (s.has("eq_gains")) eqGainsV = s.optString("eq_gains", eqGainsV)
            if (s.has("crossfade_on")) xfadeOnV = s.optBoolean("crossfade_on", xfadeOnV)
            if (s.has("crossfade_sec")) xfadeSecV = s.optInt("crossfade_sec", xfadeSecV).coerceIn(AudioFx.MIN_FADE_SEC, AudioFx.MAX_FADE_SEC)
            if (s.has("dark")) darkV = s.optBoolean("dark")
            if (s.has("theme")) {
                val id = s.optString("theme")
                if (id == "dynamic") dynamicV = true else themeV = AppTheme.byId(id).id
            }
            if (s.has("dynamic_themes")) dynamicV = s.optBoolean("dynamic_themes", dynamicV)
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
                val b64 = g.optString("cover")
                if (b64.isNotEmpty() && !groupCoverFiles.containsKey(name)) {
                    try {
                        AppPaths.groupCoversDir.mkdirs()
                        val fresh = "cover_${System.nanoTime()}.jpg"
                        File(AppPaths.groupCoversDir, fresh).writeBytes(java.util.Base64.getDecoder().decode(b64))
                        groupCoverFiles[name] = fresh
                    } catch (loggedError: Exception) { AppLog.error("Caught exception in LibraryStore.importState", loggedError) }
                }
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
        groupCoverFiles.remove(name)?.let { File(AppPaths.groupCoversDir, it).delete() }
        save()
    }

    // ---------------- Свои обложки плейлистов ----------------

    /** Существующие свои обложки: имя плейлиста -> файл. Плейлисты без своей обложки в карту не попадают. */
    @Synchronized
    fun groupCovers(): Map<String, File> {
        val out = LinkedHashMap<String, File>()
        for ((name, f) in groupCoverFiles) {
            val file = File(AppPaths.groupCoversDir, f)
            if (name in groups && file.exists()) out[name] = file
        }
        return out
    }

    /** Ставит свою обложку плейлисту (любая поддерживаемая картинка сохраняется как JPEG). Бросает исключение при ошибке. */
    @Synchronized
    fun setGroupCover(name: String, src: File) {
        if (name !in groups) return
        AppPaths.groupCoversDir.mkdirs()
        // каждый раз новое имя файла: так обложка точно перерисуется (кэш картинок привязан к пути)
        val fresh = "cover_${System.currentTimeMillis()}.jpg"
        saveCoverAsJpeg(src, File(AppPaths.groupCoversDir, fresh))
        groupCoverFiles.put(name, fresh)?.let { File(AppPaths.groupCoversDir, it).delete() }
        save()
    }

    @Synchronized
    fun clearGroupCover(name: String) {
        groupCoverFiles.remove(name)?.let { File(AppPaths.groupCoversDir, it).delete() }
        save()
    }

    /** Переименование; если группа с таким именем уже есть — треки объединяются. */
    @Synchronized
    fun renameGroup(old: String, new: String) {
        if (old == new) return
        val merged = ((groups[new] ?: emptyList()) + (groups[old] ?: emptyList())).distinct()
        groups.remove(old)
        groups[new] = merged
        val movedCover = groupCoverFiles.remove(old)
        if (movedCover != null) {
            if (groupCoverFiles.containsKey(new)) {
                File(AppPaths.groupCoversDir, movedCover).delete()
            } else {
                groupCoverFiles[new] = movedCover
            }
        }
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
        out += infoSources(AppPaths.libraryDir, sources.keys)
        return SourceKeys(out)
    }

    /** Полный сброс: настройки, плейлисты, история, отметки, запомненный трек. Файлы треков не трогает. */
    @Synchronized
    fun resetAll() {
        sources.clear()
        groups.clear()
        for (f in groupCoverFiles.values) File(AppPaths.groupCoversDir, f).delete()
        groupCoverFiles.clear()
        history.clear()
        copyToMusicV = true
        repeatModeV = 1
        shuffleV = false
        volumeV = DEFAULT_VOLUME
        preMuteV = DEFAULT_VOLUME
        darkV = null
        themeV = "classic"
        dynamicV = false
        customFrameV = false
        trayV = true
        globalKeysV = true
        pulseV = false
        pulseStrengthV = 1f
        coverBounceV = true
        pulseSensV = 1f
        normalizeV = false
        pulseVocalV = true
        cleanDelayV = 30
        cleanPulseV = true
        autoNamesV = true
        eqOnV = false
        eqGainsV = ""
        xfadeOnV = false
        xfadeSecV = AudioFx.DEFAULT_FADE_SEC
        librarySortV = 0
        hotkeysV = JSONObject()
        lastTrackV = null
        lastPosV = 0L
        lastSourceV = null
        save()
    }

    /** Снимает отметки «скачано», сами файлы и ссылки-источники остаются. */
    @Synchronized
    fun clearMarks() {
        for (s in sources.values) s.keys = emptyList()
        save()
    }
}
