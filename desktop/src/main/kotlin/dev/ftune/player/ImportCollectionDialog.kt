package dev.ftune.player

import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Диалог импорта коллекции. Сам импорт и выбор файла выполняются вызывающей стороной,
 * поэтому компонент не зависит от Android/desktop API.
 */
@Composable
internal fun ImportCollectionDialog(
    url: String,
    importing: Boolean,
    onUrlChange: (String) -> Unit,
    onPickFile: () -> Unit,
    onImport: (String) -> Unit,
    onDismiss: () -> Unit,
    trackTextModifier: Modifier = Modifier
) {
    AlertDialog(
        onDismissRequest = { if (!importing) onDismiss() },
        title = { DialogTitle(Icons.Rounded.CloudDownload, tr("Импорт плейлиста / канала / файла")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    tr("Вставьте публичную ссылку на плейлист, канал, профиль или отдельный трек (в том числе Яндекс Музыки: плейлисты, «Мне нравится», альбомы). Также можно импортировать M3U, JSON, CSV или TXT. Дальше выберете, куда добавить: в библиотеку или в плейлист.")
                )
                FtuneTextField(
                    value = url,
                    onValueChange = onUrlChange,
                    autoFocus = true,
                    label = { Text(tr("Ссылка на коллекцию")) },
                    singleLine = true,
                    modifier = trackTextModifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = onPickFile,
                    enabled = !importing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(tr("Выбрать файл M3U / JSON / CSV / TXT"))
                }
                if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = url.isNotBlank() && !importing,
                onClick = { onImport(url.trim()) }
            ) { Text(tr("Импортировать")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Закрыть")) }
        }
    )
}
