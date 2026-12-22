package dev.ftune.player

import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper

/** Что удалось достать из ответа; summary идёт в журнал, если треков нет. */
internal data class DirectMusicResult(val items: List<Found>, val summary: String)

/** Фильтр «Песни» в YouTube Music (то же значение, что у NewPipeExtractor). */
private const val SONGS_PARAMS = "Eg-KAQwIARAAGAAgACgAMABqChAEEAUQAxAKEAk%3D"
private val DURATION = Regex("""(\d{1,2}:)?\d{1,2}:\d{2}""")

/**
 * Запасной поиск песен в YouTube Music. NewPipeExtractor берёт карточки только из одного раздела ответа
 * и берёт id из одного поля; здесь карточки ищутся по всему ответу. Только первая страница.
 */
internal fun searchMusicDirect(query: String): DirectMusicResult {
    val version = YoutubeParsingHelper.getYoutubeMusicClientVersion()
    val client = JSONObject()
        .put("clientName", "WEB_REMIX")
        .put("clientVersion", version)
        .put("hl", "en-GB")
        .put("gl", NewPipe.getPreferredContentCountry().countryCode)
        .put("platform", "DESKTOP")
    val body = JSONObject()
        .put("context", JSONObject().put("client", client))
        .put("query", query)
        .put("params", SONGS_PARAMS)
    val response = NewPipe.getDownloader().postWithContentTypeJson(
        "https://music.youtube.com/youtubei/v1/search?prettyPrint=false",
        YoutubeParsingHelper.getYoutubeMusicHeaders(),
        body.toString().toByteArray()
    )
    check(response.responseCode() == 200) { "HTTP ${response.responseCode()}" }
    return parseMusicSearch(response.responseBody())
}

internal fun parseMusicSearch(json: String): DirectMusicResult {
    val rows = mutableListOf<JSONObject>()
    val renderers = linkedSetOf<String>()
    fun walk(node: Any?) {
        if (node is JSONObject) {
            for (key in node.keys()) {
                if (key.endsWith("Renderer") && renderers.size < 30) renderers.add(key.removeSuffix("Renderer"))
                val child = node.opt(key)
                if (key == "musicResponsiveListItemRenderer" && child is JSONObject) rows.add(child)
                else walk(child)
            }
        } else if (node is JSONArray) {
            for (i in 0 until node.length()) walk(node.opt(i))
        }
    }
    walk(JSONObject(json))
    val items = rows.mapNotNull { musicRow(it) }.distinctBy { it.url }
    return DirectMusicResult(items, "rows=${rows.size}, renderers=${renderers.joinToString()}")
}

private fun JSONObject.path(vararg keys: String): JSONObject? =
    keys.fold(this as JSONObject?) { node, key -> node?.optJSONObject(key) }

private fun musicRow(row: JSONObject): Found? {
    if (row.optString("musicItemRendererDisplayPolicy") == "MUSIC_ITEM_RENDERER_DISPLAY_POLICY_GREY_OUT") return null
    fun runs(column: Int): List<JSONObject> {
        val array = row.optJSONArray("flexColumns")?.optJSONObject(column)
            ?.path("musicResponsiveListItemFlexColumnRenderer", "text")?.optJSONArray("runs")
            ?: return emptyList()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
    }
    val titleRuns = runs(0)
    val title = titleRuns.joinToString("") { it.optString("text") }.trim()
    val id = listOfNotNull(
        row.path("playlistItemData"),
        titleRuns.firstOrNull()?.path("navigationEndpoint", "watchEndpoint"),
        row.path(
            "overlay", "musicItemThumbnailOverlayRenderer", "content",
            "musicPlayButtonRenderer", "playNavigationEndpoint", "watchEndpoint"
        )
    ).map { it.optString("videoId") }.firstOrNull { it.isNotBlank() }
    if (title.isEmpty() || id == null) return null

    // «Исполнитель • Альбом • 3:21»; без фильтра впереди бывает ещё тип: «Song • …»
    val parts = runs(1).joinToString("") { it.optString("text") }.split(" • ").map { it.trim() }
    val artist = parts.firstOrNull { it != "Song" && it != "Video" }.orEmpty()
    val duration = parts.lastOrNull { DURATION.matches(it) }
        ?.split(":")?.fold(0L) { sum, part -> sum * 60 + part.toLong() } ?: -1L
    val thumbs = row.path("thumbnail", "musicThumbnailRenderer", "thumbnail")?.optJSONArray("thumbnails")
    val thumb = thumbs?.optJSONObject(thumbs.length() - 1)?.optString("url")?.takeIf { it.isNotBlank() }
    val album = parts.filter { it != "Song" && it != "Video" && !DURATION.matches(it) }.getOrNull(1)
        ?.takeUnless { it.endsWith(" plays") || it.endsWith(" views") }.orEmpty()
    return Found(title, artist, "https://music.youtube.com/watch?v=$id", duration, thumb, album)
}
