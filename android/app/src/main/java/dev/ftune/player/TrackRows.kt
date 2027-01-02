package dev.ftune.player

import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.AddToQueue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.core.animateFloat
import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import coil.compose.AsyncImage
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import dev.ftune.player.importer.PlaylistTrack
import dev.ftune.player.importer.PlaylistImportManager
import dev.ftune.player.importer.PlaylistExtractor
import dev.ftune.player.importer.YandexMusicExtractor
import android.graphics.Bitmap
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.PointerInputChange

// ====================== Скачивание и поиск (NewPipeExtractor) ======================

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
    // Играющий трек обведён мягкой рамкой со скруглением; цвет плавно перетекает при смене трека
    val scheme = MaterialTheme.colorScheme
    val frame = RoundedCornerShape(18.dp)
    val fill by androidx.compose.animation.animateColorAsState(
        when {
            checked -> scheme.secondaryContainer
            isCurrent -> scheme.primary.copy(alpha = 0.10f)
            else -> androidx.compose.ui.graphics.Color.Transparent
        },
        androidx.compose.animation.core.tween(250), label = "row-fill"
    )
    val line by androidx.compose.animation.animateColorAsState(
        if (isCurrent) scheme.primary.copy(alpha = 0.38f) else androidx.compose.ui.graphics.Color.Transparent,
        androidx.compose.animation.core.tween(250), label = "row-line"
    )
    // Свайп справа налево — «Играть следующим»: строка уезжает влево, за ней проявляется значок
    val swipeX = remember { androidx.compose.animation.core.Animatable(0f) }
    val swipeScope = rememberCoroutineScope()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val swipeLimit = with(androidx.compose.ui.platform.LocalDensity.current) { 120.dp.toPx() }
    val swipeTrigger = swipeLimit * 0.7f
    val playNextNow by rememberUpdatedState(onPlayNext)
    val swipeModifier = if (selectionMode) {
        Modifier
    } else {
        Modifier.pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragEnd = {
                    if (swipeX.value <= -swipeTrigger) {
                        haptic.performHapticFeedback(
                            androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress
                        )
                        playNextNow()
                    }

                    swipeScope.launch {
                        swipeX.animateTo(0f)
                    }
                },
                onDragCancel = {
                    swipeScope.launch {
                        swipeX.animateTo(0f)
                    }
                },
                onHorizontalDrag = { change: PointerInputChange, dragAmount: Float ->
                    change.consume()

                    swipeScope.launch {
                        swipeX.snapTo(
                            (swipeX.value + dragAmount)
                                .coerceIn(-swipeLimit, 0f)
                        )
                    }
                }
            )
        }
    }
    Box(Modifier.fillMaxWidth().then(swipeModifier)) {
        val progress = (-swipeX.value / swipeTrigger).coerceIn(0f, 1f)
        if (progress > 0f) {
            Box(
                Modifier.matchParentSize()
                    .padding(horizontal = 8.dp, vertical = 2.dp)
                    .clip(frame)
                    .background(scheme.primary.copy(alpha = 0.16f * progress)),
                contentAlignment = Alignment.CenterEnd
            ) {
                Icon(
                    Icons.Rounded.SkipNext, null,
                    tint = scheme.primary.copy(alpha = progress),
                    modifier = Modifier.padding(end = 24.dp).size(28.dp)
                )
            }
        }
        Row(
            Modifier.offset { androidx.compose.ui.unit.IntOffset(swipeX.value.toInt(), 0) }
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .background(fill, frame)
                .border(1.5.dp, line, frame)
                .clip(frame)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectionMode) {
                Checkbox(checked = checked, onCheckedChange = { onClick() })
            }
            Box(Modifier.size(52.dp)) {
                Cover(track.cover, Modifier.size(52.dp), maxSide = 192)
                val eqAlpha by androidx.compose.animation.core.animateFloatAsState(
                    if (isCurrent) 1f else 0f, androidx.compose.animation.core.tween(250), label = "eq-alpha"
                )
                if (eqAlpha > 0.01f) {
                    EqualizerOverlay(isPlaying, 12.dp, Modifier.size(52.dp).graphicsLayer { alpha = eqAlpha })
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
                    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, tr("Меню")) }
                    if (menu) {
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            onQueue?.let { add ->
                                DropdownMenuItem(text = { Text(tr("В очередь")) }, leadingIcon = { Icon(Icons.Rounded.PlaylistPlay, null) },
                                    onClick = { menu = false; add() })
                            }
                            DropdownMenuItem(
                                text = { Text(tr("Играть следующим")) },
                                leadingIcon = { Icon(Icons.Rounded.SkipNext, null) },
                                onClick = {
                                    menu = false
                                    onPlayNext()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(tr("В плейлист…")) },
                                leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, null) },
                                onClick = {
                                    menu = false
                                    onAddToGroup()
                                }
                            )
                            if (onTogglePin != null) {
                                DropdownMenuItem(
                                    text = { Text(if (pinned) tr("Открепить") else tr("Закрепить")) },
                                    leadingIcon = { Icon(Icons.Rounded.PushPin, null) },
                                    onClick = {
                                        menu = false
                                        onTogglePin()
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(tr("Копировать название")) },
                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                                onClick = {
                                    menu = false
                                    val name = listOf(track.artist, shownTitle(track.title, track.artist)).filter { it.isNotEmpty() }.joinToString(" — ")
                                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(name))
                                }
                            )
                            TrackInfoItem(track.file)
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
                }
            } else {
                Spacer(Modifier.width(12.dp))
            }
        }
    }
}

/** Пытается открыть папку Music/Ftune в файловом менеджере. false — не получилось (или копии в «Музыке» нет). */
fun openTrackLocation(ctx: Context, file: File, copiedToMusic: Boolean): Boolean {
    if (!copiedToMusic || Build.VERSION.SDK_INT < 29) return false
    return try {
        val uri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3AMusic%2FFtune")
        val i = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "vnd.android.document/directory")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(i)
        true
    } catch (e: Exception) {
        false
    }
}


/** Нажатие + зажатие без ряби на весь элемент: так плейлисты открывают своё меню вместо кнопки «⋮». */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.pressAndHold(onLongClick: (() -> Unit)?, onClick: () -> Unit): Modifier =
    combinedClickable(onClick = onClick, onLongClick = onLongClick)
