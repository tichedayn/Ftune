package dev.ftune.player

import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Диалог добавления выбранных треков в существующий или новый плейлист.
 * Изменение состояния и запись в хранилище остаются в Screen.
 */
@Composable
internal fun AddTracksToPlaylistDialog(
    trackCount: Int,
    playlists: Map<String, Int>,
    newPlaylistName: String,
    onNameChange: (String) -> Unit,
    onAddToPlaylist: (String) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(Icons.Rounded.PlaylistAdd, tr("В плейлист ({0})", trackCount)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (playlists.isNotEmpty()) {
                    Column(
                        Modifier
                            .heightIn(max = 200.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        playlists.forEach { (name, count) ->
                            TextButton(
                                onClick = { onAddToPlaylist(name) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "$name · $count",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = onNameChange,
                    label = { Text(tr("Новый плейлист")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = newPlaylistName.isNotBlank(),
                onClick = { onCreatePlaylist(newPlaylistName.trim()) }
            ) { Text(tr("Создать")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Отмена")) }
        }
    )
}

/** Подтверждение удаления одного трека. */
@Composable
internal fun DeleteTrackConfirmationDialog(
    title: String,
    onDismiss: () -> Unit,
    onDelete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(Icons.Rounded.Delete, tr("Удалить трек?")) },
        text = { Text(title) },
        confirmButton = {
            TextButton(onClick = onDelete) { Text(tr("Удалить")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Отмена")) }
        }
    )
}

/** Подтверждение удаления выбранных треков. */
@Composable
internal fun DeleteTracksConfirmationDialog(
    count: Int,
    onDismiss: () -> Unit,
    onDelete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(Icons.Rounded.Delete, tr("Удалить {0} трек(ов)?", count)) },
        text = {
            Text(tr("Файлы будут удалены с устройства без возможности восстановления."))
        },
        confirmButton = {
            TextButton(onClick = onDelete) { Text(tr("Удалить")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Отмена")) }
        }
    )
}
