package dev.ftune.player

import java.io.File

private val TRACKING = setOf("si", "feature", "in", "ref", "pp", "context", "nd")

/** Одна и та же запись по разным видам ссылки (youtu.be, music.youtube, ?si=…) даёт один ключ. */
fun sourceKey(url: String): String {
    val raw = url.trim()
    if (!raw.startsWith("http", ignoreCase = true)) return raw
    val host = raw.substringAfter("://").substringBefore('/').substringBefore('?').lowercase()
        .removePrefix("www.").removePrefix("m.").removePrefix("music.youtube.").let { if (it == "com") "youtube.com" else it }
    if (host == "youtube.com" || host == "youtu.be") {
        val id = videoId(raw)
        if (id.isNotEmpty()) return "yt:$id"
    }
    val rest = raw.substringAfter("://").substringBefore('#')
    val path = rest.substringBefore('?').substringAfter('/', "").trimEnd('/')
    val query = rest.substringAfter('?', "").split('&')
        .filter { it.isNotEmpty() && it.substringBefore('=') !in TRACKING && !it.startsWith("utm_") }
        .sorted().joinToString("&")
    return "$host/$path" + if (query.isEmpty()) "" else "?$query"
}

/** Набор ссылок, в котором `url in set` сравнивает источники, а не строки. */
class SourceKeys(urls: Collection<String>) : AbstractSet<String>() {
    private val keys = urls.mapTo(HashSet()) { sourceKey(it) }
    override val size: Int get() = keys.size
    override fun iterator(): Iterator<String> = keys.iterator()
    override fun contains(element: String): Boolean = sourceKey(element) in keys
}

/** Ссылки из .info тех треков, о которых в хранилище записи нет (после сброса настроек, копирования папки). */
fun infoSources(dir: File, known: Set<String>): List<String> =
    dir.listFiles()?.filter { it.extension.lowercase() in AUDIO_EXT && it.nameWithoutExtension !in known }
        ?.flatMap { f ->
            val info = sourceInfo(f)
            listOfNotNull(info?.optString("url"), info?.optString("importUrl")).filter { it.isNotBlank() }
        }.orEmpty()
