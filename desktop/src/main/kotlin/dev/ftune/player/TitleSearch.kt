package dev.ftune.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Строка поиска в заголовке окна. В покое — тихая «таблетка» в цвет рамки, по нажатию плавно
 * раскрывается в поле ввода (цвет перетекает в цвет области контента, появляется тонкая рамка).
 */
@Composable
fun TitleSearch(
    query: String,
    onQueryChange: (String) -> Unit,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    isLink: Boolean,
    busy: Boolean,
    onSubmit: () -> Unit,
    collapsedWidth: Dp,
    expandedWidth: Dp,
    modifier: Modifier = Modifier
) {
    val expanded = open
    val width by animateDpAsState(
        if (expanded) expandedWidth else collapsedWidth,
        tween(280, easing = FastOutSlowInEasing)
    )
    val scheme = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val bg by animateColorAsState(
        when {
            expanded -> scheme.surface
            hovered -> scheme.onSurface.copy(alpha = 0.12f)
            else -> scheme.onSurface.copy(alpha = 0.07f)
        },
        tween(220)
    )
    val line by animateColorAsState(
        if (open) scheme.primary.copy(alpha = 0.7f) else if (expanded) scheme.outlineVariant else Color.Transparent,
        tween(220)
    )
    val shape = RoundedCornerShape(15.dp)
    val focus = remember { FocusRequester() }
    var hadFocus by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (open) {
            AppLog.logged("TitleSearch.TitleSearch") { focus.requestFocus() }
        } else hadFocus = false
    }
    val showText = width > 64.dp

    Row(
        modifier.width(width).height(30.dp)
            .clip(shape)
            .background(bg)
            .border(BorderStroke(1.dp, line), shape)
            .hoverable(source)
            .clickable(enabled = !open) { onOpenChange(true) }
            .padding(start = 9.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (isLink) Icons.Rounded.Download else Icons.Rounded.Search,
            if (isLink) tr("Скачать") else tr("Поиск"),
            Modifier.size(16.dp).clickable(enabled = expanded && query.isNotBlank() && !busy) { onSubmit() },
            tint = if (open) scheme.primary else scheme.onSurfaceVariant
        )
        if (showText) {
            Box(Modifier.weight(1f).fillMaxHeight().padding(start = 8.dp), contentAlignment = Alignment.CenterStart) {
                if (expanded) {
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(color = scheme.onSurface, fontSize = 13.sp),
                        cursorBrush = SolidColor(scheme.primary),
                        modifier = Modifier.trackTextFocus()
                            .focusRequester(focus)
                            .onFocusChanged {
                                if (it.isFocused) { hadFocus = true; if (!open) onOpenChange(true) }
                                else if (hadFocus) {
                                    hadFocus = false
                                    if (query.isBlank()) onOpenChange(false)
                                }
                            }
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown &&
                                    (ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                                ) {
                                    if (query.isNotBlank() && !busy) onSubmit()
                                    true
                                } else false
                            },
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (query.isEmpty()) {
                                    Text(
                                        tr("Название песни или ссылка"),
                                        fontSize = 13.sp,
                                        color = scheme.onSurfaceVariant.copy(alpha = 0.8f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                inner()
                            }
                        }
                    )
                } else {
                    Text(
                        query.ifEmpty { tr("Поиск") },
                        fontSize = 13.sp,
                        color = if (query.isEmpty()) scheme.onSurfaceVariant else scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (expanded || busy) {
                if (busy) {
                    CircularProgressIndicator(Modifier.padding(horizontal = 6.dp).size(14.dp), strokeWidth = 2.dp)
                }
                if (query.isNotEmpty()) {
                    Box(
                        Modifier.size(22.dp).clip(CircleShape).clickable {
                            onQueryChange("")
                            onOpenChange(true)
                            AppLog.logged("TitleSearch.TitleSearch #2") { focus.requestFocus() }
                        },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Close, tr("Очистить"), Modifier.size(14.dp), tint = scheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** Размеры кнопки загрузок (компактная) и её слота в заголовке; слот-зеркало слева берёт тот же размер. */
val DL_BTN = 22.dp
val DL_SLOT = 28.dp

/** Кнопка загрузок рядом с поиском: кольцо прогресса вокруг значка, значок-счётчик, плавное появление. */
@Composable
fun TitleDownloads(
    visible: Boolean,
    liveCount: Int,
    failedCount: Int,
    progress: Float,
    doneCount: Int = 0,
    onClick: () -> Unit
) {
    Box(Modifier.width(DL_SLOT), contentAlignment = Alignment.Center) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220)) + androidx.compose.animation.scaleIn(tween(220), initialScale = 0.6f),
        exit = fadeOut(tween(160)) + androidx.compose.animation.scaleOut(tween(160), targetScale = 0.6f)
    ) {
        val scheme = MaterialTheme.colorScheme
        val source = remember { MutableInteractionSource() }
        val hovered by source.collectIsHoveredAsState()
        // ошибка: значок и кольцо красные, пока есть неудавшиеся загрузки и ничего не качается
        val failedOnly = failedCount > 0 && liveCount == 0
        // успех: всё скачалось без ошибок, значок и кольцо зелёные
        val success = doneCount > 0 && liveCount == 0 && failedCount == 0
        val green = Color(0xFF34A853)
        val bg by animateColorAsState(
            when {
                failedOnly -> scheme.error.copy(alpha = if (hovered) 0.28f else 0.18f)
                success -> green.copy(alpha = if (hovered) 0.28f else 0.18f)
                hovered -> scheme.onSurface.copy(alpha = 0.12f)
                else -> Color.Transparent
            }, tween(150)
        )
        val iconTint by animateColorAsState(
            when {
                failedCount > 0 -> scheme.error
                success -> green
                liveCount > 0 -> scheme.primary
                else -> scheme.onSurfaceVariant
            }, tween(200)
        )
        val pulse = androidx.compose.animation.core.rememberInfiniteTransition(label = "dlErr")
        val ringAlpha by pulse.animateFloat(
            0.35f, 1f,
            androidx.compose.animation.core.infiniteRepeatable(tween(900), androidx.compose.animation.core.RepeatMode.Reverse),
            label = "ring"
        )
        Box(Modifier.size(DL_BTN), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(DL_BTN).clip(CircleShape).background(bg)
                    .then(
                        if (failedOnly) Modifier.border(BorderStroke(1.5.dp, scheme.error.copy(alpha = ringAlpha)), CircleShape)
                        else if (success) Modifier.border(BorderStroke(1.5.dp, green), CircleShape)
                        else Modifier
                    )
                    .hoverable(source).clickable(onClick = onClick),
                contentAlignment = Alignment.Center
            ) {
                if (liveCount > 0) {
                    CircularProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.size(DL_BTN - 4.dp),
                        strokeWidth = 1.5.dp,
                        color = scheme.primary,
                        trackColor = scheme.onSurface.copy(alpha = 0.12f)
                    )
                }
                Icon(Icons.Rounded.Download, tr("Загрузки"), Modifier.size(12.dp), tint = iconTint)
            }
            // счётчик — в углу кружка, а не поверх значка
            if (failedCount > 0) {
                Badge(Modifier.align(Alignment.TopEnd).offset(x = 5.dp, y = (-4).dp), containerColor = scheme.error, contentColor = scheme.onError) {
                    Text(if (failedCount > 9) "9+" else "$failedCount", fontSize = 9.sp)
                }
            } else if (liveCount > 1) {
                // обычный счётчик серый: красный только у ошибок
                Badge(Modifier.align(Alignment.TopEnd).offset(x = 5.dp, y = (-4).dp), containerColor = scheme.onSurfaceVariant, contentColor = scheme.surface) {
                    Text("$liveCount", fontSize = 9.sp)
                }
            }
        }
    }
    }
}
