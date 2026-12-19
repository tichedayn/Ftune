package dev.ftune.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.roundToInt

/**
 * Превращение нижней полосы в большой плеер: окно вырастает из полосы, обложка перелетает на своё место.
 * Большой плеер раскладывается один раз в полный размер, анимируется только отрисовка — без рывков.
 */
class PlayerMorph {
    val progress = Animatable(0f)
    var host by mutableStateOf(Rect.Zero)
    var bar by mutableStateOf<Rect?>(null)
    var smallCover by mutableStateOf<Rect?>(null)
    var bigCover by mutableStateOf<Rect?>(null)

    val hostModifier = Modifier.onGloballyPositioned { host = it.boundsInRoot() }
    val barModifier = Modifier.onGloballyPositioned { bar = it.boundsInRoot() }

    val smallCoverModifier = Modifier
        .onGloballyPositioned { smallCover = it.boundsInRoot() }
        .graphicsLayer { alpha = if (progress.value > 0f && bigCover != null) 0f else 1f }

    val bigCoverModifier = Modifier
        .onGloballyPositioned { bigCover = it.boundsInRoot() }
        .graphicsLayer { alpha = if (progress.value < 1f && smallCover != null) 0f else 1f }
}

private val MorphEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

@Composable
fun PlayerTransform(morph: PlayerMorph, expanded: Boolean, cover: File?, content: @Composable () -> Unit) {
    val shown by remember(morph) { derivedStateOf { morph.progress.value > 0f } }
    LaunchedEffect(expanded) {
        if (expanded) {
            // сначала даём большому плееру разложиться, чтобы тяжёлый первый кадр не съел начало анимации
            if (morph.progress.value == 0f) repeat(2) { withFrameNanos { } }
            morph.progress.animateTo(1f, tween(420, easing = MorphEasing))
        } else {
            morph.progress.animateTo(0f, tween(340, easing = MorphEasing))
        }
    }
    if (!expanded && !shown) return

    val image = rememberCover(cover, maxSide = 1280)
    val placeholder = MaterialTheme.colorScheme.surfaceVariant
    Box(
        Modifier.fillMaxSize().drawWithContent {
            val p = morph.progress.value
            val barTop = morph.bar?.let { it.top - morph.host.top } ?: size.height
            val radius = CornerRadius(24.dp.toPx() * (1f - p))
            val window = Path().apply {
                addRoundRect(RoundRect(0f, barTop * (1f - p), size.width, size.height, radius, radius))
            }
            clipPath(window) { this@drawWithContent.drawContent() }
        }
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = (morph.progress.value * 3f).coerceIn(0f, 1f) }) {
            content()
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val p = morph.progress.value
        val from = morph.smallCover ?: return@Canvas
        val to = morph.bigCover ?: return@Canvas
        if (p <= 0f || p >= 1f) return@Canvas
        val r = lerp(from, to, p).translate(-morph.host.left, -morph.host.top)
        val radius = CornerRadius((10f + 14f * p).dp.toPx())
        val shape = Path().apply { addRoundRect(RoundRect(r, radius)) }
        clipPath(shape) {
            if (image == null) {
                drawRect(placeholder, r.topLeft, r.size)
            } else {
                val side = minOf(image.width, image.height)
                drawImage(
                    image,
                    srcOffset = IntOffset((image.width - side) / 2, (image.height - side) / 2),
                    srcSize = IntSize(side, side),
                    dstOffset = IntOffset(r.left.roundToInt(), r.top.roundToInt()),
                    dstSize = IntSize(r.width.roundToInt(), r.height.roundToInt()),
                    filterQuality = FilterQuality.Medium
                )
            }
        }
    }
}
