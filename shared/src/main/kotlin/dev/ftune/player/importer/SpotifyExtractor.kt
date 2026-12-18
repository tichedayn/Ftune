package dev.ftune.player.importer

import dev.ftune.player.tr
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup

class SpotifyExtractor {

    fun extract(url: String): List<PlaylistTrack> {
        val m = LINK.find(url) ?: throw Exception(tr("Не удалось разобрать ссылку Spotify"))
        val type = m.groupValues[1]
        val id = m.groupValues[2]

        var lastError: Exception? = null
        // Страница встраивания иногда отдаёт данные только одному из вариантов запроса
        for (embed in listOf("https://open.spotify.com/embed/$type/$id", "https://open.spotify.com/embed/$type/$id?utm_source=generator")) {
            try {
                val result = parse(load(embed))
                if (result.isNotEmpty()) return result
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: Exception(tr("Spotify не вернул песни. Возможно, изменился формат страницы."))
    }

    private fun load(embedUrl: String): String {
        val document = Jsoup.connect(embedUrl)
            .userAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36")
            .header("Accept-Language", "en-US,en;q=0.9")
            .timeout(30000)
            .get()
        return document.selectFirst("script#__NEXT_DATA__")?.data()
            ?: throw Exception(tr("Spotify не предоставил данные плейлиста. Возможно, он закрытый."))
    }

    private fun parse(jsonText: String): List<PlaylistTrack> {
        // Структура страницы меняется, поэтому список песен ищется по имени, а не по жёсткому пути
        val trackList = findArray(JSONObject(jsonText), "trackList")
            ?: throw Exception(tr("Не удалось получить список песен Spotify"))

        val result = mutableListOf<PlaylistTrack>()
        for (i in 0 until trackList.length()) {
            val item = trackList.optJSONObject(i) ?: continue
            val track = item.optJSONObject("track") ?: item

            val title = clean(track.optString("title"))
            if (title.isBlank()) continue
            val artist = clean(track.optString("subtitle"))

            val id = track.optString("uri").substringAfterLast(":", "")
            if (id.isBlank()) continue

            val artwork = try {
                track.getJSONObject("coverArt").getJSONArray("sources").getJSONObject(0)
                    .optString("url").takeIf { it.isNotBlank() }
            } catch (_: Exception) {
                null
            }

            result.add(
                PlaylistTrack(
                    title = title,
                    artist = artist,
                    durationMs = track.optLong("duration", 0L),
                    artworkUrl = artwork,
                    sourceUrl = "https://open.spotify.com/track/$id",
                    source = "Spotify"
                )
            )
        }
        return result.distinctBy { it.sourceUrl }
    }

    /** Spotify вставляет неразрывные пробелы и лишние пробелы в названиях: из-за них поиск аудио промахивается. */
    private fun clean(s: String) = s.replace('\u00a0', ' ').replace(Regex("\\s+"), " ").trim()

    private fun findArray(node: Any?, key: String): JSONArray? {
        when (node) {
            is JSONObject -> {
                node.optJSONArray(key)?.let { return it }
                for (k in node.keys()) findArray(node.opt(k), key)?.let { return it }
            }
            is JSONArray -> for (i in 0 until node.length()) findArray(node.opt(i), key)?.let { return it }
        }
        return null
    }

    companion object {
        /** Ссылки вида open.spotify.com/playlist/ID, а также с региональным префиксом (intl-ru) и альбомы. */
        val LINK = Regex("""open\.spotify\.com/(?:intl-[a-zA-Z-]+/)?(?:embed/)?(playlist|album)/([A-Za-z0-9]+)""")
    }
}
