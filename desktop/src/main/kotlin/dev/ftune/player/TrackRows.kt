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
    onAddToGroup: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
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
            // правая кнопка мыши открывает то же меню, что и три точки (клик не засчитывается)
            .pointerInput(selectionMode) {
                if (selectionMode) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        if (ev.type == PointerEventType.Press && ev.buttons.isSecondaryPressed) {
                            ev.changes.forEach { it.consume() }
                            menu = true
                        }
                    }
                }
            }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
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
            Text(
                track.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                color = if (isCurrent) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface
            )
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
                val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, tr("Меню")) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(tr("Играть следующим")) },
                        leadingIcon = { Icon(Icons.Rounded.SkipNext, null) },
                        onClick = {
                            menu = false
                            onPlayNext()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(tr("Копировать название")) },
                        leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                        onClick = {
                            menu = false
                            val name = listOf(track.artist, track.title).filter { it.isNotEmpty() }.joinToString(" — ")
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(name))
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(tr("В плейлист…")) },
                        leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
                        onClick = {
                            menu = false
                            onAddToGroup()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(tr("Изменить…")) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                        onClick = {
                            menu = false
                            onEdit()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(tr("Удалить")) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                        onClick = {
                            menu = false
                            onDelete()
                        }
                    )
                }
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }
    }
}
