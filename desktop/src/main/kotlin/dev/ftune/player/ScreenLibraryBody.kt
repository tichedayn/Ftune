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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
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
        val allSelected = shownTracks.isNotEmpty() && shownTracks.all { it.file.absolutePath in libSel }
        val selectedBases = tracks.filter { it.file.absolutePath in libSel }.map { it.file.nameWithoutExtension }
        val allPinned = selectedBases.isNotEmpty() && selectedBases.all { it in pinned }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val wide = maxWidth >= 640.dp
        val trackList: @Composable (Modifier) -> Unit = { listMod ->
        Column(listMod) {
        val listState = rememberLazyListState()
        // Поиск и сортировка закреплены сверху: при прокрутке списка они остаются на месте
        run {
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
                                        Icon(
                                            opt.icon(), null,
                                            Modifier.graphicsLayer(scaleY = if (opt == LibSort.NAME_DESC) -1f else 1f),
                                            tint = if (opt == libSort) MaterialTheme.colorScheme.primary else LocalContentColor.current
                                        )
                                    },
                                    trailingIcon = {
                                        if (opt == libSort) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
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
        Box(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(Modifier.fillMaxSize().padding(end = 10.dp).edgeFade(listState).dragSelect(
                    state = listState,
                    orderedIds = { shownTracks.map { it.file.absolutePath } },
                    keyToId = { it as? String },
                    selection = { libSel },
                    onSelection = { libSel = it }
                ), state = listState, contentPadding = PaddingValues(bottom = 8.dp)) {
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
                                DropdownMenuItem(leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Edit, null) }, 
                                    text = { Text(tr("Переименовать")) },
                                    onClick = {
                                        groupMenu = false
                                        renameText = g
                                        renameGroupDialog = true
                                    }
                                )
                                DropdownMenuItem(leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Image, null) },
                                    text = { Text(tr("Сменить обложку…")) },
                                    onClick = {
                                        groupMenu = false
                                        val picked = pickOpenFile(tr("Выберите картинку для обложки плейлиста"))
                                        if (picked != null) scope.launch {
                                            val err = withContext(Dispatchers.IO) {
                                                try { store.setGroupCover(g, picked); null } catch (e: Exception) { e.message ?: e.toString() }
                                            }
                                            groupCovers = store.groupCovers()
                                            Toaster.show(err ?: tr("Обложка плейлиста изменена"))
                                        }
                                    }
                                )
                                DropdownMenuItem(leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Delete, null) }, 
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
                    pinned = t.file.nameWithoutExtension in pinned,
                    onClick = {
                        if (libSel.isNotEmpty()) {
                            libSel = if (path in libSel) libSel - path else libSel + path
                        } else if (path == currentId) {
                            // повторное нажатие на играющий трек — пауза / продолжить
                            if (isPlaying) player.pause() else player.play()
                        } else {
                            // при поиске играет весь список, а не только найденное
                            val all = if (libQuery.isBlank()) shownTracks
                                else visibleLibraryTracks(tracks, groups, activeGroup, "", libSort, history, pinned)
                            playList(all, all.indexOf(t))
                        }
                    },
                    onLongClick = {}, // зажатие и протяжка обрабатываются в dragSelect списка
                    onPlayNext = {
                        queue.playNext(t.toItem())
                        Toaster.show(tr("Играть следующим: {0}", t.title))
                    },
                    onQueue = { queue.addToQueue(listOf(t.toItem())) },
                    onAddToGroup = {
                        newGroupName = ""
                        groupTargets = listOf(t.title)
                    },
                    onEdit = { editTarget = t },
                    onDelete = { toDelete = t },
                    onTogglePin = {
                        // трек из выделения: закрепляем всё выделенное, иначе только этот трек
                        val bases = if (path in libSel) selectedBases else listOf(t.file.nameWithoutExtension)
                        val unpin = bases.all { it in pinned }
                        store.setPinned(bases, !unpin)
                        pinned = store.pinned()
                        if (path in libSel) libSel = emptySet()
                    }
                )
                }
            }
        }
        VerticalScrollbar(
            adapter = rememberScrollbarAdapter(listState),
            style = LocalScrollbarStyle.current.copy(
                thickness = 10.dp,
                unhoverColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                hoverColor = MaterialTheme.colorScheme.primary
            ),
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
        )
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
        QueueButton(Modifier.align(Alignment.BottomEnd), { queue.playQueue(it) }, { a, b -> queue.moveQueued(a, b) }, { queue.removeQueued(it) })
        LibrarySelectionToolbar(
            selectedCount = libSel.size,
            allSelected = allSelected,
            allPinned = allPinned,
            activePlaylist = activeGroup,
            onQueue = {
                queue.addToQueue(shownTracks.filter { it.file.absolutePath in libSel }.map { it.toItem() })
                libSel = emptySet()
            },
            onToggleAll = {
                libSel = if (allSelected) emptySet() else shownTracks.map { it.file.absolutePath }.toSet()
            },
            onTogglePin = {
                store.setPinned(selectedBases, !allPinned)
                pinned = store.pinned()
                libSel = emptySet()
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
            onDelete = { confirmDeleteSel = true },
            // поверх списка: панель не сдвигает строки под пальцем во время выделения
            modifier = Modifier.align(Alignment.TopCenter)
        )
        }
    }
}
