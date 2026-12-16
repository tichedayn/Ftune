package dev.ftune.player

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ftune.player.importer.PlaylistTrack
import java.io.File

/** Состояние строки в списке результатов / плейлиста. DONE определяется по библиотеке. */
enum class RowStatus { NONE, QUEUED, ACTIVE, DONE, FAILED }

/** Элемент пакетной загрузки: либо результат поиска (found), либо трек плейлиста (track). */
data class BatchItem(
    val key: String,
    val label: String,
    val artist: String,
    val found: Found?,
    val track: PlaylistTrack?,
    /** Плейлист, в который добавить трек после скачивания (null — только в библиотеку). */
    val playlist: String? = null
)

enum class DlStatus { QUEUED, ACTIVE, DONE, FAILED }

/** Запись в окне загрузок на главном экране. */
data class DlEntry(
    val id: Long,
    val item: BatchItem,
    val title: String,
    val artist: String,
    val status: DlStatus,
    val error: String? = null
) {
    val key: String get() = item.key

    /** Запрос для ручного поиска; пусто, если известна только ссылка. */
    val searchQuery: String
        get() = listOf(title, artist).filter { it.isNotBlank() && !it.startsWith("http") }.joinToString(" ")
}

fun isDirectUrl(u: String): Boolean =
    u.contains("youtube.com/watch") || u.contains("youtu.be/") || u.contains("soundcloud.com/")

/** Блокирующий вызов — запускать на Dispatchers.IO. Для не-YouTube ссылок ищет лучшее совпадение. */
fun resolveFound(f: Found): String? =
    if (isDirectUrl(f.url)) f.url
    else searchBestMatches(
        listOf(f.title, f.artist).filter { it.isNotBlank() }.joinToString(" "), 1
    ).firstOrNull()?.url

/** Ведущий элемент строки: чекбокс или индикатор состояния. */
@Composable
fun StatusSlot(status: RowStatus, selected: Boolean, onToggle: () -> Unit, enabled: Boolean = true) {
    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
        androidx.compose.animation.AnimatedContent(
            targetState = status,
            contentAlignment = Alignment.Center,
            transitionSpec = {
                (fadeIn(tween(220)) + scaleIn(tween(320, easing = FastOutSlowInEasing), initialScale = 0.3f)) togetherWith
                    (fadeOut(tween(140)) + scaleOut(tween(200), targetScale = 0.3f))
            }
        ) { shown ->
        when (shown) {
            RowStatus.DONE -> Icon(
                Icons.Rounded.CheckCircle, tr("Скачано"),
                tint = MaterialTheme.colorScheme.primary
            )
            RowStatus.ACTIVE -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            RowStatus.QUEUED -> Icon(
                Icons.Rounded.Schedule, tr("В очереди"),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            RowStatus.FAILED -> Checkbox(
                checked = selected,
                onCheckedChange = { onToggle() },
                enabled = enabled,
                colors = CheckboxDefaults.colors(
                    checkedColor = MaterialTheme.colorScheme.error,
                    uncheckedColor = MaterialTheme.colorScheme.error
                )
            )
            RowStatus.NONE -> Checkbox(
                checked = selected,
                onCheckedChange = { onToggle() },
                enabled = enabled
            )
        }
        }
    }
}

@Composable
fun SelectionBar(count: Int, onDownload: () -> Unit, onClear: () -> Unit) {
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(tr("Выбрано: {0}", count), style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onClear) { Text(tr("Сбросить")) }
                Button(onClick = onDownload) {
                    Icon(Icons.Rounded.Download, null)
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Скачать ({0})", count))
                }
            }
        }
    }
}

/**
 * Качает ссылку; если видео недоступно («not playable»: удалено, закрыто, возрастное, региональное),
 * ищет на YouTube Music / YouTube по названию и исполнителю и пробует до 6 альтернатив.
 * Возвращает файл и ссылку, которая реально скачалась. Блокирующий вызов — на Dispatchers.IO.
 */
fun downloadWithFallback(
    u: String,
    query: String?,
    dir: File,
    onProgress: (Float) -> Unit
): Pair<File, String> {
    try {
        return downloadAudio(u, dir, onProgress) to u
    } catch (first: Exception) {
        if (query.isNullOrBlank()) throw first
        val alternatives = try {
            searchBestMatches(query, 6)
        } catch (_: Exception) {
            emptyList()
        }.filter { it.url != u }
        for (a in alternatives) {
            try {
                return downloadAudio(a.url, dir, onProgress) to a.url
            } catch (_: Exception) {
            }
        }
        throw Exception(
            (first.message ?: first.toString()) +
                    if (alternatives.isEmpty()) tr(" (замену найти не удалось)")
                    else tr(" ({0} замен тоже не скачались)", alternatives.size)
        )
    }
}
