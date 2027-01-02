@file:OptIn(
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)

package dev.ftune.player

import androidx.compose.material.icons.rounded.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.graphicsLayer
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
        // Пока обложка летит на экран плейлиста, composable-ятся только строки, которые влезают на экран,
        // остальные добавляются после анимации: иначе весь первый кадр уходил на строки. Строк берётся
        // с запасом по высоте экрана: при четырёх низ списка был пустым и треки «догружались» на глазах.
        val firstRows = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp / 64 + 1
        var rowsReady by remember { mutableStateOf(!(tab == 0 && homeOpen)) }
        LaunchedEffect(Unit) {
            if (!rowsReady) {
                delay(380)
                rowsReady = true
            }
        }
        // Пока идёт поиск, шапка плейлиста свёрнута, а поле стоит у верха списка: клавиатура сжимает
        // список, и с шапкой поле уезжало за пределы видимой области.
        // Библиотека и плейлист всегда открываются сверху, а не там, где их оставили
        LaunchedEffect(activeGroup) { libListState.scrollToItem(0) }
        var searchFocused by remember { mutableStateOf(false) }
        val searching = searchFocused || libQuery.isNotBlank()
        val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
        LaunchedEffect(searching, libQuery) {
            if (searching) libListState.scrollToItem(0)
        }
        BackHandler(enabled = searching) {
            libQuery = ""
            focusManager.clearFocus()
        }
        BackHandler(enabled = libSel.isNotEmpty()) { libSel = emptySet() }
        val allSelected = shownTracks.isNotEmpty() && shownTracks.all { it.file.absolutePath in libSel }
        val selectedBases = tracks.filter { it.file.absolutePath in libSel }.map { it.file.nameWithoutExtension }
        val allPinned = selectedBases.isNotEmpty() && selectedBases.all { it in pinned }
        Box(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(Modifier.fillMaxSize().edgeFade(libListState).dragSelect(
                    state = libListState,
                    orderedIds = { shownTracks.map { it.file.absolutePath } },
                    keyToId = { it as? String },
                    selection = { libSel },
                    onSelection = { libSel = it }
                ), state = libListState, contentPadding = PaddingValues(bottom = 72.dp)) {
            item(key = "library-head") {
                if (!searching) {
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
                            PlayPauseIcon(groupPlaying, 18.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(if (groupPlaying) tr("Пауза") else tr("Играть"), maxLines = 1, softWrap = false, fontSize = 13.sp)
                        }
                    }
                }
            }
            // Поиск и сортировка прикреплены к верху списка: при прокрутке остаются на экране вместе со списком
            stickyHeader(key = "library-search") {
              Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
                var sortMenu by remember { mutableStateOf(false) }
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompactSearchField(
                        value = libQuery,
                        onValueChange = { libQuery = it },
                        placeholder = tr("Поиск по названию и исполнителю"),
                        modifier = Modifier.weight(1f),
                        onFocusChange = { searchFocused = it }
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
                    modifier = Modifier.padding(start = 20.dp, top = 2.dp, bottom = 4.dp)
                )
              }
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
                                        pickCoverLauncher.launch("image/*")
                                    }
                                )
                                if (groupCovers.containsKey(g)) {
                                    DropdownMenuItem(leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.HideImage, null) }, 
                                        text = { Text(tr("Сбросить обложку")) },
                                        onClick = {
                                            groupMenu = false
                                            store.clearGroupCover(g)
                                            groupCovers = store.groupCovers()
                                        }
                                    )
                                }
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
            items(if (rowsReady) shownTracks else shownTracks.take(firstRows), key = { it.file.absolutePath }, contentType = { "track" }) { t ->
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
                            val all = if (libQuery.isBlank()) shownTracks
                                else visibleLibraryTracks(tracks, groups, activeGroup, "", libSort, history, pinned)
                            playList(all, all.indexOf(t))
                        }
                    },
                    onLongClick = {}, // зажатие и протяжка обрабатываются в dragSelect списка
                    onPlayNext = {
                        queue.playNext(t.toItem())
                        android.widget.Toast.makeText(
                            ctx, tr("Играть следующим: {0}", t.title), android.widget.Toast.LENGTH_SHORT
                        ).show()
                    },
                    onQueue = { queue.addToQueue(listOf(t.toItem())) },
                    onAddToGroup = {
                        newGroupName = ""
                        groupTargets = listOf(t.title)
                    },
                    onEdit = { editTarget = t },
                    onDelete = { toDelete = t },
                    onTogglePin = {
                        val base = t.file.nameWithoutExtension
                        store.setPinned(listOf(base), base !in pinned)
                        pinned = store.pinned()
                    }
                )
                }
            }
        }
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
        QueueButton(Modifier.align(Alignment.BottomEnd), { queue.playQueue(it) }, { a, b -> queue.moveQueued(a, b) }, { queue.removeQueued(it) })
        }
    }
}
