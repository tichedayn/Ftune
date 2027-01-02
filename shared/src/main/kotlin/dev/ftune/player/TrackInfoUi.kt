package dev.ftune.player

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import java.io.File

/** Пункт меню «О треке»: файл, источник и идентификаторы. Текст можно выделить и скопировать. */
@Composable
internal fun TrackInfoItem(file: File) {
    var open by remember { mutableStateOf(false) }
    DropdownMenuItem(leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Info, null) }, text = { Text(tr("О треке")) }, onClick = { open = true })
    if (open) {
        val info = sourceInfo(file)
        val url = info?.optString("url").orEmpty()
        val rows = listOf(
            "Название" to file.nameWithoutExtension,
            "Название в источнике" to info?.optString("title").orEmpty(),
            "Автор в источнике" to info?.optString("uploader").orEmpty(),
            "Ссылка" to url,
            "Ссылка импорта" to info?.optString("importUrl").orEmpty(),
            "Источник импорта" to info?.optString("importSource").orEmpty(),
            "Название в импорте" to info?.optString("importTitle").orEmpty(),
            "ID видео" to videoId(url),
            "Формат" to file.extension.uppercase(),
            "Размер" to formatSize(file.length()),
            "Изменён" to java.text.DateFormat.getDateTimeInstance().format(java.util.Date(file.lastModified())),
            "Файл" to file.absolutePath
        )
        AlertDialog(
            onDismissRequest = { open = false },
            title = { DialogTitle(Icons.Rounded.Info, tr("О треке")) },
            text = {
                SelectionContainer {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        rows.filter { it.second.isNotEmpty() }.forEach { (name, value) -> Text(tr(name) + ": " + value) }
                        if (info == null) Text(tr("Источник не сохранён: трек добавлен или скачан раньше"))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text(tr("Закрыть")) } }
        )
    }
}
