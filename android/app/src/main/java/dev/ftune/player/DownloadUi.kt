package dev.ftune.player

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
/** Ведущий элемент строки: чекбокс или индикатор состояния. */
@Composable
fun StatusSlot(status: RowStatus, selected: Boolean, onToggle: () -> Unit, enabled: Boolean = true) {
    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
        when (status) {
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

