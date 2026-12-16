package dev.ftune.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Треугольник «играть» плавно перетекает в две полоски «паузы» и обратно. */
@Composable
fun PlayPauseIcon(isPlaying: Boolean, size: Dp, tint: Color = LocalContentColor.current) {
    val t by animateFloatAsState(if (isPlaying) 1f else 0f, tween(320, easing = FastOutSlowInEasing))
    val label = if (isPlaying) tr("Пауза") else tr("Играть")
    Canvas(Modifier.size(size).semantics { contentDescription = label }) {
        val unit = this.size.minDimension / 24f
        // Обе половинки лежат в ОДНОМ контуре и рисуются за один проход, а в «играть» заходят друг на друга:
        // иначе по границе двух отдельных фигур просвечивал шов, и треугольник казался разрезанным пополам.
        val play = floatArrayOf(
            8f, 5f, 14.2f, 8.95f, 14.2f, 15.05f, 8f, 19f,
            13f, 8.18f, 19f, 12f, 19f, 12f, 13f, 15.82f
        )
        val pause = floatArrayOf(
            6f, 5f, 10f, 5f, 10f, 19f, 6f, 19f,
            14f, 5f, 18f, 5f, 18f, 19f, 14f, 19f
        )
        val path = Path()
        for (half in 0 until 2) {
            for (i in 0 until 4) {
                val k = (half * 4 + i) * 2
                val x = (play[k] + (pause[k] - play[k]) * t) * unit
                val y = (play[k + 1] + (pause[k + 1] - play[k + 1]) * t) * unit
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
        }
        drawPath(path, tint)
    }
}

/** Значок сменился — старый уходит с поворотом, новый вкручивается на его место; цвет перетекает. */
@OptIn(ExperimentalAnimationApi::class)
@Composable
fun MorphIcon(
    icon: ImageVector,
    description: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current
) {
    val color by animateColorAsState(tint, tween(250))
    AnimatedContent(
        targetState = icon,
        transitionSpec = {
            (fadeIn(tween(220, delayMillis = 40)) + scaleIn(tween(260), initialScale = 0.4f)) togetherWith
                (fadeOut(tween(120)) + scaleOut(tween(200), targetScale = 0.4f))
        }
    ) { shown ->
        val turn by transition.animateFloat({ tween(260, easing = FastOutSlowInEasing) }) {
            when (it) {
                EnterExitState.PreEnter -> -90f
                EnterExitState.Visible -> 0f
                EnterExitState.PostExit -> 90f
            }
        }
        Icon(shown, description, modifier.graphicsLayer { rotationZ = turn }, tint = color)
    }
}

/** 0 -> 1 каждый раз, когда меняется [key]; при первом показе не играет. */
@Composable
private fun replay(key: Any?, millis: Int): State<Float> {
    val anim = remember { Animatable(1f) }
    var last by remember { mutableStateOf(key) }
    LaunchedEffect(key) {
        if (key != last) {
            last = key
            anim.snapTo(0f)
            anim.animateTo(1f, tween(millis, easing = FastOutSlowInEasing))
        }
    }
    return anim.asState()
}

/** «Хлопок» при переключении: значок приседает и чуть перелетает размер. */
@Composable
fun Modifier.popOnChange(key: Any?): Modifier {
    val p = replay(key, 360)
    return graphicsLayer {
        val k = 1f - 0.3f * kotlin.math.sin(p.value * 2f * Math.PI.toFloat()) * (1f - p.value)
        scaleX = k
        scaleY = k
    }
}

/** Толчок в сторону перемотки; [direction] = -1 назад, 1 вперёд. */
@Composable
fun Modifier.nudgeOnChange(key: Int, direction: Int): Modifier {
    val p = replay(key, 300)
    return graphicsLayer {
        translationX = direction * 6.dp.toPx() * kotlin.math.sin(p.value * Math.PI.toFloat())
    }
}

@Composable
fun SkipIcon(icon: ImageVector, description: String, presses: Int, direction: Int, size: Dp) {
    Icon(icon, description, Modifier.size(size).nudgeOnChange(presses, direction))
}
