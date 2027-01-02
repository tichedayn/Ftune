package dev.ftune.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.ListItem
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import kotlin.math.roundToInt
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** Настройки чистого экрана. */
object CleanPrefs {
    var delaySec by mutableStateOf(30)
    var pulse by mutableStateOf(true)
    /** Сохраняет настройки; назначается платформой. */
    var persist: () -> Unit = {}
}

object UserActivity {
    var tick by mutableStateOf(0L)
        private set
    /** Сейчас показан «чистый экран». */
    var clean by mutableStateOf(false)
    /** Открыт из меню: движение мыши его не закрывает, только нажатие. */
    var manual by mutableStateOf(false)
    fun close() { manual = false; clean = false; touch() }
    fun touch() { tick++ }
}

/** Любое движение указателя, нажатие или прокрутка считается действием. */
fun Modifier.trackActivity(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        var last = Offset.Unspecified
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val c = event.changes.firstOrNull() ?: continue
            // при перерисовке система шлёт «движения» на том же месте — это не действие
            if (c.position != last || c.pressed || c.previousPressed || event.type == PointerEventType.Scroll) {
                last = c.position
                UserActivity.touch()
            }
        }
    }
}

/** После заданного времени бездействия (или из меню) плавно оставляет только обложку, название с автором и таймлайн. */
@Composable
fun CleanScreen(
    enabled: Boolean,
    title: String,
    artist: String,
    background: @Composable () -> Unit,
    cover: @Composable (Modifier) -> Unit,
    timeline: @Composable () -> Unit,
    beat: () -> Float = { 0f }
) {
    val delaySec = CleanPrefs.delaySec
    LaunchedEffect(enabled, delaySec) {
        UserActivity.clean = false
        if (enabled) snapshotFlow { UserActivity.tick }.collectLatest {
            UserActivity.clean = false
            delay(delaySec * 1000L)
            UserActivity.clean = true
        }
    }
    DisposableEffect(Unit) { onDispose { UserActivity.clean = false; UserActivity.manual = false } }
    AnimatedVisibility(UserActivity.manual || UserActivity.clean, enter = fadeIn(tween(1200)), exit = fadeOut(tween(350))) {
        Surface(Modifier.fillMaxSize()) {
            val glow = MaterialTheme.colorScheme.primary
            val tap = remember { MutableInteractionSource() }
            Box(
                Modifier.fillMaxSize().clickable(interactionSource = tap, indication = null) { UserActivity.close() },
                contentAlignment = Alignment.Center
            ) {
                background()
                if (CleanPrefs.pulse && Pulse.enabled) Box(Modifier.fillMaxSize().drawBehind {
                    val a = (0.4f * beat()).coerceIn(0f, 0.6f)
                    drawRect(Brush.radialGradient(listOf(glow.copy(alpha = a), Color.Transparent)))
                })
                Column(
                    Modifier.widthIn(max = 640.dp).fillMaxSize().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        cover(Modifier.size(minOf(maxWidth, maxHeight, 520.dp)).graphicsLayer {
                            val k = if (CleanPrefs.pulse && Pulse.enabled && Pulse.bounce) 1f + 0.04f * beat() else 1f
                            scaleX = k
                            scaleY = k
                        })
                    }
                    Spacer(Modifier.height(24.dp))
                    Text(
                        title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
                    )
                    if (artist.isNotEmpty()) Text(
                        artist, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(16.dp))
                    timeline()
                }
            }
        }
    }
}

/** Блок настроек «Чистый экран»: параметры спрятаны внутри и раскрываются по нажатию. */
@Composable
fun CleanScreenSection(switch: @Composable (checked: Boolean, onChange: (Boolean) -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ListItem(
        modifier = Modifier.clickable { open = !open },
        headlineContent = { Text(tr("Чистый экран")) },
        supportingContent = { Text(tr("Задержка и пульс")) },
        trailingContent = { Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null) }
    )
    AnimatedVisibility(open) {
        Column(Modifier.padding(start = 16.dp)) {
            ListItem(
                headlineContent = { Text(tr("Включается через {0} с", CleanPrefs.delaySec)) },
                supportingContent = {
                    MiniSlider(
                        CleanPrefs.delaySec.toFloat(),
                        { CleanPrefs.delaySec = (it / 5).roundToInt() * 5 },
                        5f..120f,
                        onValueChangeFinished = { CleanPrefs.persist() }
                    )
                }
            )
            ListItem(
                headlineContent = { Text(tr("Пульс на чистом экране")) },
                supportingContent = { Text(tr("Работает, когда включён пульс под музыку")) },
                trailingContent = { switch(CleanPrefs.pulse) { CleanPrefs.pulse = it; CleanPrefs.persist() } }
            )
        }
    }
}
