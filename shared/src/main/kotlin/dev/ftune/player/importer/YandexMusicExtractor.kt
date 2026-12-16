package dev.ftune.player.importer

import dev.ftune.player.tr
import org.json.JSONArray
import org.json.JSONObject

/** Минимальный HTTP-слой: нужен, чтобы разбор можно было проверять без сети. */
interface YandexHttp {
    fun get(url: String): String
    fun postForm(url: String, form: Map<String, String>): String
}

class YandexHttpException(val code: Int, message: String) : Exception(message)

/**
 * Импорт из Яндекс Музыки по публичной ссылке, без входа в аккаунт.
 *
 * Поддерживаются:
 *  - плейлисты: music.yandex.ru/users/<логин>/playlists/<номер>
 *  - «Мне нравится»: тот же вид ссылки, номер плейлиста 3
 *  - плейлисты по новой ссылке: music.yandex.ru/playlists/<uuid> (best-effort)
 *  - альбомы: music.yandex.ru/album/<id>
 *  - отдельные треки: music.yandex.ru/album/<id>/track/<id> и music.yandex.ru/track/<id>
 *
 * Закрытые плейлисты (и «Мне нравится», если профиль скрыт) без входа не отдаются.
 * Обхода авторизации и защиты нет: если сервис не отдал список, будет понятная ошибка.
 */
class YandexMusicExtractor(private val http: YandexHttp = OkYandexHttp) {

    companion object {
        private const val API = "https://api.music.yandex.net"
        private const val LIKED_KIND = "3"
        private const val CHUNK = 100
        private const val MAX_TRACKS = 2000

        private val HOST = Regex("""^https?://(?:www\.)?music\.yandex\.(?:ru|com|by|kz|uz)(?:[/?#]|$)""", RegexOption.IGNORE_CASE)
        private val USER_PLAYLIST = Regex("""/users/([^/?#]+)/playlists/(\d+)""", RegexOption.IGNORE_CASE)
        private val IFRAME_PLAYLIST = Regex("""/iframe/#?playlist/([^/?#]+)/(\d+)""", RegexOption.IGNORE_CASE)
        private val USER_LIKES = Regex("""/users/([^/?#]+)/(?:tracks|likes)(?:[/?#]|$)""", RegexOption.IGNORE_CASE)
        private val UUID_PLAYLIST = Regex("""/playlists/([A-Za-z0-9._-]{8,})""", RegexOption.IGNORE_CASE)
        private val ALBUM_TRACK = Regex("""/album/(\d+)/track/(\d+)""", RegexOption.IGNORE_CASE)
        private val ALBUM = Regex("""/album/(\d+)""", RegexOption.IGNORE_CASE)
        private val TRACK = Regex("""/track/(\d+)""", RegexOption.IGNORE_CASE)

        fun matches(url: String): Boolean = HOST.containsMatchIn(url.trim())
    }

    fun extract(rawUrl: String): List<PlaylistTrack> {
        // Запрос после «?» (utm и прочее) не нужен; «#» оставляем: в iframe-ссылках в нём плейлист.
        val path = rawUrl.trim().substringBefore('?')

        val tracks: List<PlaylistTrack> = run {
            USER_PLAYLIST.find(path)?.let { return@run playlist(it.groupValues[1], it.groupValues[2]) }
            IFRAME_PLAYLIST.find(path)?.let { return@run playlist(it.groupValues[1], it.groupValues[2]) }
            USER_LIKES.find(path)?.let { return@run playlist(it.groupValues[1], LIKED_KIND) }
            ALBUM_TRACK.find(path)?.let { return@run singleTrack(it.groupValues[2], it.groupValues[1]) }
            ALBUM.find(path)?.let { return@run album(it.groupValues[1]) }
            TRACK.find(path)?.let { return@run singleTrack(it.groupValues[1], null) }
            UUID_PLAYLIST.find(path)?.let { return@run playlistByUuid(it.groupValues[1]) }
            throw IllegalArgumentException(
                tr("Не удалось разобрать ссылку Яндекс Музыки. Нужна ссылка на плейлист, альбом или трек.")
            )
        }

        if (tracks.isEmpty()) {
            throw IllegalStateException(tr("Яндекс Музыка не вернула ни одного трека. Список пуст или закрыт."))
        }
        return tracks.distinctBy { it.sourceUrl }
    }

    // ---------- типы ссылок ----------

    private fun playlist(owner: String, kind: String): List<PlaylistTrack> {
        val result = requestResult("$API/users/${enc(owner)}/playlists/$kind", closedHint = true)
        return tracksOfPlaylist(result)
    }

    private fun playlistByUuid(uuid: String): List<PlaylistTrack> {
        val result = requestResult(
            "$API/playlist/${enc(uuid)}",
            closedHint = true,
            notFound = tr("Ссылку вида music.yandex.ru/playlists/… открыть не удалось. ") +
                    tr("Откройте плейлист в браузере и скопируйте ссылку из адресной строки: ") +
                    tr("она должна выглядеть как music.yandex.ru/users/…/playlists/…")
        )
        return tracksOfPlaylist(result)
    }

    private fun album(id: String): List<PlaylistTrack> {
        val result = requestResult("$API/albums/$id/with-tracks", closedHint = false)
        val albumTitle = result.s("title").trim().ifBlank { null }
        val cover = coverUrl(result.s("coverUri"))
        val out = ArrayList<PlaylistTrack>()
        val volumes = result.optJSONArray("volumes") ?: JSONArray()
        for (v in 0 until volumes.length()) {
            val vol = volumes.optJSONArray(v) ?: continue
            for (i in 0 until vol.length()) {
                val t = vol.optJSONObject(i) ?: continue
                parseTrack(t, id, albumTitle, cover)?.let { out += it }
            }
        }
        return out
    }

    private fun singleTrack(trackId: String, albumId: String?): List<PlaylistTrack> {
        val key = if (albumId != null) "$trackId:$albumId" else trackId
        return fetchTracks(listOf(key)).filterNotNull()
    }

    // ---------- плейлист ----------

    private fun tracksOfPlaylist(playlist: JSONObject): List<PlaylistTrack> {
        val entries = playlist.optJSONArray("tracks") ?: JSONArray()
        // Порядок как в плейлисте: сначала раскладываем по слотам, затем дозаполняем недостающие.
        val slots = arrayOfNulls<PlaylistTrack>(entries.length())
        val missing = ArrayList<Pair<Int, String>>()

        for (i in 0 until entries.length()) {
            val entry = entries.optJSONObject(i) ?: continue
            val full = entry.optJSONObject("track")
            val parsed = full?.let { parseTrack(it, entry.s("albumId"), null, null) }
            if (parsed != null) {
                slots[i] = parsed
                continue
            }
            val id = entry.s("id").ifBlank { full?.s("id").orEmpty() }
            if (id.isBlank()) continue
            val albumId = entry.s("albumId")
            missing += i to (if (albumId.isNotBlank()) "$id:$albumId" else id)
        }

        if (missing.isNotEmpty()) {
            val limited = missing.take(MAX_TRACKS)
            val fetched = fetchTracks(limited.map { it.second })
            limited.forEachIndexed { n, (slot, _) -> slots[slot] = fetched.getOrNull(n) ?: slots[slot] }
        }
        return slots.filterNotNull().take(MAX_TRACKS)
    }

    /** Полные данные треков по их id. Ответ может прийти не по порядку, поэтому сопоставляем по id. */
    private fun fetchTracks(ids: List<String>): List<PlaylistTrack?> {
        val byId = HashMap<String, PlaylistTrack>()
        for (chunk in ids.chunked(CHUNK)) {
            val body = http.postForm(
                "$API/tracks",
                mapOf("track-ids" to chunk.joinToString(","), "with-positions" to "false")
            )
            val arr = JSONObject(body).optJSONArray("result") ?: continue
            for (i in 0 until arr.length()) {
                val t = arr.optJSONObject(i) ?: continue
                val parsed = parseTrack(t, null, null, null) ?: continue
                byId[t.s("id").substringBefore(':')] = parsed
            }
        }
        return ids.map { byId[it.substringBefore(':')] }
    }

    // ---------- разбор ----------

    private fun parseTrack(t: JSONObject, albumIdHint: String?, albumTitleHint: String?, coverHint: String?): PlaylistTrack? {
        val title = t.s("title").trim()
        val id = t.s("id").substringBefore(':').trim()
        if (title.isBlank() || id.isBlank()) return null

        val artists = t.optJSONArray("artists")
        val artist = buildList {
            if (artists != null) for (i in 0 until artists.length()) {
                artists.optJSONObject(i)?.s("name")?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
            }
        }.joinToString(", ")

        val album = t.optJSONArray("albums")?.optJSONObject(0)
        val albumId = album?.s("id")?.takeIf { it.isNotBlank() }
            ?: albumIdHint?.takeIf { it.isNotBlank() }
        val albumTitle = album?.s("title")?.trim()?.takeIf { it.isNotEmpty() } ?: albumTitleHint

        val cover = coverUrl(t.s("coverUri"))
            ?: coverUrl(album?.s("coverUri").orEmpty())
            ?: coverHint

        val link = if (albumId != null) "https://music.yandex.ru/album/$albumId/track/$id"
        else "https://music.yandex.ru/track/$id"

        return PlaylistTrack(
            title = title,
            artist = artist,
            album = albumTitle,
            durationMs = t.optLong("durationMs", 0L).coerceAtLeast(0L),
            artworkUrl = cover,
            sourceUrl = link,
            source = tr("Яндекс Музыка")
        )
    }

    /** coverUri приходит без схемы и с «%%» вместо размера: avatars.yandex.net/…/%% */
    private fun coverUrl(raw: String): String? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        val sized = s.replace("%%", "400x400")
        return if (sized.startsWith("http")) sized else "https://$sized"
    }

    // ---------- сеть ----------

    private fun requestResult(url: String, closedHint: Boolean, notFound: String? = null): JSONObject {
        val body = try {
            http.get(url)
        } catch (e: YandexHttpException) {
            throw when {
                e.code == 404 -> IllegalStateException(notFound ?: tr("Яндекс Музыка: ничего не найдено по этой ссылке."))
                (e.code == 401 || e.code == 403) && closedHint -> closedError()
                e.code == 429 -> IllegalStateException(tr("Яндекс Музыка просит подождать: слишком много запросов. Повторите позже."))
                else -> IllegalStateException(tr("Яндекс Музыка вернула ошибку HTTP {0}.", e.code))
            }
        }
        val root = JSONObject(body)
        val err = root.optJSONObject("error")
        if (err != null) {
            val name = err.s("name")
            if (closedHint && (name.contains("session", true) || name.contains("forbidden", true) || name.contains("access", true))) {
                throw closedError()
            }
            throw IllegalStateException(tr("Яндекс Музыка: {0}.", name.ifBlank { tr("ошибка сервиса") }))
        }
        val result = root.opt("result")
        return when (result) {
            is JSONObject -> result
            is JSONArray -> result.optJSONObject(0) ?: throw IllegalStateException(tr("Яндекс Музыка вернула пустой ответ."))
            else -> throw IllegalStateException(tr("Яндекс Музыка вернула неожиданный ответ."))
        }
    }

    private fun closedError() = IllegalStateException(
        tr("Плейлист закрыт. В Яндекс Музыке откройте его настройки и сделайте доступным по ссылке ") +
                tr("(для «Мне нравится» проверьте, что профиль и список лайков не скрыты).")
    )

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")
}

/** optString в Android-версии org.json на JSON null отдаёт строку "null"; здесь null — это пустая строка. */
private fun JSONObject.s(key: String): String = if (isNull(key)) "" else optString(key)
