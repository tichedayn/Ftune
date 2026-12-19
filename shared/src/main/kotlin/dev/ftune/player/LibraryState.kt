package dev.ftune.player

import org.json.JSONArray
import org.json.JSONObject

/**
 * Приводит блок "state" из library.json к одному виду перед передачей в LibraryStore.importState.
 *
 * Архивы пишут разные версии приложения на ПК и на Android, поэтому одно и то же значение может прийти
 * по-разному: повтор — словом или числом, флаг — булевым значением, строкой или 0/1, время — в секундах
 * или миллисекундах. Нормализация делается один раз здесь, а не отдельно в двух LibraryStore:
 * так старые архивы открываются новой версией, а новые — старыми (лишние ключи старые версии просто игнорируют).
 *
 * Неизвестные ключи не удаляются. Неверные по типу или диапазону значения отбрасываются — тогда у приложения
 * остаётся текущая настройка.
 */
object LibraryState {

    private val LANGUAGES = setOf("system", "ru", "en")
    private val BOOLEAN_KEYS = listOf("copy_to_music", "shuffle", "tray_on_close", "eq_on", "crossfade_on", "dark", "dynamic_themes")

    /** Время до этой отметки считается секундами (в миллисекундах оно давно больше). */
    private const val SECONDS_LIMIT = 100_000_000_000L

    fun normalize(raw: JSONObject): JSONObject {
        val out = JSONObject(raw.toString())
        out.optJSONObject("settings")?.let { out.put("settings", normalizeSettings(it)) }
        out.optJSONArray("playlists")?.let { out.put("playlists", normalizePlaylists(it)) }
        out.optJSONArray("history")?.let { out.put("history", normalizeHistory(it)) }
        return out
    }

    private fun normalizeSettings(s: JSONObject): JSONObject {
        for (key in BOOLEAN_KEYS) {
            if (!s.has(key)) continue
            val value = asBoolean(s.opt(key))
            if (value == null) s.remove(key) else s.put(key, value)
        }
        if (s.has("repeat")) {
            val word = asRepeat(s.opt("repeat"))
            if (word == null) s.remove("repeat") else s.put("repeat", word)
        }
        if (s.has("language")) {
            val lang = s.optString("language").trim().lowercase()
            if (lang in LANGUAGES) s.put("language", lang) else s.remove("language")
        }
        if (s.has("theme")) {
            val id = s.optString("theme").trim().lowercase()
            if (id.isEmpty()) s.remove("theme") else s.put("theme", id)
        }
        if (s.has("volume")) {
            val v = asInt(s.opt("volume"))
            if (v == null) s.remove("volume") else s.put("volume", v.coerceIn(0, 100))
        }
        if (s.has("library_sort")) {
            val v = asInt(s.opt("library_sort"))
            if (v == null || v < 0) s.remove("library_sort") else s.put("library_sort", v)
        }
        if (s.has("crossfade_sec")) {
            val v = asInt(s.opt("crossfade_sec"))
            if (v == null) s.remove("crossfade_sec")
            else s.put("crossfade_sec", v.coerceIn(AudioFx.MIN_FADE_SEC, AudioFx.MAX_FADE_SEC))
        }
        if (s.has("eq_gains")) {
            val gains = s.opt("eq_gains")
            // принимаем и строку "0,3,-2,…", и массив чисел; ограничение по децибелам делает AudioFx.decode
            val text = when (gains) {
                is String -> gains
                is JSONArray -> (0 until gains.length()).joinToString(",") { gains.optString(it) }
                else -> null
            }
            if (text == null || text.split(',').none { it.trim().toFloatOrNull() != null }) s.remove("eq_gains")
            else s.put("eq_gains", AudioFx.encode(AudioFx.decode(text)))
        }
        return s
    }

    private fun normalizePlaylists(arr: JSONArray): JSONArray {
        val out = JSONArray()
        for (i in 0 until arr.length()) {
            val pl = arr.optJSONObject(i) ?: continue
            val name = pl.optString("name").trim()
            if (name.isEmpty()) continue
            pl.put("name", name)
            val tracks = JSONArray()
            pl.optJSONArray("tracks")?.let { list ->
                for (k in 0 until list.length()) {
                    val track = list.optString(k).trim()
                    if (track.isNotEmpty()) tracks.put(track)
                }
            }
            pl.put("tracks", tracks)
            out.put(pl)
        }
        return out
    }

    private fun normalizeHistory(arr: JSONArray): JSONArray {
        val out = JSONArray()
        for (i in 0 until arr.length()) {
            val entry = arr.optJSONObject(i) ?: continue
            val track = entry.optString("track").trim()
            var at = asLong(entry.opt("at")) ?: continue
            if (track.isEmpty() || at <= 0) continue
            if (at < SECONDS_LIMIT) at *= 1000
            out.put(JSONObject().put("track", track).put("at", at))
        }
        return out
    }

    private fun asBoolean(v: Any?): Boolean? = when (v) {
        is Boolean -> v
        is Number -> v.toInt() != 0
        is String -> when (v.trim().lowercase()) {
            "true", "1", "yes", "on" -> true
            "false", "0", "no", "off" -> false
            else -> null
        }
        else -> null
    }

    /** Режимы повтора на обеих платформах: 0 — выключен, 1 — все, 2 — один; в архиве хранится слово. */
    private fun asRepeat(v: Any?): String? = when (v) {
        is Number -> when (v.toInt()) { 0 -> "off"; 1 -> "all"; 2 -> "one"; else -> null }
        is String -> when (v.trim().lowercase()) {
            "off", "none", "0" -> "off"
            "all", "playlist", "1" -> "all"
            "one", "track", "single", "2" -> "one"
            else -> null
        }
        else -> null
    }

    private fun asInt(v: Any?): Int? = when (v) {
        is Number -> v.toDouble().takeIf { it.isFinite() }?.toInt()
        is String -> v.trim().toDoubleOrNull()?.takeIf { it.isFinite() }?.toInt()
        else -> null
    }

    private fun asLong(v: Any?): Long? = when (v) {
        is Number -> v.toLong()
        is String -> v.trim().toLongOrNull()
        else -> null
    }
}
