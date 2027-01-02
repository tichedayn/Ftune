package dev.ftune.player

import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp

/** Панель действий для выбранных треков библиотеки: «квадратик» выделения, удалить и меню «⋮». */
@Composable
internal fun LibrarySelectionToolbar(
    selectedCount: Int,
    allSelected: Boolean,
    allPinned: Boolean,
    activePlaylist: String?,
    onToggleAll: () -> Unit,
    onTogglePin: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onRemoveFromPlaylist: (String) -> Unit,
    onDelete: () -> Unit,
    onQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (selectedCount == 0) return
    var menu by remember { mutableStateOf(false) }

    Surface(tonalElevation = 3.dp, modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // выбраны все — галочка, часть — чёрточка; нажатие выбирает все или снимает выделение
            TriStateCheckbox(
                state = if (allSelected) ToggleableState.On else ToggleableState.Indeterminate,
                onClick = onToggleAll
            )
            Text(
                tr("Выбрано: {0}", selectedCount),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium
            )
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.Delete, tr("Удалить"))
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Rounded.MoreVert, tr("Ещё"))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(tr("В очередь")) },
                        leadingIcon = { Icon(Icons.Rounded.PlaylistPlay, null) },
                        onClick = {
                            menu = false
                            onQueue()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(if (allPinned) tr("Открепить") else tr("Закрепить")) },
                        leadingIcon = { Icon(Icons.Rounded.PushPin, null) },
                        onClick = {
                            menu = false
                            onTogglePin()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(tr("В плейлист…")) },
                        leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, null) },
                        onClick = {
                            menu = false
                            onAddToPlaylist()
                        }
                    )
                    activePlaylist?.let { playlist ->
                        DropdownMenuItem(
                            text = { Text(tr("Из плейлиста")) },
                            leadingIcon = { Icon(Icons.Rounded.PlaylistRemove, null) },
                            onClick = {
                                menu = false
                                onRemoveFromPlaylist(playlist)
                            }
                        )
                    }
                }
            }
        }
    }
}

/** Короткие сообщения и ошибки над содержимым экрана: с крестиком, сами исчезают через несколько секунд. */
@Composable
internal fun ScreenStatusMessage(
    visible: Boolean,
    importing: Boolean,
    info: String?,
    error: String?,
    onDismissInfo: () -> Unit,
    onDismissError: () -> Unit
) {
    if (!visible || (!importing && info == null && error == null)) return

    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
        if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
        info?.let { DismissibleMessage(it, MaterialTheme.colorScheme.primary, onDismissInfo) }
        error?.let { DismissibleMessage(it, MaterialTheme.colorScheme.error, onDismissError) }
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
