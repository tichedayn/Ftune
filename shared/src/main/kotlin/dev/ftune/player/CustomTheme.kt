package dev.ftune.player

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.*

/** Три цвета своей темы: фон, акцент, дополнительный (ARGB). */
object CustomColors {
    var colors by mutableStateOf(listOf(0xFF14141CL, 0xFF7C9CFFL, 0xFFFF8FB1L))
        private set
    private var save: (String) -> Unit = {}

    fun bind(saved: String?, onSave: (String) -> Unit) {
        saved?.split(",")?.mapNotNull { it.toLongOrNull() }?.takeIf { it.size == 3 }?.let { colors = it }
        save = onSave
    }

    fun set(i: Int, argb: Long) {
        colors = colors.toMutableList().also { it[i] = argb }
        save(colors.joinToString(","))
    }
}

/** Тематические группы для окна выбора темы. */
val themeGroups = listOf(
    "Основные" to "classic custom midnight graphite neon cyber galaxy steel smoke",
    "Тёплые" to "sunset coffee ruby honey tangerine dusk lava candy sand wine cherry plum amber ember citrus chocolate berry",
    "Холодные" to "violet ocean arctic aurora sky indigo teal glacier tokyo sapphire",
    "Природные" to "olive forest mint lime sage emerald",
    "Нежные" to "pastel sakura orchid peach lavender blush dawn"
)

private fun hsv(h: Float, s: Float, v: Float) = Color.hsv(h.coerceIn(0f, 359.9f), s, v)

@Composable
private fun ColorWheel(argb: Long, onPick: (Long) -> Unit) {
    val c = Color(argb)
    val hi = maxOf(c.red, c.green, c.blue)
    val d = hi - minOf(c.red, c.green, c.blue)
    val start = if (d == 0f) 0f else 60f * when (hi) {
        c.red -> ((c.green - c.blue) / d + 6f) % 6f
        c.green -> (c.blue - c.red) / d + 2f
        else -> (c.red - c.green) / d + 4f
    }
    var h by remember { mutableStateOf(start) }
    var s by remember { mutableStateOf(if (hi == 0f) 0f else d / hi) }
    var v by remember { mutableStateOf(hi) }
    fun emit() = onPick(hsv(h, s, v).toArgb().toLong() and 0xFFFFFFFFL)
    Canvas(Modifier.size(200.dp).pointerInput(Unit) {
        fun pick(p: Offset) {
            val r = size.width / 2f
            val x = p.x - r
            val y = p.y - r
            h = (atan2(y, x) * 180f / PI.toFloat() + 360f) % 360f
            s = (hypot(x, y) / r).coerceAtMost(1f)
            if (v < 0.05f) v = 1f
            emit()
        }
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            pick(down.position)
            drag(down.id) { it.consume(); pick(it.position) }
        }
    }) {
        drawCircle(Brush.sweepGradient((0..6).map { hsv(it * 60f % 360f, 1f, 1f) }))
        drawCircle(Brush.radialGradient(listOf(Color.White, Color.Transparent)))
        drawCircle(Color.Black.copy(alpha = 1f - v))
        val a = h * PI.toFloat() / 180f
        val at = center + Offset(cos(a), sin(a)) * (s * size.width / 2f)
        drawCircle(Color.Black, 10.dp.toPx(), at, style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx()))
        drawCircle(Color.White, 10.dp.toPx(), at, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
    }
    Text(tr("Яркость"))
    Slider(v, { v = it; emit() })
}

/** Три кружка-цвета; нажатие раскрывает колесо для выбранного. */
@Composable
fun CustomThemeEditor() {
    var open by remember { mutableStateOf(-1) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            listOf("Фон", "Акцент", "Второй").forEachIndexed { i, name ->
                Column(Modifier.clickable { open = if (open == i) -1 else i }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).background(Color(CustomColors.colors[i]))
                            .border(if (open == i) 4.dp else 1.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                    )
                    Text(tr(name))
                }
            }
        }
        androidx.compose.animation.AnimatedContent(open) { i ->
            if (i >= 0) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ColorWheel(CustomColors.colors[i]) { CustomColors.set(i, it) }
            }
        }
    }
}
