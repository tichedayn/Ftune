package dev.ftune.player

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp

/** Панель действий для выбранных треков библиотеки. */
@Composable
internal fun LibrarySelectionToolbar(
    selectedCount: Int,
    activePlaylist: String?,
    onClear: () -> Unit,
    onSelectAll: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onRemoveFromPlaylist: (String) -> Unit,
    onDelete: () -> Unit
) {
    if (selectedCount == 0) return

    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClear) {
                Icon(Icons.Rounded.Close, tr("Отмена"))
            }
            Text(
                tr("Выбрано: {0}", selectedCount),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium
            )
            IconButton(onClick = onSelectAll) {
                Icon(Icons.Rounded.SelectAll, tr("Выбрать все"))
            }
            IconButton(onClick = onAddToPlaylist) {
                Icon(Icons.Rounded.CreateNewFolder, tr("В плейлист"))
            }
            activePlaylist?.let { playlist ->
                TextButton(onClick = { onRemoveFromPlaylist(playlist) }) {
                    Text(tr("Из плейлиста"))
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.Delete, tr("Удалить"))
            }
        }
    }
}

/** Короткие сообщения и ошибки над содержимым экрана. */
@Composable
internal fun ScreenStatusMessage(
    visible: Boolean,
    importing: Boolean,
    info: String?,
    error: String?
) {
    if (!visible || (!importing && info == null && error == null)) return

    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
        if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
        info?.let {
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
            }
        }
        error?.let {
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
            }
        }
    }
}

/** Пустое состояние библиотеки или выбранного плейлиста. */
@Composable
internal fun LibraryEmptyState(
    query: String,
    isMainLibrary: Boolean,
    onClearSearch: () -> Unit,
    onOpenSearch: () -> Unit
) {
    Column(Modifier.padding(horizontal = 20.dp)) {
        if (query.isNotBlank()) {
            Text(
                tr("Ничего не найдено по запросу «{0}»", query.trim()),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onClearSearch) { Text(tr("Сбросить поиск")) }
        } else if (isMainLibrary) {
            Text(
                tr("Пока пусто. Найди музыку во вкладке «Поиск» или вставь ссылку."),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onOpenSearch) { Text(tr("Перейти к поиску")) }
        } else {
            Text(
                tr("В плейлисте пока нет треков. Зажмите трек в библиотеке, чтобы выбрать и добавить."),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
