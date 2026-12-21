package dev.ftune.player

import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.ContextMenuRepresentation
import androidx.compose.foundation.ContextMenuState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalContextMenuRepresentation
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.rememberCursorPositionProvider

/*
 * Единое оформление окон и меню. Эти функции лежат в пакете приложения и поэтому подменяют
 * одноимённые функции Material 3 во всех файлах: диалоги, выпадающие меню и контекстное меню
 * текста («Копировать» и т.д.) получают скругления, цвета и обводку текущей темы.
 */

private val DialogShape = RoundedCornerShape(28.dp)
private val MenuShape = RoundedCornerShape(18.dp)

@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    shape: Shape = DialogShape,
    properties: DialogProperties = DialogProperties()
) {
    // окно «разворачивается»: проявляется и растёт с 92% до полного размера
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(260, easing = FastOutSlowInEasing)) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier.graphicsLayer {
            val v = appear.value
            alpha = v
            scaleX = 0.92f + 0.08f * v
            scaleY = 0.92f + 0.08f * v
        },
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        shape = shape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        iconContentColor = MaterialTheme.colorScheme.primary,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        tonalElevation = 0.dp,
        properties = properties
    )
}

@Composable
fun DropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    androidx.compose.material3.DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        offset = offset,
        shape = MenuShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 0.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        content = content
    )
}

@Composable
fun DropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true
) {
    androidx.compose.material3.DropdownMenuItem(
        text = text,
        onClick = onClick,
        modifier = Modifier.padding(horizontal = 6.dp).clip(RoundedCornerShape(12.dp)).then(modifier),
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        enabled = enabled
    )
}

/** Контекстное меню по правой кнопке (в тексте: «Копировать», «Вставить»…) в стиле приложения. */
@OptIn(ExperimentalFoundationApi::class)
private object AppContextMenu : ContextMenuRepresentation {
    @Composable
    override fun Representation(state: ContextMenuState, items: () -> List<ContextMenuItem>) {
        if (state.status !is ContextMenuState.Status.Open) return
        val colors = MaterialTheme.colorScheme
        Popup(
            popupPositionProvider = rememberCursorPositionProvider(),
            onDismissRequest = { state.status = ContextMenuState.Status.Closed },
            properties = PopupProperties(focusable = true)
        ) {
            Column(
                Modifier
                    .shadow(8.dp, MenuShape)
                    .clip(MenuShape)
                    .background(colors.surfaceContainerHigh)
                    .border(1.dp, colors.outlineVariant, MenuShape)
                    .width(IntrinsicSize.Max)
                    .padding(vertical = 6.dp)
            ) {
                for (item in items()) {
                    Row(
                        Modifier
                            .padding(horizontal = 6.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                state.status = ContextMenuState.Status.Closed
                                item.onClick()
                            }
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(item.label, fontSize = 14.sp, color = colors.onSurface)
                    }
                }
            }
        }
    }
}

/** Оформление текста для всего окна: меню по правой кнопке и цвет выделения берутся из темы. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppTextStyling(content: @Composable () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    CompositionLocalProvider(
        LocalContextMenuRepresentation provides AppContextMenu,
        LocalTextSelectionColors provides TextSelectionColors(
            handleColor = primary,
            backgroundColor = primary.copy(alpha = 0.32f)
        )
    ) { content() }
}

/** [MaterialTheme] плюс оформление текста и меню из [AppTextStyling]. */
@Composable
fun AppMaterialTheme(
    colorScheme: androidx.compose.material3.ColorScheme,
    shapes: androidx.compose.material3.Shapes,
    content: @Composable () -> Unit
) {
    MaterialTheme(colorScheme = colorScheme, shapes = shapes) { AppTextStyling(content) }
}


/** Правая кнопка мыши: вызывает [onClick] и не пропускает нажатие дальше. */
fun Modifier.onSecondaryClick(onClick: () -> Unit): Modifier = this.pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            if (ev.type == androidx.compose.ui.input.pointer.PointerEventType.Press &&
                ev.buttons.isSecondaryPressed) {
                ev.changes.forEach { it.consume() }
                onClick()
            }
        }
    }
}
