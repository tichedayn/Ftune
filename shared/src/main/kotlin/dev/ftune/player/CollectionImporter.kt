package dev.ftune.player

import okhttp3.Request
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Best-effort public-page importer. It deliberately does not bypass login, paywalls,
 * CAPTCHAs or platform access controls. Platform pages change frequently.
 */
object CollectionImporter {
    private val client get() = NPDownloader.client
    private val urlRegex = Regex("""https?://[^\s"'<>\\]+""", RegexOption.IGNORE_CASE)

    fun importUrl(raw: String): List<Found> {
        val url = raw.trim()
        require(url.startsWith("https://") || url.startsWith("http://")) { tr("Вставьте корректную HTTP(S)-ссылку") }
        val host = url.substringAfter("://").substringBefore('/').lowercase()
        if (host.contains("youtube.com") || host.contains("youtu.be") || host.contains("soundcloud.com")) {
            return importViaNewPipe(url)
        }
        val html = fetch(url)
        val candidates = linkedMapOf<String, Found>()

        fun add(title: String?, artist: String?, link: String, thumb: String? = null) {
            val clean = decode(title.orEmpty()).replace(Regex("""\s+"""), " ").trim()
            if (clean.isBlank()) return
            val normalized = canonical(link)
            candidates.putIfAbsent(normalized, Found(clean.take(240), decode(artist.orEmpty()).take(160), normalized, 0L, thumb))
        }

        // YouTube playlist/channel pages expose video links in page HTML without API credentials.
        val youtubeLinks = Regex("""(?:(?:https?:)?//)?(?:www\.)?youtube\.com/watch\?[^"'<> ]*?v=([A-Za-z0-9_-]{11})[^"'<> ]*""")
            .findAll(html).map { "https://www.youtube.com/watch?v=${it.groupValues[1]}" }.distinct().toList()
        val yTitles = Regex(""""title"\s*:\s*\{"runs":\s*\[\{"text":"((?:\\.|[^"\\])*)"""")
            .findAll(html).map { jsonUnescape(it.groupValues[1]) }.toList()
        youtubeLinks.forEachIndexed { i, link ->
            add(yTitles.getOrNull(i) ?: "YouTube video ${i + 1}", "", link)
        }

        // Spotify / Deezer / Apple Music / SoundCloud public metadata commonly embeds
        // canonical track URLs and OpenGraph title tags in HTML.
        val ogTitle = meta(html, "og:title") ?: meta(html, "twitter:title")
        val ogImage = meta(html, "og:image")
        val titleFromJson = Regex(""""name"\s*:\s*"((?:\\.|[^"\\])*)"""")
            .findAll(html).map { jsonUnescape(it.groupValues[1]) }.toList()
        val canonicalUrls = linkedSetOf<String>()
        urlRegex.findAll(html).forEach { m ->
            val u = m.value.trimEnd('.', ',', ')', ']', ';')
            if (isTrackUrl(u)) canonicalUrls += canonical(u)
        }
        // Embedded URI forms such as spotify:track:<id>.
        Regex("""spotify:(?:track|episode):[A-Za-z0-9]+""").findAll(html).forEach {
            canonicalUrls += "https://open.spotify.com/${it.value.substringAfter(':').replace(':', '/')}"
        }

        if (canonicalUrls.isEmpty() && ogTitle != null) {
            add(ogTitle, "", url, ogImage)
        } else {
            canonicalUrls.forEachIndexed { i, link ->
                val title = titleFromJson.getOrNull(i) ?: if (canonicalUrls.size == 1) ogTitle else null
                add(title ?: readableId(link), "", link, if (canonicalUrls.size == 1) ogImage else null)
            }
        }

        // Some providers expose oEmbed for individual public tracks/videos.
        if (candidates.isEmpty() && (host.contains("soundcloud") || host.contains("youtube") || host.contains("youtu.be"))) {
            runCatching { importOembed(url) }.getOrNull()?.let { candidates[it.url] = it }
        }

        if (candidates.isEmpty()) {
            throw IllegalStateException(tr("Не удалось извлечь список. Возможно, страница закрыта, требует входа или изменила формат."))
        }
        return candidates.values.toList()
    }

    fun importText(text: String, filename: String = ""): List<Found> {
        val trimmed = text.trim()
        require(trimmed.isNotEmpty()) { tr("Файл пуст") }
        val firstLine = text.removePrefix("\uFEFF").lineSequence().firstOrNull().orEmpty().lowercase()
        val looksCsv = filename.endsWith(".csv", true) || filename.endsWith(".tsv", true) ||
                (firstLine.contains("title") && firstLine.contains("url"))
        if (looksCsv) {
            val csv = csvEntries(text)
            if (csv.isNotEmpty()) return csv.distinctBy { it.url }
        }
        val entries = mutableListOf<Found>()
        if (filename.endsWith(".m3u", true) || trimmed.startsWith("#EXTM3U")) {
            var pendingTitle = ""
            trimmed.lineSequence().forEach { line ->
                when {
                    line.startsWith("#EXTINF:", true) -> pendingTitle = line.substringAfter(',').trim()
                    line.startsWith("http://") || line.startsWith("https://") ->
                        entries += Found(pendingTitle.ifBlank { readableId(line) }, "", line.trim(), 0L, null).also { pendingTitle = "" }
                }
            }
        } else if (filename.endsWith(".json", true) || trimmed.startsWith("{") || trimmed.startsWith("[")) {
            fun walk(value: Any?) {
                when (value) {
                    is JSONObject -> {
                        val title = value.optString("title").ifBlank { value.optString("name") }
                        val artist = value.optString("artist").ifBlank { value.optString("uploader") }
                        val link = value.optString("url").ifBlank { value.optString("link") }.ifBlank { value.optString("webpage_url") }
                        if (title.isNotBlank() && link.startsWith("http")) entries += Found(title, artist, link, value.optLong("duration", 0), value.optString("thumbnail").takeIf { it.isNotBlank() })
                        else value.keys().forEach { key -> walk(value.opt(key)) }
                    }
                    is JSONArray -> for (i in 0 until value.length()) walk(value.opt(i))
                }
            }
            val root: Any = if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(trimmed)
            walk(root)
        } else {
            val lines = trimmed.lineSequence().map { it.trim() }.filter { it.isNotBlank() && !it.startsWith("#") }.toList()
            lines.forEach { line ->
                if (line.startsWith("http://") || line.startsWith("https://")) {
                    entries += Found(readableId(line), "", line, 0L, null)
                } else {
                    // CSV/TSV or pipe-delimited: title, artist, url (or title,url).
                    val cells = line.split(Regex("[,\\t|]")).map { it.trim().trim('"') }
                    val link = cells.firstOrNull { it.startsWith("http://") || it.startsWith("https://") }
                    if (link != null) {
                        val title = cells.firstOrNull { it != link && !it.equals("title", true) && !it.equals("name", true) }.orEmpty()
                        val artist = cells.firstOrNull { it != link && it != title }.orEmpty()
                        if (title.isNotBlank() && !title.equals("artist", true)) entries += Found(title, artist, link, 0L, null)
                        else entries += Found(readableId(link), "", link, 0L, null)
                    }
                }
            }
        }
        if (entries.isEmpty()) throw IllegalArgumentException(tr("Не найдено записей. Поддерживаются M3U, JSON, CSV/TSV/TXT со ссылками."))
        return entries.distinctBy { it.url }
    }

    /** Полноценный разбор CSV: кавычки, запятые внутри названий, заголовок, разделители , ; TAB |. */
    private fun parseCsv(text: String): List<List<String>> {
        val first = text.lineSequence().firstOrNull().orEmpty()
        val delim = listOf(',', ';', '\t', '|').maxByOrNull { d -> first.count { it == d } }
            ?.takeIf { first.contains(it) } ?: ','
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') { cell.append('"'); i++ } else inQuotes = false
                } else cell.append(c)
            } else when (c) {
                '"' -> inQuotes = true
                delim -> { row.add(cell.toString()); cell.setLength(0) }
                '\r' -> {}
                '\n' -> { row.add(cell.toString()); cell.setLength(0); rows.add(row); row = ArrayList() }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row.add(cell.toString()); rows.add(row) }
        return rows
    }

    // экспорт ставит ' перед = + - @ (защита от формул Excel) — при импорте убираем
    private fun unguard(s: String) =
        if (s.length > 1 && s[0] == '\'' && s[1] in "=+-@") s.substring(1) else s

    private fun csvEntries(text: String): List<Found> {
        val rows = parseCsv(text.removePrefix("\uFEFF")).filter { r -> r.any { it.isNotBlank() } }
        if (rows.isEmpty()) return emptyList()
        val head = rows[0].map { it.trim().lowercase() }
        val hasHeader = head.any { it in setOf("title", "name", "url", "link", "artist") }
        val iUrl = if (hasHeader) head.indexOfFirst { it in setOf("url", "link", "webpage_url") } else -1
        val iTitle = if (hasHeader) head.indexOfFirst { it in setOf("title", "name") } else -1
        val iArtist = if (hasHeader) head.indexOfFirst { it in setOf("artist", "uploader") } else -1
        val out = ArrayList<Found>()
        for (r in (if (hasHeader) rows.drop(1) else rows)) {
            val cells = r.map { unguard(it.trim()) }
            fun isUrl(x: String) = x.startsWith("http://") || x.startsWith("https://")
            val link = cells.getOrNull(iUrl)?.takeIf { isUrl(it) }
                ?: cells.firstOrNull { isUrl(it) } ?: continue
            val title: String
            val artist: String
            if (hasHeader) {
                title = cells.getOrNull(iTitle).orEmpty()
                artist = cells.getOrNull(iArtist).orEmpty()
            } else {
                title = cells.firstOrNull { it != link && it.isNotBlank() }.orEmpty()
                artist = cells.firstOrNull { it != link && it != title && it.isNotBlank() }.orEmpty()
            }
            out += Found(title.ifBlank { readableId(link) }, artist, link, 0L, null)
        }
        return out
    }

    private fun importViaNewPipe(url: String): List<Found> {
        val service = NewPipe.getServiceByUrl(url)
        val out = ArrayList<Found>()

        fun addItems(items: List<InfoItem>) {
            for (item in items) {
                if (item is StreamInfoItem) {
                    out += Found(
                        title = item.name.orEmpty(),
                        artist = (item.uploaderName ?: "").removeSuffix(" - Topic"),
                        url = item.url,
                        durationSec = item.duration.coerceAtLeast(0),
                        thumb = item.thumbnails.maxByOrNull { t -> t.height }?.url
                    )
                }
            }
        }

        when (service.getLinkTypeByUrl(url)) {
            StreamingService.LinkType.STREAM -> {
                val s = StreamInfo.getInfo(service, url)
                out += Found(
                    title = s.name.orEmpty(),
                    artist = (s.uploaderName ?: "").removeSuffix(" - Topic"),
                    url = s.url,
                    durationSec = s.duration.coerceAtLeast(0),
                    thumb = s.thumbnails.maxByOrNull { t -> t.height }?.url
                )
            }
            StreamingService.LinkType.PLAYLIST -> {
                val info = PlaylistInfo.getInfo(service, url)
                addItems(info.relatedItems)
                var next = info.nextPage
                try {
                    while (next != null && out.size < 500) {
                        val page = PlaylistInfo.getMoreItems(service, url, next)
                        addItems(page.items)
                        next = page.nextPage
                    }
                } catch (error: Exception) {
                    AppLog.error("Failed to load additional playlist pages for $url", error)
                    // дальше страниц нет или сервис их не отдал, оставляем уже загруженное
                }
            }
            StreamingService.LinkType.CHANNEL -> {
                val ch = ChannelInfo.getInfo(service, url)
                val tab = ch.tabs.firstOrNull()
                    ?: throw IllegalStateException(tr("У канала нет списка треков или видео"))
                val info = ChannelTabInfo.getInfo(service, tab)
                addItems(info.relatedItems)
                var next = info.nextPage
                try {
                    while (next != null && out.size < 500) {
                        val page = ChannelTabInfo.getMoreItems(service, tab, next)
                        addItems(page.items)
                        next = page.nextPage
                    }
                } catch (error: Exception) {
                    AppLog.error("Failed to load additional channel pages for $url", error)
                }
            }
            else -> throw IllegalStateException(tr("Не удалось распознать ссылку"))
        }

        if (out.isEmpty()) throw IllegalStateException(tr("Список пуст или закрыт"))
        return out.distinctBy { it.url }
    }

    private fun fetch(url: String): String {
        val request = Request.Builder().url(url).header("User-Agent", NPDownloader.UA).header("Accept-Language", "en-US,en;q=0.9").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException(tr("Сайт вернул HTTP {0}", response.code))
            return response.body?.string() ?: throw IllegalStateException(tr("Пустая страница"))
        }
    }

    private fun importOembed(url: String): Found? {
        val endpoint = when {
            url.contains("youtube.com") || url.contains("youtu.be") -> "https://www.youtube.com/oembed?format=json&url=" + URLEncoder.encode(url, "UTF-8")
            url.contains("soundcloud.com") -> "https://soundcloud.com/oembed?format=json&url=" + URLEncoder.encode(url, "UTF-8")
            else -> return null
        }
        val json = JSONObject(fetch(endpoint))
        return Found(json.optString("title").ifBlank { readableId(url) }, json.optString("author_name"), url, 0L, json.optString("thumbnail_url").takeIf { it.isNotBlank() })
    }

    private fun meta(html: String, key: String): String? {
        val escaped = Regex("""<meta[^>]+(?:property|name)=["']${Regex.escape(key)}["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1)
        return escaped?.let(::decode)
    }

    private fun isTrackUrl(url: String): Boolean {
        val u = url.lowercase()
        return listOf("/track/", "/episode/", "soundcloud.com/", "music.apple.com/", "deezer.com/track/", "youtube.com/watch?", "youtu.be/").any { u.contains(it) }
    }

    private fun canonical(url: String) = url.replace("&amp;", "&").substringBefore("&si=").substringBefore("&utm_")
    private fun readableId(url: String) = url.substringAfterLast('/').substringBefore('?').replace('-', ' ').ifBlank { "Imported item" }
    private fun decode(value: String): String = runCatching { URLDecoder.decode(value.replace("+", "%2B"), "UTF-8") }.getOrDefault(value)
    private fun jsonUnescape(value: String): String = value.replace("\\u0026", "&").replace("\\n", " ").replace("\\\"", "\"").replace("\\\\", "\\")
}