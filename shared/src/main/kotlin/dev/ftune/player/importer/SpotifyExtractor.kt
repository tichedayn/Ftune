
package dev.ftune.player.importer

import dev.ftune.player.tr
import org.json.JSONObject
import org.jsoup.Jsoup

class SpotifyExtractor {

    fun extract(url: String): List<PlaylistTrack> {
        val playlistUrl = url
            .substringBefore("?")
            .trimEnd('/')

        val embedUrl = playlistUrl.replace(
            "open.spotify.com/",
            "open.spotify.com/embed/"
        )

        val document = Jsoup.connect(embedUrl)
            .userAgent("Mozilla/5.0")
            .timeout(30000)
            .get()

        val jsonText = document
            .selectFirst("script#__NEXT_DATA__")
            ?.data()
            ?: throw Exception(
                tr("Spotify не предоставил данные плейлиста. Возможно, он закрытый.")
            )

        val root = JSONObject(jsonText)

        val entity = root
            .getJSONObject("props")
            .getJSONObject("pageProps")
            .getJSONObject("state")
            .getJSONObject("data")
            .getJSONObject("entity")

        val trackList = entity.optJSONArray("trackList")
            ?: throw Exception(tr("Не удалось получить список песен Spotify"))

        val result = mutableListOf<PlaylistTrack>()

        for (i in 0 until trackList.length()) {
            val item = trackList.optJSONObject(i) ?: continue
            val track = item.optJSONObject("track") ?: item

            val title = track.optString("title").trim()
            val artist = track.optString("subtitle").trim()

            if (title.isBlank()) continue

            val uri = track.optString("uri")
            val id = uri.substringAfterLast(":", "")

            if (id.isBlank()) continue

            val duration = track.optLong("duration", 0L)

            val artwork = try {
                track.getJSONObject("coverArt")
                    .getJSONArray("sources")
                    .getJSONObject(0)
                    .optString("url")
                    .takeIf { it.isNotBlank() }
            } catch (_: Exception) {
                null
            }

            result.add(
                PlaylistTrack(
                    title = title,
                    artist = artist,
                    durationMs = duration,
                    artworkUrl = artwork,
                    sourceUrl = "https://open.spotify.com/track/$id",
                    source = "Spotify"
                )
            )
        }

        if (result.isEmpty()) {
            throw Exception(
                tr("Spotify не вернул песни. Возможно, изменился формат страницы.")
            )
        }

        return result
    }
}
