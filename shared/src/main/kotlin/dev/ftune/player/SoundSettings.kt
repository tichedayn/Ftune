package dev.ftune.player

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

/** Блок «Звук» в настройках: эквалайзер и кроссфейд, каждый со своим выключателем. */
@Composable
fun SoundSettings(
    /** Переключатель: на ПК — компактный SmallSwitch, на Android — обычный. */
    switch: @Composable (checked: Boolean, onChange: (Boolean) -> Unit) -> Unit = { c, f -> Switch(checked = c, onCheckedChange = f) },
    /** На ПК кроссфейд есть не у всех форматов (flac, ogg идут другим движком) — это нужно сказать в описании. */
    crossfadeLimited: Boolean = false
) {
    // любое изменение AudioFx (в том числе после импорта копии) перерисовывает блок
    var rev by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val l: () -> Unit = { rev++ }
        AudioFx.listeners += l
        onDispose { AudioFx.listeners -= l }
    }
    @Suppress("UNUSED_VARIABLE") val subscribe = rev

    val eqOn = AudioFx.eqEnabled
    val gains = AudioFx.gains
    val xfOn = AudioFx.crossfadeEnabled
    val sec = AudioFx.crossfadeSec

    ListItem(
        headlineContent = { Text(tr("Эквалайзер")) },
        supportingContent = {
            Text(
                if (eqOn) tr("10 полос, от −12 до +12 дБ")
                else tr("Выключен. Включите, чтобы подстроить низкие, средние и высокие частоты")
            )
        },
        trailingContent = { switch(eqOn) { AudioFx.setEqEnabled(it) } }
    )
    if (eqOn) EqualizerPanel(gains)

    ListItem(
        headlineContent = { Text(tr("Кроссфейд треков")) },
        supportingContent = {
            Text(
                if (xfOn && crossfadeLimited) tr("Конец трека плавно переходит в начало следующего. Работает для mp3, m4a, aac и wav; flac и ogg переключаются без наложения")
                else if (xfOn) tr("Конец трека плавно переходит в начало следующего")
                else tr("Выключен. Треки сменяют друг друга без наложения")
            )
        },
        trailingContent = { switch(xfOn) { AudioFx.setCrossfadeEnabled(it) } }
    )
    if (xfOn) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text(
                tr("Длительность перехода: {0} с", sec),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Slider(
                value = sec.toFloat(),
                onValueChange = { AudioFx.setCrossfadeSec(it.roundToInt(), commit = false) },
                onValueChangeFinished = { AudioFx.setCrossfadeSec(AudioFx.crossfadeSec, commit = true) },
                valueRange = AudioFx.MIN_FADE_SEC.toFloat()..AudioFx.MAX_FADE_SEC.toFloat(),
                steps = AudioFx.MAX_FADE_SEC - AudioFx.MIN_FADE_SEC - 1
            )
        }
    }
}

@Composable
private fun EqualizerPanel(gains: FloatArray) {
    val selected = AudioFx.PRESETS.indexOfFirst { it.gains.contentEquals(gains) }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AudioFx.PRESETS.forEachIndexed { i, p ->
            FilterChip(
                selected = i == selected,
                onClick = { AudioFx.setGains(p.gains, commit = true) },
                label = { Text(tr(p.title)) }
            )
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        for (i in gains.indices) {
            EqBand(
                label = freqLabel(AudioFx.FREQS[i]),
                value = gains[i],
                onValue = { v ->
                    val g = AudioFx.gains.copyOf()
                    g[i] = v
                    AudioFx.setGains(g, commit = false)
                },
                onCommit = { AudioFx.setGains(AudioFx.gains, commit = true) }
            )
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = { AudioFx.setGains(FloatArray(AudioFx.FREQS.size), commit = true) }, enabled = !AudioFx.isFlat(gains)) {
            Text(tr("Сбросить"))
        }
    }
}

private fun freqLabel(hz: Int): String = if (hz >= 1000) "${hz / 1000}k" else hz.toString()

private fun dbText(v: Float): String {
    val r = (v * 2).roundToInt() / 2f
    return when {
        r == 0f -> "0"
        r == r.toInt().toFloat() -> (if (r > 0) "+" else "") + r.toInt()
        else -> (if (r > 0) "+" else "") + r
    }
}

/** Вертикальный ползунок одной полосы: нажатие и перетаскивание задают усиление, шаг 0,5 дБ. */
@Composable
private fun EqBand(label: String, value: Float, onValue: (Float) -> Unit, onCommit: () -> Unit) {
    val active = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    val zero = MaterialTheme.colorScheme.outline
    val onValueNow by rememberUpdatedState(onValue)
    val onCommitNow by rememberUpdatedState(onCommit)
    Column(Modifier.width(44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(dbText(value), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Box(
            Modifier
                .width(44.dp)
                .height(150.dp)
                .pointerInput(Unit) {
                    val pad = 10.dp.toPx()
                    awaitPointerEventScope {
                        var down = false
                        while (true) {
                            val ev = awaitPointerEvent()
                            val c = ev.changes.firstOrNull() ?: continue
                            if (c.pressed) {
                                down = true
                                val h = size.height - 2 * pad
                                val frac = 1f - ((c.position.y - pad) / h).coerceIn(0f, 1f)
                                var v = AudioFx.MIN_DB + frac * (AudioFx.MAX_DB - AudioFx.MIN_DB)
                                v = (v * 2).roundToInt() / 2f
                                if (abs(v) < 0.5f) v = 0f
                                onValueNow(v)
                                c.consume()
                            } else if (down) {
                                down = false
                                onCommitNow()
                            }
                        }
                    }
                }
                .drawBehind {
                    val pad = 10.dp.toPx()
                    val cx = size.width / 2
                    val h = size.height - 2 * pad
                    val cy = pad + h / 2
                    val frac = ((value - AudioFx.MIN_DB) / (AudioFx.MAX_DB - AudioFx.MIN_DB)).coerceIn(0f, 1f)
                    val ty = pad + h * (1f - frac)
                    drawLine(track, Offset(cx, pad), Offset(cx, pad + h), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                    drawLine(zero, Offset(cx - 9.dp.toPx(), cy), Offset(cx + 9.dp.toPx(), cy), strokeWidth = 1.dp.toPx())
                    drawLine(active, Offset(cx, cy), Offset(cx, ty), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(active, radius = 7.dp.toPx(), center = Offset(cx, ty))
                }
        )
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}
