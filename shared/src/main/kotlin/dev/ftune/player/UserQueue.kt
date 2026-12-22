package dev.ftune.player

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File

/** Только то, что пользователь сам добавил в очередь (mediaId = путь к файлу), в порядке проигрывания. */
object UserQueue {
    var ids by mutableStateOf(emptyList<String>())
    fun remove(id: String) {
        if (id in ids) ids = ids - id
    }
}

/** Иконка очереди в углу библиотеки: горит, только когда в очереди есть треки. */
@Composable
fun QueueButton(modifier: Modifier, onPlay: (Boolean) -> Unit, onMove: (Int, Int) -> Unit, onRemove: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val ids = UserQueue.ids
    val lit = ids.isNotEmpty()
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = { open = true },
        enabled = lit,
        modifier = modifier.padding(12.dp).size(48.dp),
        shape = CircleShape,
        color = if (lit) colors.primary else colors.surfaceVariant.copy(alpha = 0.6f),
        shadowElevation = if (lit) 6.dp else 0.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.QueueMusic, tr("Очередь"), tint = if (lit) colors.onPrimary else colors.onSurfaceVariant.copy(alpha = 0.4f))
        }
    }
    if (open && lit) AlertDialog(
        onDismissRequest = { open = false },
        title = { DialogTitle(Icons.Rounded.QueueMusic, tr("Очередь")) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onPlay(false); open = false }) { Text(tr("Играть"), maxLines = 1) }
                    FilledTonalButton(onClick = { onPlay(true); open = false }) { Text(tr("Вперемешку"), maxLines = 1) }
                }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                    items(ids.size) { i ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(File(ids[i]).nameWithoutExtension, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { onMove(i, i - 1) }, modifier = Modifier.size(36.dp), enabled = i > 0) { Icon(Icons.Rounded.KeyboardArrowUp, null) }
                            IconButton(onClick = { onMove(i, i + 1) }, modifier = Modifier.size(36.dp), enabled = i < ids.lastIndex) { Icon(Icons.Rounded.KeyboardArrowDown, null) }
                            IconButton(onClick = { onRemove(ids[i]) }, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.Close, null) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text(tr("Готово")) } }
    )
}
