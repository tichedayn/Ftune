package dev.ftune.player

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.contentDescription

private object FullSpeedMotion : androidx.compose.ui.MotionDurationScale {
    override val scaleFactor: Float get() = 1f
}

/** Треугольник «играть» плавно превращается в две полоски «пауза». */
@Composable
fun PlayPauseIcon(
    isPlaying: Boolean,
    size: androidx.compose.ui.unit.Dp,
    tint: androidx.compose.ui.graphics.Color = androidx.compose.material3.LocalContentColor.current
) {
    val morph = remember { Animatable(if (isPlaying) 1f else 0f) }
    LaunchedEffect(isPlaying) {
        // Морфинг идёт и при отключённых в системе анимациях (энергосбережение, «удалить анимации»).
        withContext(FullSpeedMotion) {
            morph.animateTo(
                if (isPlaying) 1f else 0f,
                tween(320, easing = androidx.compose.animation.core.FastOutSlowInEasing)
            )
        }
    }
    androidx.compose.foundation.Canvas(
    Modifier
        .size(size)
        .semantics {
            this[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription] =
                listOf(if (isPlaying) tr("Пауза") else tr("Играть"))
        }
) {
        val t = morph.value
        val unit = this.size.minDimension / 24f
        val play = floatArrayOf(
            8f, 5f, 14.2f, 8.95f, 14.2f, 15.05f, 8f, 19f,
            13f, 8.18f, 19f, 12f, 19f, 12f, 13f, 15.82f
        )
        val pause = floatArrayOf(
            6f, 5f, 10f, 5f, 10f, 19f, 6f, 19f,
            14f, 5f, 18f, 5f, 18f, 19f, 14f, 19f
        )
        val path = androidx.compose.ui.graphics.Path()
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

@Composable
fun PlayingRing(playing: Boolean, corner: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val k by androidx.compose.animation.core.animateFloatAsState(if (playing) 1f else 0f, tween(400), label = "ring-k")
    if (k <= 0.01f) return
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "ring")
    val phase by t.animateFloat(
        0f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(
            tween(1800, easing = androidx.compose.animation.core.LinearEasing)
        ),
        label = "phase"
    )
    val color = MaterialTheme.colorScheme.primary
    androidx.compose.foundation.Canvas(modifier) {
        // две волны со сдвигом на полпериода
        for (shift in floatArrayOf(0f, 0.5f)) {
            val p = (phase + shift) % 1f
            val grow = 7.dp.toPx() * p
            val a = (1f - p) * 0.55f * k
            drawRoundRect(
                color.copy(alpha = a),
                topLeft = androidx.compose.ui.geometry.Offset(-grow, -grow),
                size = androidx.compose.ui.geometry.Size(size.width + grow * 2, size.height + grow * 2),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner.toPx() + grow),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx())
            )
        }
    }
}

@Composable
fun EqualizerOverlay(playing: Boolean, corner: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "eq")
    val periods = intArrayOf(520, 740, 610, 880)
    val phases = periods.mapIndexed { i, ms ->
        t.animateFloat(
            0.25f, 1f,
            androidx.compose.animation.core.infiniteRepeatable(
                tween(ms, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                androidx.compose.animation.core.RepeatMode.Reverse
            ),
            label = "bar$i"
        )
    }
    val level by androidx.compose.animation.core.animateFloatAsState(if (playing) 1f else 0.18f, tween(350), label = "eq-level")
    val color = MaterialTheme.colorScheme.primary
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.42f)),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.foundation.Canvas(Modifier.size(22.dp)) {
            val n = phases.size
            val gap = 3.dp.toPx()
            val w = (size.width - gap * (n - 1)) / n
            for (i in 0 until n) {
                val h = size.height * (0.2f + 0.8f * phases[i].value * level).coerceIn(0.12f, 1f)
                drawRoundRect(
                    color,
                    topLeft = androidx.compose.ui.geometry.Offset(i * (w + gap), size.height - h),
                    size = androidx.compose.ui.geometry.Size(w, h),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2)
                )
            }
        }
    }
}
