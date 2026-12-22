package dev.ftune.player

import org.json.JSONArray
import java.net.URL
import java.net.URLEncoder

private fun key(s: String) = s.lowercase().replace('ё', 'е')
    .replace(Regex("""[(\[][^)\]]*[)\]]"""), "").filter { it.isLetterOrDigit() }

/** Имя исполнителя из LRCLIB при точном совпадении названия; иначе остаётся исходное. */
fun verifiedArtist(rawTitle: String, uploader: String): String = runCatching {
    val parts = rawTitle.split(Regex(" [-–—] "), limit = 2)
    val who = if (parts.size == 2) parts[0] else uploader
    val name = parts.last()
    val c = URL("https://lrclib.net/api/search?track_name=" + URLEncoder.encode(name.substringBefore('(').trim(), "UTF-8") +
        "&artist_name=" + URLEncoder.encode(who.trim(), "UTF-8")).openConnection()
    c.connectTimeout = 5000
    c.readTimeout = 5000
    val list = JSONArray(c.getInputStream().bufferedReader().use { it.readText() })
    (0 until list.length()).map { list.getJSONObject(it) }
        .firstOrNull { key(it.optString("trackName")) == key(name) && key(it.optString("artistName")) == key(who) }
        ?.optString("artistName")
}.getOrNull()?.ifBlank { null } ?: uploader
