package dev.ftune.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayFormat = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale("ru"))
private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")

private fun dayLabel(at: Long): String {
    val date = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return when (date) {
        today -> "Сегодня"
        today.minusDays(1) -> "Вчера"
        else -> date.format(dayFormat)
    }
}

private fun timeLabel(at: Long): String =
    Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalTime().format(timeFormat)

/** Вкладка «История»: что слушали (по дням) и что слушали чаще всего. */
@Composable
fun HistoryTab(
    modifier: Modifier,
    tracks: List<Track>,
    history: List<HistoryEntry>,
    currentId: String?,
    isPlaying: Boolean,
    onPlay: (queue: List<Track>, start: Track) -> Unit,
    onClear: () -> Unit
) {
    var top by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val byBase = remember(tracks) { tracks.associateBy { it.title } }
    // только те прослушивания, чьи файлы ещё есть в библиотеке
    val alive = remember(history, byBase) { history.filter { it.track in byBase } }
    val recent = remember(alive) { alive.asReversed() }
    val ranked = remember(alive) {
        alive.groupingBy { it.track }.eachCount().entries.sortedByDescending { it.value }
    }

    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(selected = !top, onClick = { top = false }, label = { Text(tr("Недавние")) })
            Spacer(Modifier.width(8.dp))
            FilterChip(selected = top, onClick = { top = true }, label = { Text(tr("Чаще всего")) })
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { confirmClear = true }, enabled = history.isNotEmpty()) {
                Icon(Icons.Rounded.DeleteSweep, tr("Очистить историю"))
            }
        }
        Text(
            "Прослушиваний: ${alive.size} · разных треков: ${ranked.size}",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp)
        )

        if (alive.isEmpty()) {
            Text(
                "Пока пусто. Трек попадает в историю, когда он играет дольше пяти секунд.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(20.dp)
            )
        } else if (!top) {
            // очередь воспроизведения: уникальные треки в порядке «от свежих к старым»
            val queue = remember(recent) { recent.mapNotNull { byBase[it.track] }.distinctBy { it.file.absolutePath } }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 8.dp)) {
                var lastLabel = ""
                recent.forEachIndexed { index, e ->
                    val t = byBase[e.track] ?: return@forEachIndexed
                    val label = dayLabel(e.at)
                    if (label != lastLabel) {
                        lastLabel = label
                        item(key = "day_$label") {
                            Text(
                                label,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 2.dp)
                            )
                        }
                    }
                    item(key = "h_${index}_${e.at}") {
                        HistoryRow(
                            track = t,
                            trailing = timeLabel(e.at),
                            isCurrent = t.file.absolutePath == currentId,
                            isPlaying = isPlaying,
                            onClick = { onPlay(queue, t) }
                        )
                    }
                }
            }
        } else {
            val queue = remember(ranked) { ranked.mapNotNull { byBase[it.key] } }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 8.dp)) {
                items(ranked, key = { "top_" + it.key }) { entry ->
                    val t = byBase[entry.key] ?: return@items
                    HistoryRow(
                        track = t,
                        trailing = "×${entry.value}",
                        isCurrent = t.file.absolutePath == currentId,
                        isPlaying = isPlaying,
                        onClick = { onPlay(queue, t) }
                    )
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(tr("Очистить историю?")) },
            text = { Text("Будет удалён список прослушиваний. Сами треки останутся.") },
            confirmButton = {
                TextButton(onClick = {
                    onClear()
                    confirmClear = false
                }) { Text(tr("Очистить")) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(tr("Отмена")) } }
        )
    }
}

@Composable
private fun HistoryRow(
    track: Track,
    trailing: String,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(track.cover, Modifier.size(48.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
            if (track.artist.isNotEmpty()) {
                Text(
                    track.artist,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (isCurrent && isPlaying) {
            Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
        }
        Text(trailing, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
