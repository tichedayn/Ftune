package com.example.a1

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.FilterNone
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowScope
import androidx.compose.ui.window.WindowState
import java.awt.Cursor
import java.awt.MouseInfo
import java.awt.Point
import java.awt.Rectangle
import java.awt.Toolkit

/**
 * Окно без системной рамки: заголовок, кнопки свернуть / развернуть / закрыть и края для изменения размера
 * рисуем сами, в цветах приложения — поэтому они не выбиваются из дизайна ни в светлой, ни в тёмной теме.
 */
class WindowMaxController(private val window: java.awt.Window) {
    var maximized by mutableStateOf(false)
        private set
    private var restore: Rectangle? = null

    fun toggle() {
        if (maximized) {
            restore?.let { window.bounds = it }
            maximized = false
        } else {
            restore = window.bounds
            window.bounds = usableBounds()
            maximized = true
        }
    }

    /** Экран без панели задач. */
    private fun usableBounds(): Rectangle {
        val gc = window.graphicsConfiguration ?: return Rectangle(Toolkit.getDefaultToolkit().screenSize)
        val b = gc.bounds
        val ins = Toolkit.getDefaultToolkit().getScreenInsets(gc)
        return Rectangle(b.x + ins.left, b.y + ins.top, b.width - ins.left - ins.right, b.height - ins.top - ins.bottom)
    }
}

private val TITLE_BAR_HEIGHT = 36.dp

@Composable
fun WindowScope.AppTitleBar(
    icon: Painter,
    windowState: WindowState,
    controller: WindowMaxController,
    onClose: () -> Unit
) {
    val bg = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp)
    Row(
        Modifier.fillMaxWidth().height(TITLE_BAR_HEIGHT).background(bg),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Окно двигаем сами (по положению курсора на экране); двойной клик — развернуть / восстановить
        Row(
            Modifier.weight(1f).fillMaxHeight()
                .pointerInput(window) {
                    var startLoc = Point()
                    var startPtr = Point()
                    detectDragGestures(
                        onDragStart = {
                            startLoc = window.location
                            startPtr = MouseInfo.getPointerInfo().location
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            if (!controller.maximized) {
                                val p = MouseInfo.getPointerInfo().location
                                window.setLocation(startLoc.x + p.x - startPtr.x, startLoc.y + p.y - startPtr.y)
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { controller.toggle() })
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(icon, null, Modifier.padding(start = 12.dp).size(18.dp))
            Text(
                AppPaths.APP_NAME,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 10.dp)
            )
        }
        CaptionButton(Icons.Rounded.Remove, "Свернуть") { windowState.isMinimized = true }
        CaptionButton(
            if (controller.maximized) Icons.Rounded.FilterNone else Icons.Rounded.CropSquare,
            if (controller.maximized) "Восстановить" else "Развернуть",
            iconSize = if (controller.maximized) 14.dp else 16.dp
        ) { controller.toggle() }
        CaptionButton(Icons.Rounded.Close, "Закрыть", danger = true, onClick = onClose)
    }
}

@Composable
private fun CaptionButton(
    icon: ImageVector,
    description: String,
    danger: Boolean = false,
    iconSize: Dp = 16.dp,
    onClick: () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val bg = when {
        hovered && danger -> Color(0xFFE81123)
        hovered -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
        else -> Color.Transparent
    }
    val tint = if (hovered && danger) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        Modifier.width(46.dp).fillMaxHeight()
            .hoverable(source)
            .background(bg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, description, Modifier.size(iconSize), tint = tint)
    }
}

// ---------------- Края для изменения размера ----------------

private const val EDGE_L = 1
private const val EDGE_R = 2
private const val EDGE_T = 4
private const val EDGE_B = 8

/** Невидимые полоски по краям и углам окна: тянем — размер меняется. */
@Composable
fun BoxScope.ResizeHandles(window: java.awt.Window, enabled: Boolean) {
    if (!enabled) return
    val e = 5.dp   // толщина края
    val c = 10.dp  // размер угла
    Handle(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(e), Cursor.W_RESIZE_CURSOR, EDGE_L, window)
    Handle(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(e), Cursor.E_RESIZE_CURSOR, EDGE_R, window)
    Handle(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(e), Cursor.N_RESIZE_CURSOR, EDGE_T, window)
    Handle(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(e), Cursor.S_RESIZE_CURSOR, EDGE_B, window)
    Handle(Modifier.align(Alignment.TopStart).size(c), Cursor.NW_RESIZE_CURSOR, EDGE_T or EDGE_L, window)
    Handle(Modifier.align(Alignment.TopEnd).size(c), Cursor.NE_RESIZE_CURSOR, EDGE_T or EDGE_R, window)
    Handle(Modifier.align(Alignment.BottomStart).size(c), Cursor.SW_RESIZE_CURSOR, EDGE_B or EDGE_L, window)
    Handle(Modifier.align(Alignment.BottomEnd).size(c), Cursor.SE_RESIZE_CURSOR, EDGE_B or EDGE_R, window)
}

@Composable
private fun Handle(modifier: Modifier, cursor: Int, edges: Int, window: java.awt.Window) {
    Box(
        modifier
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(cursor)))
            .pointerInput(window, edges) {
                var startBounds = Rectangle()
                var startPointer = Point()
                detectDragGestures(
                    onDragStart = {
                        startBounds = window.bounds
                        startPointer = MouseInfo.getPointerInfo().location
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        // положение курсора берём с экрана: край окна сам двигается, и дельта внутри него «плывёт»
                        val p = MouseInfo.getPointerInfo().location
                        val dx = p.x - startPointer.x
                        val dy = p.y - startPointer.y
                        val min = window.minimumSize
                        var x = startBounds.x
                        var y = startBounds.y
                        var w = startBounds.width
                        var h = startBounds.height
                        if (edges and EDGE_L != 0) {
                            w = (startBounds.width - dx).coerceAtLeast(min.width)
                            x = startBounds.x + startBounds.width - w
                        }
                        if (edges and EDGE_R != 0) w = (startBounds.width + dx).coerceAtLeast(min.width)
                        if (edges and EDGE_T != 0) {
                            h = (startBounds.height - dy).coerceAtLeast(min.height)
                            y = startBounds.y + startBounds.height - h
                        }
                        if (edges and EDGE_B != 0) h = (startBounds.height + dy).coerceAtLeast(min.height)
                        window.setBounds(x, y, w, h)
                    }
                )
            }
    )
}
