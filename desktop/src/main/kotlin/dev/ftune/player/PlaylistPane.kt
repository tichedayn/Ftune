package dev.ftune.player

import androidx.compose.material.icons.rounded.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File

/**
 * Левая панель экрана библиотеки / плейлиста (как в YT Music на ПК):
 * большая обложка, карточка с названием и числом треков, кнопки «Перемешать» и «Воспроизвести».
 */
@Composable
fun LibraryInfoPane(
    modifier: Modifier,
    title: String,
    subtitle: String,
    count: Int,
    covers: List<File>,
    canPlay: Boolean,
    /** Эта подборка сейчас играет — кнопка «Играть» превращается в «Пауза». */
    playing: Boolean = false,
    onShuffle: () -> Unit,
    onPlay: () -> Unit,
    onBack: (() -> Unit)?,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    /** Своя обложка плейлиста (null — составная из обложек треков). Только у плейлистов. */
    customCover: File? = null,
    onChangeCover: (() -> Unit)? = null,
    onResetCover: (() -> Unit)? = null
) {
    var menu by remember { mutableStateOf(false) }
    Column(
        modifier.width(300.dp).onSecondaryClick { if (onRename != null && onDelete != null) menu = true }
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 12.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().height(40.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, tr("Назад")) }
            } else {
                Spacer(Modifier.size(48.dp))
            }
            if (onRename != null && onDelete != null) {
                Box {
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Edit, null) }, 
                            text = { Text(tr("Переименовать")) },
                            onClick = { menu = false; onRename() }
                        )
                        if (onChangeCover != null) {
                            DropdownMenuItem(leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Image, null) }, 
                                text = { Text(tr("Сменить обложку…")) },
                                onClick = { menu = false; onChangeCover() }
                            )
                        }
                        if (onResetCover != null && customCover != null) {
                            DropdownMenuItem(leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.HideImage, null) }, 
                                text = { Text(tr("Сбросить обложку")) },
                                onClick = { menu = false; onResetCover() }
                            )
                        }
                        DropdownMenuItem(leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Delete, null) }, 
                            text = { Text(tr("Удалить плейлист")) },
                            onClick = { menu = false; onDelete() }
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        PlaylistCover(
            customCover?.let { listOf(it) } ?: covers,
            Modifier.fillMaxWidth().aspectRatio(1f).sharedCover(LocalSharedNav.current?.key.orEmpty()),
            corner = 24.dp
        )
        Spacer(Modifier.height(12.dp))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "$count ${trackWord(count)}",
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = onShuffle,
                enabled = canPlay,
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Shuffle, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr("Перемешать"), maxLines = 1, softWrap = false, fontSize = 13.sp)
            }
            FilledTonalButton(
                onClick = onPlay,
                enabled = canPlay,
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.weight(1f)
            ) {
                PlayPauseIcon(playing, 18.dp)
                Spacer(Modifier.width(6.dp))
                Text(if (playing) tr("Пауза") else tr("Играть"), maxLines = 1, softWrap = false, fontSize = 13.sp)
            }
        }
    }
}