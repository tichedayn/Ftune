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

