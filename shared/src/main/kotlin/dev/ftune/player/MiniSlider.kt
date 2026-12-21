package dev.ftune.player

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/** Компактный ползунок: тонкая дорожка и маленький бегунок (стандартный Slider слишком крупный). */
@Composable
fun MiniSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    onValueChangeFinished: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val track = scheme.onSurface.copy(alpha = 0.16f)
    val fill = scheme.primary
    val change by rememberUpdatedState(onValueChange)
    val finished by rememberUpdatedState(onValueChangeFinished)
    val span = valueRange.endInclusive - valueRange.start
    val frac = if (span > 0f) ((value - valueRange.start) / span).coerceIn(0f, 1f) else 0f

    fun pick(x: Float, width: Float) {
        val f = if (width > 0f) (x / width).coerceIn(0f, 1f) else 0f
        change(valueRange.start + f * span)
    }

    Box(
        modifier.fillMaxWidth().height(22.dp)
            .pointerInput(Unit) {
                detectTapGestures { o -> pick(o.x, size.width.toFloat()); finished() }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { o -> pick(o.x, size.width.toFloat()) },
                    onDragEnd = { finished() },
                    onDragCancel = { finished() },
                    onDrag = { c, _ -> c.consume(); pick(c.position.x, size.width.toFloat()) }
                )
            }
            .drawBehind {
                val h = 3.dp.toPx()
                val r = 6.dp.toPx()
                val y = size.height / 2f
                val w = size.width - 2 * r
                drawRoundRect(track, Offset(r, y - h / 2), Size(w, h), CornerRadius(h / 2))
                drawRoundRect(fill, Offset(r, y - h / 2), Size(w * frac, h), CornerRadius(h / 2))
                drawCircle(fill, r, Offset(r + w * frac, y))
            }
    )
}
