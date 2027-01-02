package dev.ftune.player

import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Главный экран: свои плейлисты. */
@Composable
fun HomeTab(
    modifier: Modifier,
    tracks: List<Track>,
    playlists: Map<String, List<String>>,
    /** Свои обложки плейлистов (имя -> файл). */
    customCovers: Map<String, java.io.File> = emptyMap(),
    onOpenPlaylist: (String?) -> Unit,
    onPlayPlaylist: (String?) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (String) -> Unit,
    onChangeCover: (String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    /** Есть ли сейчас выбранный трек в плеере. */
    hasCurrent: Boolean = false,
    /** Откуда играет плеер: имя плейлиста или null — вся библиотека. */
    playingFrom: String? = null,
    isPlaying: Boolean = false
) {
    var createDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    // Пока главная на экране и ничего не происходит, обложки треков декодируются заранее
    LaunchedEffect(tracks.size) {
        kotlinx.coroutines.delay(500)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            tracks.mapNotNull { it.cover }.take(30).forEach { CoverCache.load(CoverCache.key(it, 512), it, 512) }
        }
    }
    val playlistNames = remember(playlists) { playlists.keys.toList() }

    LazyColumn(modifier, contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    tr("Мои плейлисты"),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                TextButton(onClick = {
                    newName = ""
                    createDialog = true
                }) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(tr("Создать"))
                }
            }
        }
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    PlaylistCard(
                        name = tr("Вся библиотека"),
                        sharedKey = SharedNav.ALL,
                        count = tracks.size,
                        covers = rememberRandomCovers(tracks),
                        onOpen = { onOpenPlaylist(null) },
                        onPlay = { onPlayPlaylist(null) },
                        playing = hasCurrent && playingFrom == null && isPlaying
                    )
                }
                items(playlistNames, key = { it }) { name ->
                    // фильтрация треков плейлиста — один раз на изменение данных, а не на каждую перекомпоновку
                    val inside = remember(tracks, playlists[name]) {
                        val bases = playlists[name]?.toSet() ?: emptySet()
                        tracks.filter { it.title in bases }
                    }
                    PlaylistCard(
                        name = name,
                        sharedKey = name,
                        count = inside.size,
                        covers = customCovers[name]?.let { listOf(it) } ?: rememberRandomCovers(inside),
                        onOpen = { onOpenPlaylist(name) },
                        onRename = { onRenamePlaylist(name) },
                        onDelete = { onDeletePlaylist(name) },
                        onChangeCover = { onChangeCover(name) },
                        onPlay = { onPlayPlaylist(name) },
                        playing = hasCurrent && playingFrom == name && isPlaying
                    )
                }
            }
        }
        if (playlists.isEmpty()) {
            item {
                Text(
                    tr("Плейлистов пока нет. Создайте плейлист или добавьте трек через меню ⋮ в библиотеке."),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
            }
        }

    }

    if (createDialog) {
        AlertDialog(
            onDismissRequest = { createDialog = false },
            title = { DialogTitle(Icons.Rounded.PlaylistAdd, tr("Новый плейлист")) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(tr("Название")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        onCreatePlaylist(newName.trim())
                        createDialog = false
                    }
                ) { Text(tr("Создать")) }
            },
            dismissButton = { TextButton(onClick = { createDialog = false }) { Text(tr("Отмена")) } }
        )
    }
}

/** Окно загрузок: текущая загрузка, очередь, готовые и ошибки. Открывается кнопкой в шапке. */
@Composable
fun DownloadsPanel(
    modifier: Modifier,
    downloads: List<DlEntry>,
    activeProgress: Float,
    onStopDownloads: () -> Unit,
    onRetry: (Long) -> Unit,
    onRetryFailed: () -> Unit,
    onFindInSearch: (DlEntry) -> Unit,
    onDismiss: (Long) -> Unit,
    onClearFinished: () -> Unit,
    onGoSearch: () -> Unit,
    onClose: () -> Unit
) {
    val active = downloads.firstOrNull { it.status == DlStatus.ACTIVE }
    val queued = downloads.count { it.status == DlStatus.QUEUED }
    val done = downloads.count { it.status == DlStatus.DONE }
    val failed = downloads.count { it.status == DlStatus.FAILED }
    // в порядке добавления, сверху вниз: ошибочные стоят на своих местах среди скачанных
    val finished = downloads.filter { it.status == DlStatus.DONE || it.status == DlStatus.FAILED }
        .sortedBy { it.id }

    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, tr("Закрыть")) }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
            // ---------------- Окно загрузок ----------------
            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        tr("Загрузки"),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row {
                        if (failed > 0) {
                            TextButton(onClick = onRetryFailed) {
                                Text(tr("Повторить ошибочные ({0})", failed))
                            }
                        }
                        if (finished.isNotEmpty()) {
                            TextButton(onClick = onClearFinished) { Text(tr("Очистить")) }
                        }
                    }
                }
            }
            item {
                Card(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        if (downloads.isEmpty()) {
                            Text(
                                tr("Загрузок пока нет. Найдите трек в поиске или вставьте ссылку."),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(onClick = onGoSearch) { Text(tr("Перейти к поиску")) }
                        } else {
                            Text(
                                tr("Скачивается: {0} · в очереди: {1} · ", if (active != null) 1 else 0, queued) +
                                        tr("готово: {0} · ошибок: {1}", done, failed),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (active != null) {
                                Spacer(Modifier.height(10.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            active.title,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (active.artist.isNotBlank()) {
                                            Text(
                                                active.artist,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Text("${activeProgress.toInt()}%", fontSize = 13.sp)
                                }
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { (activeProgress / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (active != null || queued > 0) {
                                TextButton(onClick = onStopDownloads) { Text(tr("Остановить всё")) }
                            }
                        }
                    }
                }
            }
            items(downloads.filter { it.status == DlStatus.QUEUED }, key = { "q_" + it.id }) { e ->
                DownloadRow(e, onRetry, onFindInSearch, onDismiss)
            }
            items(finished, key = { "f_" + it.id }) { e ->
                DownloadRow(e, onRetry, onFindInSearch, onDismiss)
            }
        }
    }
}

/** До 4 случайных обложек из треков плейлиста; набор не меняется, пока не изменится состав. */
@Composable
fun rememberRandomCovers(list: List<Track>): List<java.io.File> =
    remember(list.size, list.firstOrNull()?.file, list.lastOrNull()?.file) {
        CoverPick.pick(list.mapNotNull { it.cover })
    }

/**
 * Иконка плейлиста из обложек его треков:
 * 1 — одна обложка на весь квадрат; 2 — две вертикальные половины;
 * 3 — одна большая слева и две справа; 4 и больше — сетка 2x2.
 */
@Composable
fun PlaylistCover(
    covers: List<java.io.File>,
    modifier: Modifier = Modifier.size(140.dp),
    corner: androidx.compose.ui.unit.Dp = 16.dp
) {
    val shown = covers.take(4)
    if (shown.size <= 1) {
        Cover(shown.firstOrNull(), modifier, corner = corner, iconSize = 48.dp, maxSide = 256)
        return
    }
    val gap = 2.dp
    Box(modifier.clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.surface)) {
        when (shown.size) {
            2 -> Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (f in shown) Cover(f, Modifier.weight(1f).fillMaxHeight(), corner = 0.dp, iconSize = 28.dp)
            }
            3 -> Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                Cover(shown[0], Modifier.weight(1f).fillMaxHeight(), corner = 0.dp, iconSize = 28.dp, maxSide = 256)
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    Cover(shown[1], Modifier.weight(1f).fillMaxWidth(), corner = 0.dp, iconSize = 24.dp, maxSide = 256)
                    Cover(shown[2], Modifier.weight(1f).fillMaxWidth(), corner = 0.dp, iconSize = 24.dp, maxSide = 256)
                }
            }
            else -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                for (r in 0..1) {
                    Row(
                        Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(gap)
                    ) {
                        for (c in 0..1) {
                            Cover(shown[r * 2 + c], Modifier.weight(1f).fillMaxHeight(), corner = 0.dp, iconSize = 24.dp, maxSide = 256)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistCard(
    name: String,
    sharedKey: String,
    count: Int,
    covers: List<java.io.File>,
    onOpen: () -> Unit,
    onRename: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onChangeCover: (() -> Unit)? = null,
    onPlay: () -> Unit,
    playing: Boolean = false
) {
    var menu by remember { mutableStateOf(false) }
    // после нажатия на карточку кнопка «Играть» гаснет сразу, пока обложка летит на экран плейлиста
    var opening by remember { mutableStateOf(false) }
    // Пока идёт переход (обложка летит обратно с экрана плейлиста), кнопка скрыта и проявляется
    // только когда карточка встала на место: раньше она появлялась сразу и мелькала на лету.
    val navTransition = LocalSharedNav.current?.visibility?.transition
    val settled = navTransition == null ||
        (navTransition.currentState == androidx.compose.animation.EnterExitState.Visible &&
            navTransition.targetState == androidx.compose.animation.EnterExitState.Visible)
    val showPlay = settled && !opening
    val playAlpha by androidx.compose.animation.core.animateFloatAsState(
        if (showPlay) 1f else 0f,
        androidx.compose.animation.core.tween(if (showPlay) 160 else 60),
        label = "pl-play-alpha"
    )
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    // Меню плейлиста — по зажатию карточки (кнопки «⋮» больше нет)
    Column(
        Modifier.width(140.dp).clip(RoundedCornerShape(16.dp)).pressAndHold(
            onLongClick = if (onRename != null && onDelete != null) {
                {
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    menu = true
                }
            } else null,
            onClick = { opening = true; onOpen() }
        )
    ) {
        Box {
            PlaylistCover(covers, Modifier.size(140.dp).sharedCover(sharedKey))
            if (onRename != null && onDelete != null) {
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Edit, null) }, text = { Text(tr("Переименовать")) }, onClick = { menu = false; onRename() })
                    if (onChangeCover != null) DropdownMenuItem(leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Image, null) }, text = { Text(tr("Сменить обложку…")) }, onClick = { menu = false; onChangeCover() })
                    DropdownMenuItem(leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Delete, null) }, text = { Text(tr("Удалить плейлист")) }, onClick = { menu = false; onDelete() })
                }
            }
            FilledIconButton(
                onClick = onPlay,
                enabled = count > 0 && showPlay,
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(40.dp).alpha(playAlpha)
            ) {
                PlayPauseIcon(playing, 22.dp)
            }
        }
        Text(
            name,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontWeight = FontWeight.SemiBold,
            // подписи внутри скругления карточки: иначе угол clip(16.dp) срезает нижний левый край текста
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 6.dp)
        )
        Text(
            "$count ${trackWord(count)}",
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
        )
    }
}

fun trackWord(n: Int): String {
    val m100 = n % 100
    val m10 = n % 10
    return when {
        m100 in 11..14 -> tr("треков")
        m10 == 1 -> tr("трек")
        m10 in 2..4 -> tr("трека")
        else -> tr("треков")
    }
}

@Composable
private fun DownloadRow(
    e: DlEntry,
    onRetry: (Long) -> Unit,
    onFindInSearch: (DlEntry) -> Unit,
    onDismiss: (Long) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(Modifier.size(28.dp).padding(top = 2.dp), contentAlignment = Alignment.Center) {
            when (e.status) {
                DlStatus.DONE -> Icon(
                    Icons.Rounded.CheckCircle, tr("Скачано"),
                    tint = MaterialTheme.colorScheme.primary
                )
                DlStatus.FAILED -> Icon(
                    Icons.Rounded.ErrorOutline, tr("Ошибка"),
                    tint = MaterialTheme.colorScheme.error
                )
                else -> Icon(
                    Icons.Rounded.Schedule, tr("В очереди"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(e.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
            if (e.artist.isNotBlank()) {
                Text(
                    e.artist,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (e.status == DlStatus.QUEUED) {
                Text(tr("В очереди"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (e.status == DlStatus.FAILED) {
                Text(
                    e.error ?: tr("Не удалось скачать"),
                    fontSize = 12.sp,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.error
                )
                Row {
                    if (e.searchQuery.isNotBlank()) {
                        TextButton(onClick = { onFindInSearch(e) }) {
                            Icon(Icons.Rounded.Search, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Найти в поиске"))
                        }
                    }
                    TextButton(onClick = { onRetry(e.id) }) {
                        Icon(Icons.Rounded.Refresh, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("Повторить"))
                    }
                }
            }
        }
        IconButton(onClick = { onDismiss(e.id) }) {
            Icon(Icons.Rounded.Close, tr("Убрать"), Modifier.size(20.dp))
        }
    }
}

/**
 * Выбор, куда импортировать: в общую библиотеку или в плейлист (существующий или новый).
 * onChoose(null) — в библиотеку, onChoose(имя) — в плейлист.
 */
@Composable
fun ImportDestinationDialog(
    playlists: List<String>,
    onChoose: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(Icons.Rounded.Download, tr("Куда импортировать?")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { onChoose(null) }, modifier = Modifier.fillMaxWidth()) {
                    Text(tr("В библиотеку"))
                }
                if (playlists.isNotEmpty()) {
                    Text(
                        tr("или в плейлист:"),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState())) {
                        playlists.forEach { p ->
                            TextButton(
                                onClick = { onChoose(p) },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(p, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                }
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(tr("Новый плейлист")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = newName.isNotBlank(),
                onClick = { onChoose(newName.trim()) }
            ) { Text(tr("Создать и импортировать")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Отмена")) } }
    )
}