package dev.ftune.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.FilterNone
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowScope
import androidx.compose.ui.window.WindowState
import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.awt.Cursor

/**
 * Экспериментальный режим «своя верхняя полоса» (Windows). Окно без системной рамки, поэтому большой плеер
 * с размытым фоном заходит под верхнюю полосу — она прозрачная.
 *
 * Главное отличие от прежней самодельной рамки: перемещение и изменение размера делает САМА Windows
 * (штатный цикл WM_NCLBUTTONDOWN), а не setBounds из кода. Поэтому движение окна плавное, работают
 * Aero Snap и прилипание к краям; приложение лишь говорит системе «начни тянуть отсюда».
 * Развернуть / восстановить — штатный ShowWindow с системной анимацией.
 */
object WinFrame {
    internal interface User32Lib : Library {
        fun GetWindowLongPtrW(hWnd: Pointer, nIndex: Int): Pointer
        fun SetWindowLongPtrW(hWnd: Pointer, nIndex: Int, value: Pointer): Pointer
        fun SetWindowLongPtrW(hWnd: Pointer, nIndex: Int, value: Callback): Pointer
        fun CallWindowProcW(prev: Pointer, hWnd: Pointer, msg: Int, wParam: Long, lParam: Long): Long
        fun PostMessageW(hWnd: Pointer, msg: Int, wParam: Long, lParam: Long): Boolean
        fun ReleaseCapture(): Boolean
        fun ShowWindow(hWnd: Pointer, nCmdShow: Int): Boolean
        fun IsZoomed(hWnd: Pointer): Boolean
        fun SetWindowPos(hWnd: Pointer, after: Pointer?, x: Int, y: Int, cx: Int, cy: Int, flags: Int): Boolean
        fun GetSystemMetrics(index: Int): Int
        fun SendMessageW(hWnd: Pointer, msg: Int, wParam: Long, lParam: Long): Long
        fun GetCapture(): Pointer?
        fun GetCursorPos(point: Pointer): Boolean
    }

    internal interface WndProc : Callback {
        fun callback(hWnd: Pointer, msg: Int, wParam: Long, lParam: Long): Long
    }

    val isWindows: Boolean = System.getProperty("os.name").orEmpty().lowercase().contains("win")
    private val u: User32Lib? by lazy {
        if (!isWindows) null else try { Native.load("user32", User32Lib::class.java) } catch (_: Throwable) { null }
    }

    private var hwnd: Pointer? = null
    private var proc: WndProc? = null // ссылку держим, иначе сборщик мусора удалит обратный вызов

    private const val GWL_STYLE = -16
    private const val GWLP_WNDPROC = -4
    private const val WS_THICKFRAME = 0x00040000L
    private const val WS_MINIMIZEBOX = 0x00020000L
    private const val WS_MAXIMIZEBOX = 0x00010000L
    private const val WM_NCCALCSIZE = 0x0083
    private const val WM_NCLBUTTONDOWN = 0x00A1
    private const val WS_CAPTION = 0x00C00000L
    private const val WS_SYSMENU = 0x00080000L
    private const val WM_NCACTIVATE = 0x0086
    private const val WM_LBUTTONUP = 0x0202
    private const val WM_DRAG = 0x8000 + 41 // своё сообщение: начать тянуть из потока окна
    private const val SWP_FLAGS = 0x0001 or 0x0002 or 0x0004 or 0x0010 or 0x0020 // NOSIZE|NOMOVE|NOZORDER|NOACTIVATE|FRAMECHANGED

    /** true — готово. false — окно ещё не создано, попробовать позже. */
    @Synchronized
    fun install(window: java.awt.Window): Boolean {
        val api = u ?: return true
        if (hwnd != null) return true
        return try {
            val h = Native.getComponentPointer(window) ?: return false
            val old = api.GetWindowLongPtrW(h, GWLP_WNDPROC)
            val p = object : WndProc {
                override fun callback(hWnd: Pointer, msg: Int, wParam: Long, lParam: Long): Long {
                    if (msg == WM_NCCALCSIZE && wParam != 0L) {
                        // Клиентская область = всё окно: ни заголовка, ни системных границ.
                        // Развёрнутое окно Windows выдвигает за экран на толщину рамки — возвращаем его внутрь.
                        if (api.IsZoomed(hWnd)) {
                            val t = api.GetSystemMetrics(32) + api.GetSystemMetrics(92) // SM_CXSIZEFRAME + SM_CXPADDEDBORDER
                            val rc = Pointer(lParam)
                            rc.setInt(0, rc.getInt(0) + t)
                            rc.setInt(4, rc.getInt(4) + t)
                            rc.setInt(8, rc.getInt(8) - t)
                            rc.setInt(12, rc.getInt(12) - t)
                        }
                        return 0L
                    }
                    // не даём системе нарисовать спрятанный заголовок при смене фокуса
                    if (msg == WM_NCACTIVATE) return api.CallWindowProcW(old, hWnd, msg, wParam, -1L)
                    if (msg == WM_DRAG) {
                        // Захват мыши держит поток окна, поэтому отпустить его и запустить системный цикл можно только здесь
                        val captured = api.GetCapture()
                        api.ReleaseCapture()
                        val pt = com.sun.jna.Memory(8)
                        api.GetCursorPos(pt)
                        val at = (pt.getInt(0).toLong() and 0xFFFF) or ((pt.getInt(4).toLong() and 0xFFFF) shl 16)
                        api.SendMessageW(hWnd, WM_NCLBUTTONDOWN, wParam, at)
                        // отпускание кнопки съел системный цикл — сообщаем о нём приложению
                        if (captured != null) api.PostMessageW(captured, WM_LBUTTONUP, 0L, 0L)
                        return 0L
                    }
                    return api.CallWindowProcW(old, hWnd, msg, wParam, lParam)
                }
            }
            proc = p
            // стиль «окно с рамкой» нужен системе, чтобы тянуть размер, разворачивать и прилипать к краям
            val style = Pointer.nativeValue(api.GetWindowLongPtrW(h, GWL_STYLE))
            api.SetWindowLongPtrW(h, GWL_STYLE, Pointer(style or WS_CAPTION or WS_SYSMENU or WS_THICKFRAME or WS_MINIMIZEBOX or WS_MAXIMIZEBOX))
            api.SetWindowLongPtrW(h, GWLP_WNDPROC, p)
            api.SetWindowPos(h, null, 0, 0, 0, 0, SWP_FLAGS)
            hwnd = h
            true
        } catch (_: Throwable) {
            false
        }
    }

    val ready: Boolean get() = hwnd != null

    fun isZoomed(): Boolean = try { hwnd?.let { u?.IsZoomed(it) } ?: false } catch (_: Throwable) { false }

    fun toggleMaximize() {
        val h = hwnd ?: return
        AppLog.logged("CustomFrame.toggleMaximize") { u?.ShowWindow(h, if (isZoomed()) 9 /* SW_RESTORE */ else 3 /* SW_MAXIMIZE */) }
    }

    /** Начать перемещение окна (как перетаскивание системного заголовка). */
    fun startMove() = startNc(2) // HTCAPTION

    /** Начать изменение размера: HTLEFT=10, HTRIGHT=11, HTTOP=12, HTTOPLEFT=13, HTTOPRIGHT=14, HTBOTTOM=15, HTBOTTOMLEFT=16, HTBOTTOMRIGHT=17. */
    fun startSize(hit: Int) = startNc(hit)

    private fun startNc(hit: Int) {
        val h = hwnd ?: return
        AppLog.logged("CustomFrame.startNc") { u?.PostMessageW(h, WM_DRAG, hit.toLong(), 0L) }
    }

    /** Свернуть с системной анимацией. */
    fun minimize() {
        val h = hwnd ?: return
        AppLog.logged("CustomFrame.minimize") { u?.ShowWindow(h, 6 /* SW_MINIMIZE */) }
    }

    /** Спрятать с системной анимацией закрытия. */
    fun hide() {
        val h = hwnd ?: return
        AppLog.logged("CustomFrame.hide") { u?.ShowWindow(h, 0 /* SW_HIDE */) }
    }
}

private val CAPTION_HEIGHT = TITLE_BAR_HEIGHT

/** Своя верхняя полоса: значок, название, поиск/загрузки по центру и кнопки окна. */
@Composable
fun WindowScope.AppTitleBar(
    icon: Painter,
    maximized: Boolean,
    onClose: () -> Unit,
    windowState: WindowState,
    transparent: Boolean,
    center: @Composable () -> Unit
) {
    val solid = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp)
    val bg by animateColorAsState(if (transparent) solid.copy(alpha = 0f) else solid, tween(300))
    Box(Modifier.fillMaxWidth().height(CAPTION_HEIGHT).background(bg)) {
        Row(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        // курсор и окно в экранных координатах в момент нажатия — для запасного перетаскивания
                        val ptr0 = java.awt.MouseInfo.getPointerInfo()?.location
                        val win0 = window.location
                        var started = false
                        var manual = false
                        var startedAt = 0L
                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.any { it.pressed && !it.changedToUp() }
                            val moved = event.changes.any { it.positionChanged() && (it.position - down.position).getDistance() > 4f }
                            if (!started && moved && pressed) {
                                started = true
                                startedAt = System.currentTimeMillis()
                                WinFrame.startMove()
                            } else if (started && pressed) {
                                // Если система взяла перетаскивание на себя, сюда события уже не приходят.
                                // Пришли спустя 150 мс — значит системное перетаскивание не запустилось (так бывало
                                // под прозрачной полосой), двигаем окно сами.
                                if (!manual && System.currentTimeMillis() - startedAt > 150) manual = true
                                if (manual && ptr0 != null && !WinFrame.ready) {
                                    val now = java.awt.MouseInfo.getPointerInfo()?.location
                                    if (now != null) window.setLocation(win0.x + now.x - ptr0.x, win0.y + now.y - ptr0.y)
                                }
                            }
                        } while (event.changes.any { it.pressed && !it.changedToUp() })
                    }
                }
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { WinFrame.toggleMaximize() }) },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(icon, null, Modifier.padding(start = 12.dp).size(18.dp))
            Text(
                AppPaths.APP_NAME, fontSize = 13.sp, maxLines = 1, softWrap = false,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 10.dp)
            )
        }
        Box(Modifier.align(Alignment.Center).fillMaxHeight(), contentAlignment = Alignment.Center) { center() }
        Row(Modifier.align(Alignment.CenterEnd).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
            CaptionButton(Icons.Rounded.Remove, tr("Свернуть")) { if (WinFrame.ready) WinFrame.minimize() else windowState.isMinimized = true }
            CaptionButton(
                if (maximized) Icons.Rounded.FilterNone else Icons.Rounded.CropSquare,
                if (maximized) tr("Восстановить") else tr("Развернуть"),
                iconSize = if (maximized) 14.dp else 16.dp
            ) { WinFrame.toggleMaximize() }
            CaptionButton(Icons.Rounded.Close, tr("Закрыть"), danger = true, onClick = onClose)
        }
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
        Modifier.width(46.dp).fillMaxHeight().hoverable(source).background(bg).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        MorphIcon(icon, description, Modifier.size(iconSize), tint = tint)
    }
}

/** Невидимые края и углы: нажатие запускает системное изменение размера. */
@Composable
fun BoxScope.ResizeHandles(enabled: Boolean) {
    if (!enabled) return
    val e = 6.dp
    val c = 12.dp
    @Composable
    fun h(m: Modifier, cursor: Int, hit: Int) {
        Box(
            m.pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(cursor)))
                .pointerInput(hit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        WinFrame.startSize(hit)
                    }
                }
        )
    }
    h(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(e), Cursor.W_RESIZE_CURSOR, 10)
    h(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(e), Cursor.E_RESIZE_CURSOR, 11)
    h(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(e), Cursor.N_RESIZE_CURSOR, 12)
    h(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(e), Cursor.S_RESIZE_CURSOR, 15)
    h(Modifier.align(Alignment.TopStart).size(c), Cursor.NW_RESIZE_CURSOR, 13)
    h(Modifier.align(Alignment.TopEnd).size(c), Cursor.NE_RESIZE_CURSOR, 14)
    h(Modifier.align(Alignment.BottomStart).size(c), Cursor.SW_RESIZE_CURSOR, 16)
    h(Modifier.align(Alignment.BottomEnd).size(c), Cursor.SE_RESIZE_CURSOR, 17)
}
