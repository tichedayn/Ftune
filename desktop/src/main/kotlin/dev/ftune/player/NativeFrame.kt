package dev.ftune.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference

/**
 * Окно теперь родное (системная рамка): изменение размера, перетаскивание, Aero Snap, анимации
 * сворачивания и тень делает сама Windows — так же плавно, как у 7-Zip и других обычных программ.
 * Рисовать рамку самим было причиной «рваного» растягивания.
 *
 * Чтобы системный заголовок не выбивался из темы, окрашиваем его через DWM (Windows 10 1809+ — тёмный
 * режим заголовка, Windows 11 — ещё и точный цвет заголовка, текста и рамки).
 */
val TITLE_BAR_HEIGHT = 40.dp

/** Верхняя полоса внутри окна: по центру — поиск и загрузки. Под системным заголовком. */
@Composable
fun AppTopStrip(transparent: Boolean, center: @Composable () -> Unit) {
    val solid = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp)
    val bg by animateColorAsState(
        if (transparent) solid.copy(alpha = 0f) else solid,
        animationSpec = tween(300)
    )
    Box(
        Modifier.fillMaxWidth().height(TITLE_BAR_HEIGHT).background(bg),
        contentAlignment = Alignment.Center
    ) { center() }
}

object NativeTitleBar {
    internal interface Dwm : Library {
        fun DwmSetWindowAttribute(hwnd: Pointer, attr: Int, value: IntByReference, size: Int): Int
    }

    private val isWindows = System.getProperty("os.name").orEmpty().lowercase().contains("win")
    private val dwm: Dwm? by lazy {
        if (!isWindows) null else try {
            Native.load("dwmapi", Dwm::class.java)
        } catch (_: Throwable) {
            null
        }
    }

    private fun colorRef(c: Color): Int {
        val a = c.toArgb()
        val r = (a shr 16) and 0xFF
        val g = (a shr 8) and 0xFF
        val b = a and 0xFF
        return (b shl 16) or (g shl 8) or r // COLORREF = 0x00BBGGRR
    }

    /**
     * Окно без системной рамки: просим DWM скруглить углы и нарисовать тонкую рамку по форме окна —
     * система сглаживает её сама (прямоугольная рамка, нарисованная приложением, торчала из-за округлых углов).
     * На Windows 10 углы остаются прямыми, вызовы безвредны.
     */
    fun applyRounded(window: java.awt.Window, border: Color): Boolean {
        val d = dwm ?: return true
        return try {
            val hwnd = Native.getComponentPointer(window) ?: return false
            d.DwmSetWindowAttribute(hwnd, 33, IntByReference(2), 4) // DWMWA_WINDOW_CORNER_PREFERENCE = DWMWCP_ROUND
            d.DwmSetWindowAttribute(hwnd, 34, IntByReference(colorRef(border)), 4) // DWMWA_BORDER_COLOR
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** true — применено (или делать нечего: не Windows). false — окно ещё не готово, повторить позже. */
    fun apply(window: java.awt.Window, bg: Color, fg: Color, borderNone: Boolean = false): Boolean {
        val d = dwm ?: return true
        return try {
            val hwnd = Native.getComponentPointer(window) ?: return false
            val dark = if (bg.luminance() < 0.5f) 1 else 0
            d.DwmSetWindowAttribute(hwnd, 20, IntByReference(dark), 4) // DWMWA_USE_IMMERSIVE_DARK_MODE
            d.DwmSetWindowAttribute(hwnd, 19, IntByReference(dark), 4) // то же для сборок до 20H1
            d.DwmSetWindowAttribute(hwnd, 35, IntByReference(colorRef(bg)), 4) // цвет заголовка (Win 11)
            d.DwmSetWindowAttribute(hwnd, 36, IntByReference(colorRef(fg)), 4) // цвет текста заголовка
            // цвет рамки; DWMWA_COLOR_NONE (0xFFFFFFFE) — рамки нет совсем (большой плеер)
            d.DwmSetWindowAttribute(hwnd, 34, IntByReference(if (borderNone) -2 else colorRef(bg)), 4)
            true
        } catch (_: Throwable) {
            false
        }
    }
}

/** Для своей полосы: скруглённые углы (Windows 11) и тонкая сглаженная рамка по форме окна от самой системы. */
fun applyRoundedFrame(window: java.awt.Window, border: Color): Boolean = NativeTitleBar.applyRounded(window, border)

/**
 * Красит фон окна и всех его вложенных компонентов (в том числе холста Skia) в цвет темы:
 * при растягивании за край Windows показывает этот цвет, пока приложение дорисовывает кадр,
 * поэтому вместо белых прямоугольников виден фон приложения.
 */
fun paintWindowBackground(window: java.awt.Window, color: Color) {
    val argb = java.awt.Color(color.toArgb())
    fun paint(c: java.awt.Component) {
        c.background = argb
        if (c is java.awt.Container) c.components.forEach { paint(it) }
    }
    paint(window)
}
