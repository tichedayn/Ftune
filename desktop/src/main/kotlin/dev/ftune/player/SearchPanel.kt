package dev.ftune.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Общая «шторка» справа поверх текущего раздела: затемнение, выезжающая панель, закрытие по нажатию вне панели.
 * На ней сделаны поиск и загрузки: вкладка не переключается, пользователь остаётся на своей странице.
 */
@Composable
fun BoxScope.SideSheet(
    visible: Boolean,
    topInset: Dp,
    onDismiss: () -> Unit,
    onBounds: (Rect) -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        modifier = Modifier.matchParentSize(),
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(150))
    ) {
        Box(Modifier.fillMaxSize().padding(top = topInset)) {
            Box(
                Modifier.fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.32f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
            val colors = MaterialTheme.colorScheme
            val shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)
            Surface(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .fillMaxWidth()
                    .widthIn(max = 480.dp)
                    .animateEnterExit(
                        enter = slideInHorizontally(tween(220)) { it },
                        exit = slideOutHorizontally(tween(180)) { it }
                    )
                    .onGloballyPositioned { onBounds(it.boundsInRoot()) }
                    .border(1.dp, colors.outlineVariant, shape),
                shape = shape,
                color = colors.surface,
                shadowElevation = 12.dp
            ) {
                Column(Modifier.fillMaxSize(), content = content)
            }
        }
    }
}

/**
 * Выдвижное окно поиска справа поверх текущего раздела: вкладки не переключаются.
 * Внутри — всё содержимое поиска (подсказки, фильтры, результаты, импорт, загрузка).
 * Своё поле запроса показывается, пока не раскрыта строка поиска в заголовке окна (чтобы не было двух полей сразу).
 * «На всю вкладку» открывает обычную вкладку «Поиск». Закрывается по Esc, крестику или нажатию вне окна.
 */
@Composable
fun BoxScope.SearchPanel(
    visible: Boolean,
    topInset: Dp,
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
    onExpand: () -> Unit,
    onBounds: (Rect) -> Unit,
    showField: Boolean = true,
    footer: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    // Панель выпадает из строки поиска сверху, по центру области контента; вкладка не меняется
    AnimatedVisibility(
        visible = visible,
        modifier = Modifier.matchParentSize(),
        enter = fadeIn(tween(160)),
        exit = fadeOut(tween(130))
    ) {
        Box(Modifier.fillMaxSize().padding(top = topInset)) {
            Box(
                Modifier.fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.22f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
            val colors = MaterialTheme.colorScheme
            val shape = RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(0.72f)
                    .widthIn(max = 900.dp)
                    .fillMaxHeight(0.8f)
                    .animateEnterExit(
                        enter = slideInVertically(tween(200)) { -it / 3 } + fadeIn(tween(200)),
                        exit = slideOutVertically(tween(150)) { -it / 3 } + fadeOut(tween(130))
                    )
                    .onGloballyPositioned { onBounds(it.boundsInRoot()) }
                    .border(1.dp, colors.outlineVariant, shape),
                shape = shape,
                color = colors.surface,
                shadowElevation = 12.dp
            ) {
                Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                tr("Поиск"),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, tr("Закрыть")) }
        }
        AnimatedVisibility(
            visible = showField,
            enter = expandVertically(tween(160)) + fadeIn(tween(160)),
            exit = shrinkVertically(tween(160)) + fadeOut(tween(120))
        ) {
            CompactSearchField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = tr("Название песни или ссылка"),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                onSubmit = onSubmit
            )
        }
        content()
        footer()
                }
            }
        }
    }
}

/** Небольшая выпадающая панель под кнопкой в верхней полосе (по центру): загрузки. */
@Composable
fun BoxScope.TopSheet(
    visible: Boolean,
    topInset: Dp,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        modifier = Modifier.matchParentSize(),
        enter = fadeIn(tween(160)),
        exit = fadeOut(tween(130))
    ) {
        Box(Modifier.fillMaxSize().padding(top = topInset)) {
            Box(
                Modifier.fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.22f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
            val colors = MaterialTheme.colorScheme
            val shape = RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(0.42f)
                    .widthIn(min = 340.dp, max = 560.dp)
                    .heightIn(max = 360.dp)
                    .animateEnterExit(
                        enter = slideInVertically(tween(200)) { -it / 3 } + fadeIn(tween(200)),
                        exit = slideOutVertically(tween(150)) { -it / 3 } + fadeOut(tween(130))
                    )
                    .border(1.dp, colors.outlineVariant, shape),
                shape = shape,
                color = colors.surface,
                shadowElevation = 12.dp
            ) {
                Column(Modifier.fillMaxWidth(), content = content)
            }
        }
    }
}
