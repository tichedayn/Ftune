@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.ftune.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Вкладка «Библиотека»: панель выбора, сортировка, список треков. */
@Composable
internal fun ColumnScope.ScreenLibraryBody(s: ScreenState) {
    with(s) {
        val libListState = s.libListState
        val current = s.current
        val visibleTracks = s.visibleTracks
        val shownTracks = s.shownTracks

        // ======================= Вкладка «Библиотека» =======================
        // Стрелка «назад» запоминается при открытии: иначе при нажатии она пропадает сразу, а список
        // под ней, пока экран ещё растворяется, прыгает вверх на высоту кнопки.
        val backShown = remember { tab == 0 && homeOpen }
        // Пока обложка летит на экран плейлиста, composable-ятся только первые строки списка,
        // остальные добавляются после анимации: иначе весь первый кадр уходил на строки.
        var rowsReady by remember { mutableStateOf(!(tab == 0 && homeOpen)) }
        LaunchedEffect(Unit) {
            if (!rowsReady) {
                delay(380)
                rowsReady = true
            }
        }
        BackHandler(enabled = libSel.isNotEmpty()) { libSel = emptySet() }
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
        LazyColumn(Modifier.weight(1f), state = libListState, contentPadding = PaddingValues(bottom = 8.dp)) {
            item {
                // Иконка плейлиста сверху: у «Всей библиотеки» — подборка обложек, у плейлиста — своя или из его треков
                val g = activeGroup
                val headCovers = g?.let { groupCovers[it] }?.let { listOf(it) } ?: rememberRandomCovers(visibleTracks)
                if (backShown) {
                    IconButton(
                        onClick = { homeOpen = false },
                        modifier = Modifier.padding(start = 4.dp)
                    ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Назад")) }
                }
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PlaylistCover(
                        headCovers,
                        Modifier.size(112.dp).sharedCover(LocalSharedNav.current?.key.orEmpty()),
                        corner = 20.dp
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            g ?: tr("Все треки"),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${visibleTracks.size} ${trackWord(visibleTracks.size)}",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            if (!shuffle) toggleShuffle()
                            playList(shownTracks, shownTracks.indices.random())
                        },
                        enabled = shownTracks.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Shuffle, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("Перемешать"), maxLines = 1, softWrap = false, fontSize = 13.sp)
                    }
                    val groupPlaying = currentId != null && playingFrom == g && isPlaying
                    FilledTonalButton(
                        onClick = {
                            if (currentId != null && playingFrom == g) {
                                if (isPlaying) player.pause() else player.play()
                            } else {
                                if (shuffle) toggleShuffle()
                                playList(shownTracks, 0)
                            }
                        },
                        enabled = shownTracks.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(if (groupPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (groupPlaying) tr("Пауза") else tr("Играть"), maxLines = 1, softWrap = false, fontSize = 13.sp)
                    }
                }
            }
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
            item {
                val g = activeGroup
                var groupMenu by remember { mutableStateOf(false) }
                val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
                // Меню плейлиста — по зажатию заголовка (кнопки «⋮» больше нет)
                Box(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp)
                        .pressAndHold(
                            onLongClick = if (g != null) {
                                {
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    groupMenu = true
                                }
                            } else null,
                            onClick = {}
                        )
                ) {
                    Text(
                        (g ?: tr("Все треки")) + (if (libQuery.isNotBlank()) tr(" · {0} из {1}", shownTracks.size, visibleTracks.size) else " · ${visibleTracks.size}"),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                    if (g != null) {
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
                                    text = { Text(tr("Сменить обложку…")) },
                                    onClick = {
                                        groupMenu = false
                                        pickCoverLauncher.launch("image/*")
                                    }
                                )
                                if (groupCovers.containsKey(g)) {
                                    DropdownMenuItem(
                                        text = { Text(tr("Сбросить обложку")) },
                                        onClick = {
                                            groupMenu = false
                                            store.clearGroupCover(g)
                                            groupCovers = store.groupCovers()
                                        }
                                    )
                                }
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
            items(if (rowsReady) shownTracks else shownTracks.take(4), key = { it.file.absolutePath }, contentType = { "track" }) { t ->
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
                        android.widget.Toast.makeText(
                            ctx, tr("Играть следующим: {0}", t.title), android.widget.Toast.LENGTH_SHORT
                        ).show()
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
}
