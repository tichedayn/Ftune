package dev.ftune.player

import dev.ftune.player.importer.PlaylistTrack
import java.io.File

enum class RowStatus { NONE, QUEUED, ACTIVE, DONE, FAILED }

data class BatchItem(
    val key: String,
    val label: String,
    val artist: String,
    val found: Found?,
    val track: PlaylistTrack?,
    val playlist: String? = null
)

enum class DlStatus { QUEUED, ACTIVE, DONE, FAILED }

data class DlEntry(
    val id: Long,
    val item: BatchItem,
    val title: String,
    val artist: String,
    val status: DlStatus,
    val error: String? = null
) {
    val key: String get() = item.key
    val searchQuery: String
        get() = listOf(title, artist).filter { it.isNotBlank() && !it.startsWith("http") }.joinToString(" ")
}

data class DownloadQueueUpdate(
    val entries: List<DlEntry>,
    val nextId: Long,
    val added: List<DlEntry>
)

fun enqueueDownloads(
    entries: List<DlEntry>,
    nextId: Long,
    items: List<BatchItem>,
    downloaded: Set<String>
): DownloadQueueUpdate {
    val fresh = items.distinctBy { it.key }.filter { item ->
        item.key !in downloaded && entries.none { entry ->
            entry.key == item.key && (entry.status == DlStatus.QUEUED || entry.status == DlStatus.ACTIVE)
        }
    }
    var id = nextId
    val added = fresh.map { item ->
        DlEntry(id++, item, item.label, item.artist, DlStatus.QUEUED)
    }
    val retained = entries.filter { entry -> fresh.none { it.key == entry.key } }
    return DownloadQueueUpdate(retained + added, id, added)
}

fun updateDownloadEntry(
    entries: List<DlEntry>,
    id: Long,
    change: (DlEntry) -> DlEntry
): List<DlEntry> =
    entries.map { entry -> if (entry.id == id) change(entry) else entry }

fun retryFailedDownloads(entries: List<DlEntry>): List<DlEntry> =
    entries.map { entry ->
        if (entry.status == DlStatus.FAILED) entry.copy(status = DlStatus.QUEUED, error = null) else entry
    }

fun clearFinishedDownloads(entries: List<DlEntry>): List<DlEntry> =
    entries.filter { it.status == DlStatus.QUEUED || it.status == DlStatus.ACTIVE }

fun isDirectUrl(url: String): Boolean =
    url.contains("youtube.com/watch") || url.contains("youtu.be/") || url.contains("soundcloud.com/")

fun resolveFound(found: Found): String? =
    if (isDirectUrl(found.url)) found.url
    else searchBestMatches(
        listOf(found.title, found.artist).filter { it.isNotBlank() }.joinToString(" "), 1
    ).firstOrNull()?.url

/** Паузы перед повторами после HTTP 403. */
private val RETRY_403_DELAYS_MS = longArrayOf(1_000, 3_000, 6_000)

/**
 * HTTP 403 от googlevideo обычно временный: повторяем ту же ссылку, и downloadAudio заново получает
 * свежие адреса потоков. Замену ищем только после всех повторов. Остальные ошибки не повторяются.
 */
private fun downloadRetrying403(url: String, dir: File, onProgress: (Float) -> Unit): File {
    var attempt = 0
    while (true) {
        try {
            return downloadAudio(url, dir, onProgress)
        } catch (error: Exception) {
            val forbidden = generateSequence<Throwable>(error) { it.cause }.take(5)
                .any { it.message?.contains("HTTP 403") == true }
            if (!forbidden || attempt >= RETRY_403_DELAYS_MS.size) throw error
            AppLog.error("HTTP 403, retry ${attempt + 1} for $url", error)
            Thread.sleep(RETRY_403_DELAYS_MS[attempt++])
        }
    }
}

/**
 * Качает ссылку; если видео недоступно, ищет на YouTube Music / YouTube по названию и исполнителю.
 * Вызывается на Dispatchers.IO.
 */
fun downloadWithFallback(
    url: String,
    query: String?,
    dir: File,
    onProgress: (Float) -> Unit
): Pair<File, String> {
    try {
        return downloadRetrying403(url, dir, onProgress) to url
    } catch (first: Exception) {
        if (first is kotlinx.coroutines.CancellationException || query.isNullOrBlank()) throw first
        AppLog.error("Initial audio download failed for $url", first)
        val alternatives = try {
            searchBestMatches(query, 6)
        } catch (error: Exception) {
            AppLog.error("Searching replacement audio failed for $query", error)
            emptyList()
        }.filter { it.url != url }
        for (alternative in alternatives) {
            try {
                return downloadRetrying403(alternative.url, dir, onProgress) to alternative.url
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                AppLog.error("Replacement audio download failed for ${alternative.url}", error)
            }
        }
        throw Exception(
            (first.message ?: first.toString()) +
                if (alternatives.isEmpty()) tr(" (замену найти не удалось)")
                else tr(" ({0} замен тоже не скачались)", alternatives.size),
            first
        )
    }
}
