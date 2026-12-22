package dev.ftune.player

import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun RenamePlaylistDialog(
    oldName: String?,
    name: String,
    onNameChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onRename: (String, String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(Icons.Rounded.Edit, tr("Переименовать плейлист")) },
        text = {
            FtuneTextField(
                value = name,
                onValueChange = onNameChange,
                autoFocus = true,
                singleLine = true,
                modifier = Modifier.trackTextFocus().fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && oldName != null,
                onClick = {
                    oldName?.let { onRename(it, name.trim()) }
                    onDismiss()
                }
            ) { Text(tr("Сохранить")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Отмена")) } }
    )
}

@Composable
fun DeletePlaylistDialog(
    name: String?,
    onDismiss: () -> Unit,
    onDelete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(Icons.Rounded.Delete, tr("Удалить плейлист «{0}»?", name.orEmpty())) },
        text = { Text(tr("Сами треки останутся в библиотеке.")) },
        confirmButton = { TextButton(onClick = onDelete) { Text(tr("Удалить")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Отмена")) } }
    )
}
