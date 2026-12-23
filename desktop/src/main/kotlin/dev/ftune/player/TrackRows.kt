package dev.ftune.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.animation.fadeOut
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ftune.player.importer.PlaylistImportManager
import dev.ftune.player.importer.PlaylistExtractor
import dev.ftune.player.importer.YandexMusicExtractor
import dev.ftune.player.importer.PlaylistTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.Page
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ====================== Интерфейс ======================

@Composable
fun ResultRow(
    f: Found,
    enabled: Boolean,
    onClick: () -> Unit,
    status: RowStatus = RowStatus.NONE,
    selected: Boolean = false,
    onToggle: (() -> Unit)? = null,
    onDownload: (() -> Unit)? = null
) {
    Row(
        Modifier.fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = enabled && status != RowStatus.DONE, onClick = onClick)
            .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onToggle != null) {
            StatusSlot(status, selected, onToggle, enabled)
            Spacer(Modifier.width(4.dp))
        }
        Box(
            Modifier.size(width = 96.dp, height = 54.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = f.thumb,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                f.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                fontSize = 14.sp
            )
            val sub = listOf(
                f.artist,
                if (f.durationSec > 0) fmt(f.durationSec * 1000) else ""
            ).filter { it.isNotEmpty() }.joinToString(" · ")
            if (sub.isNotEmpty()) {
                Text(
                    sub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (status != RowStatus.DONE) {
            IconButton(enabled = enabled, onClick = onDownload ?: onClick) {
                Icon(Icons.Rounded.Download, tr("Скачать"))
            }
        } else {
            Spacer(Modifier.width(8.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(
    track: Track,
    isCurrent: Boolean,
    isPlaying: Boolean,
    selectionMode: Boolean,
    checked: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onPlayNext: () -> Unit,
    onQueue: (() -> Unit)? = null,
    onAddToGroup: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    pinned: Boolean = false,
    onTogglePin: (() -> Unit)? = null
) {
    var menu by remember { mutableStateOf(false) }
    // Меню по правой кнопке мыши открывается прямо у курсора и работает и в режиме выделения
    var ctx by remember { mutableStateOf(false) }
    var ctxOffset by remember { mutableStateOf(androidx.compose.ui.unit.DpOffset.Zero) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val menuItems: @Composable () -> Unit = {
        val close = { menu = false; ctx = false }
        val location = @Composable {
            DropdownMenuItem(
                text = { Text(tr("Открыть расположение")) },
                leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) },
                onClick = {
                    close()
                    revealInFolder(track.file)
                }
            )
        }
        DropdownMenuItem(
            text = { Text(tr("Играть следующим")) },
            leadingIcon = { Icon(Icons.Rounded.SkipNext, null) },
            onClick = {
                close()
                onPlayNext()
            }
        )
        onQueue?.let { add ->
            DropdownMenuItem(
                text = { Text(tr("В очередь")) },
                leadingIcon = { Icon(Icons.Rounded.AddToQueue, null) },
                onClick = { close(); add() }
            )
        }
        DropdownMenuItem(
            text = { Text(tr("В плейлист…")) },
            leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
            onClick = {
                close()
                onAddToGroup()
            }
        )
        if (onTogglePin != null) {
            DropdownMenuItem(
                text = { Text(if (pinned) tr("Открепить") else tr("Закрепить")) },
                leadingIcon = { Icon(Icons.Rounded.PushPin, null) },
                onClick = {
                    close()
                    onTogglePin()
                }
            )
        }
        DropdownMenuItem(
            text = { Text(tr("Копировать название")) },
            leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
            onClick = {
                close()
                val name = listOf(track.artist, shownTitle(track.title, track.artist)).filter { it.isNotEmpty() }.joinToString(" — ")
                clipboard.setText(androidx.compose.ui.text.AnnotatedString(name))
            }
        )
        location()
        TrackInfoItem(track.file)
        DropdownMenuItem(
            text = { Text(tr("Изменить…")) },
            leadingIcon = { Icon(Icons.Rounded.Edit, null) },
            onClick = {
                close()
                onEdit()
            }
        )
        DropdownMenuItem(
            text = { Text(tr("Удалить")) },
            leadingIcon = { Icon(Icons.Rounded.Delete, null) },
            onClick = {
                close()
                onDelete()
            }
        )
    }
    // Играющий трек обведён мягкой рамкой со скруглёнными краями; цвет плавно перетекает при смене трека
    val scheme = MaterialTheme.colorScheme
    val frame = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)
    val fill by androidx.compose.animation.animateColorAsState(
        when {
            checked -> scheme.secondaryContainer
            isCurrent -> scheme.primary.copy(alpha = 0.10f)
            else -> androidx.compose.ui.graphics.Color.Transparent
        }, tween(250)
    )
    val line by androidx.compose.animation.animateColorAsState(
        if (isCurrent) scheme.primary.copy(alpha = 0.38f)
        else androidx.compose.ui.graphics.Color.Transparent, tween(250)
    )
    Row(
        Modifier.fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(frame)
            .background(fill)
            .border(1.dp, line, frame)
            // правая кнопка мыши открывает меню у курсора (клик при этом не засчитывается)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        if (ev.type == PointerEventType.Press && ev.buttons.isSecondaryPressed) {
                            ev.changes.forEach { it.consume() }
                            val p = ev.changes.first().position
                            // меню привязано к нулевому блоку в начале строки (8 dp от края, по центру высоты)
                            ctxOffset = androidx.compose.ui.unit.DpOffset(p.x.toDp() - 8.dp, (p.y - size.height / 2f).toDp())
                            menu = false
                            ctx = true
                        }
                    }
                }
            }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(0.dp)) {
            DropdownMenu(expanded = ctx, onDismissRequest = { ctx = false }, offset = ctxOffset) { menuItems() }
        }
        if (selectionMode) {
            Checkbox(checked = checked, onCheckedChange = { onClick() })
        }
        Box(Modifier.size(52.dp)) {
            Cover(track.cover, Modifier.size(52.dp))
            androidx.compose.animation.AnimatedVisibility(
                visible = isCurrent,
                enter = androidx.compose.animation.fadeIn(tween(250)),
                exit = androidx.compose.animation.fadeOut(tween(250))
            ) {
                EqualizerOverlay(isPlaying, 12.dp, Modifier.size(52.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (pinned) {
                    Icon(Icons.Rounded.PushPin, tr("Закреплён"), Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    titleText(track.title, track.artist, MaterialTheme.colorScheme.onSurfaceVariant),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface
                )
            }
            if (track.artist.isNotEmpty()) {
                Text(
                    track.artist,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (!selectionMode) {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, tr("Меню")) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) { menuItems() }
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }
    }
}
