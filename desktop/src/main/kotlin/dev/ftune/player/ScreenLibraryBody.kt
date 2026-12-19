@file:OptIn(
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package dev.ftune.player

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.key
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.ExperimentalComposeUiApi

/** Вкладка «Библиотека»: панель выбора, сортировка, список треков. */
@Composable
internal fun ColumnScope.ScreenLibraryBody(s: ScreenState) {
    with(s) {
        val visibleTracks = s.visibleTracks
        val shownTracks = s.shownTracks

        // ======================= Вкладка «Библиотека» =======================
        LibrarySelectionToolbar(
            selectedCount = libSel.size,
            activePlaylist = activeGroup,
            onClear = { libSel = emptySet() },
            onSelectAll = {
                libSel = shownTracks.map { it.file.absolutePath }.toSet()
            },
            onAddToPlaylist = {
                newGroupName = ""
                groupTargets = tracks.filter { it.file.absolutePath in libSel }.map { it.title }
            },
            onRemoveFromPlaylist = { playlist ->
                store.removeFromGroup(
                    playlist,
                    tracks.filter { it.file.absolutePath in libSel }.map { it.title }
                )
                groups = store.groups()
                libSel = emptySet()
            },
            onDelete = { confirmDeleteSel = true }
        )
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val wide = maxWidth >= 640.dp
        val trackList: @Composable (Modifier) -> Unit = { listMod ->
        LazyColumn(listMod, contentPadding = PaddingValues(bottom = 8.dp)) {
            item {
                var sortMenu by remember { mutableStateOf(false) }
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompactSearchField(
                        value = libQuery,
                        onValueChange = { libQuery = it },
                        placeholder = tr("Поиск по названию и исполнителю"),
                        modifier = Modifier.weight(1f)
                    )
                    Box {
                        IconButton(onClick = { sortMenu = true }) {
                            Icon(Icons.Rounded.Sort, tr("Сортировка"))
                        }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            LibSort.values().forEach { opt ->
                                DropdownMenuItem(
                                    text = { Text(opt.label) },
                                    leadingIcon = {
                                        if (opt == libSort) Icon(Icons.Rounded.Check, null)
                                        else Spacer(Modifier.size(24.dp))
                                    },
                                    onClick = {
                                        libSort = opt
                                        store.librarySort = opt.id
                                        sortMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
                Text(
                    tr("Сортировка: {0}", libSort.label),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, top = 2.dp)
                )
            }
            if (!wide) item {
                val g = activeGroup
                var groupMenu by remember { mutableStateOf(false) }
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp)
                        .onSecondaryClick { if (g != null) groupMenu = true },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        (g ?: tr("Все треки")) + (if (libQuery.isNotBlank()) tr(" · {0} из {1}", shownTracks.size, visibleTracks.size) else " · ${visibleTracks.size}"),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                    if (g != null) {
                        Box {
                            DropdownMenu(expanded = groupMenu, onDismissRequest = { groupMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text(tr("Переименовать")) },
                                    onClick = {
                                        groupMenu = false
                                        renameText = g
                                        renameGroupDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(tr("Удалить плейлист")) },
                                    onClick = {
                                        groupMenu = false
                                        deleteGroupDialog = true
                                    }
                                )
                            }
                        }
                    }
                }
            }
            if (shownTracks.isEmpty()) {
                item {
                    LibraryEmptyState(
                        query = libQuery,
                        isMainLibrary = activeGroup == null,
                        onClearSearch = { libQuery = "" },
                        onOpenSearch = openSearch
                    )
                }
            }
            items(shownTracks, key = { it.file.absolutePath }) { t ->
                val path = t.file.absolutePath
                androidx.compose.foundation.text.selection.DisableSelection {
                TrackRow(
                    track = t,
                    isCurrent = path == currentId,
                    isPlaying = isPlaying,
                    selectionMode = libSel.isNotEmpty(),
                    checked = path in libSel,
                    onClick = {
                        if (libSel.isNotEmpty()) {
                            libSel = if (path in libSel) libSel - path else libSel + path
                        } else if (path == currentId) {
                            // повторное нажатие на играющий трек — пауза / продолжить
                            if (isPlaying) player.pause() else player.play()
                        } else {
                            playList(shownTracks, shownTracks.indexOf(t))
                        }
                    },
                    onLongClick = { libSel = libSel + path },
                    onPlayNext = {
                        queue.playNext(t.toItem())
                        Toaster.show(tr("Играть следующим: {0}", t.title))
                    },
                    onAddToGroup = {
                        newGroupName = ""
                        groupTargets = listOf(t.title)
                    },
                    onEdit = { editTarget = t },
                    onDelete = { toDelete = t }
                )
                }
            }
        }
        }
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                LibraryInfoPane(
                    modifier = Modifier.fillMaxHeight(),
                    title = activeGroup ?: tr("Все треки"),
                    subtitle = if (activeGroup == null) tr("Ваша библиотека") else tr("Плейлист"),
                    count = visibleTracks.size,
                    covers = rememberRandomCovers(visibleTracks),
                    canPlay = shownTracks.isNotEmpty(),
                    playing = currentId != null && playingFrom == activeGroup && isPlaying,
                    onShuffle = {
                        if (!shuffle) toggleShuffle()
                        playList(shownTracks, shownTracks.indices.random())
                    },
                    onPlay = {
                        if (currentId != null && playingFrom == activeGroup) {
                            if (isPlaying) player.pause() else player.play()
                        } else {
                            if (shuffle) toggleShuffle()
                            playList(shownTracks, 0)
                        }
                    },
                    onBack = if (tab == 0 && homeOpen) ({ homeOpen = false })
                        else if (activeGroup != null) ({ activeGroup = null; libSel = emptySet() }) else null,
                    onRename = activeGroup?.let { g -> { renameText = g; renameGroupDialog = true } },
                    onDelete = activeGroup?.let { { deleteGroupDialog = true } },
                    customCover = activeGroup?.let { groupCovers[it] },
                    onChangeCover = activeGroup?.let { g ->
                        {
                            val picked = pickOpenFile(tr("Выберите картинку для обложки плейлиста"))
                            if (picked != null) {
                                scope.launch {
                                    val err = withContext(Dispatchers.IO) {
                                        try { store.setGroupCover(g, picked); null } catch (e: Exception) { e.message ?: e.toString() }
                                    }
                                    groupCovers = store.groupCovers()
                                    Toaster.show(err ?: tr("Обложка плейлиста изменена"))
                                }
                            }
                        }
                    },
                    onResetCover = activeGroup?.let { g ->
                        {
                            store.clearGroupCover(g)
                            groupCovers = store.groupCovers()
                        }
                    }
                )
                trackList(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            trackList(Modifier.fillMaxSize())
        }
        }
    }
}
