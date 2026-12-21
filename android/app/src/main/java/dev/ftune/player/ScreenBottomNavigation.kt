package dev.ftune.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay

/** Нижняя навигация Android. Состояние вкладок остаётся в Screen. */
@Composable
fun ScreenBottomNavigation(
    tab: Int,
    searchSheet: Boolean,
    homeOpen: Boolean,
    onOpenSearch: () -> Unit,
    onSelectTab: (Int) -> Unit,
    // Мини-плеер: стоит над панелью и уезжает вниз вместе с ней, а не висит, пока панель уходит
    above: @Composable () -> Unit = {}
) {
    val barHidden = tab == 0 && homeOpen
    val barBg by animateColorAsState(
        if (barHidden) MaterialTheme.colorScheme.surface else NavigationBarDefaults.containerColor,
        tween(250), label = "nav-bg"
    )
    // 0 — панель на месте, 1 — уехала вниз за край экрана. Это только сдвиг при отрисовке (graphicsLayer),
    // без перемеривания: плейлист открывается без лагов, а кнопки плавно уплывают вниз, а не исчезают.
    val slide by animateFloatAsState(
        if (barHidden) 1f else 0f,
        tween(if (barHidden) 340 else 300, easing = FastOutSlowInEasing),
        label = "nav-slide"
    )
    // Место под панель освобождается (и возвращается) одним скачком: перемерять экран каждый кадр нельзя.
    // На этот скачок приходится обратный сдвиг мини-плеера (см. ниже), поэтому глазом скачка не видно.
    var reserve by remember { mutableStateOf(!barHidden) }
    LaunchedEffect(barHidden) {
        if (barHidden) {
            delay(400)
            reserve = false
        } else {
            reserve = true
        }
    }
    var barHeight by remember { mutableIntStateOf(0) }
    Column {
        // Пока место занято, мини-плеер сдвигается вниз на высоту панели тем же `slide`, что и сама панель.
        // Когда место освободилось, плеер и так стоит на нижнем краю, сдвиг становится 0 в тот же кадр:
        // положение на экране не меняется, и плеер не падает рывком.
        Box(Modifier.zIndex(1f).graphicsLayer { translationY = if (reserve) slide * barHeight else 0f }) { above() }
        Column(Modifier.background(barBg).navigationBarsPadding()) {
            if (reserve) {
                // Фон панели рисует обёртка выше (barBg, он меняет цвет на месте), а сама панель прозрачная:
                // иначе при открытии плейлиста её собственный прямоугольник уплывал вниз отдельным «квадратом».
                // Вниз уезжают только кнопки и подписи.
                NavigationBar(
                    modifier = Modifier.onSizeChanged { barHeight = it.height }.graphicsLayer {
                        translationY = slide * (size.height + 48.dp.toPx())
                        alpha = 1f - 0.6f * slide
                    },
                    containerColor = Color.Transparent,
                    tonalElevation = 0.dp,
                    windowInsets = WindowInsets(0.dp)
                ) {
                    NavigationBarItem(
                        selected = tab == 0,
                        onClick = { onSelectTab(0) },
                        icon = { Icon(Icons.Rounded.Home, null) },
                        label = { Text(tr("Главная")) }
                    )
                    NavigationBarItem(
                        selected = tab == 2 || searchSheet,
                        onClick = onOpenSearch,
                        icon = { Icon(Icons.Rounded.Search, null) },
                        label = { Text(tr("Поиск")) }
                    )
                    NavigationBarItem(
                        selected = tab == 4,
                        onClick = { onSelectTab(4) },
                        icon = { Icon(Icons.Rounded.History, null) },
                        label = { Text(tr("История")) }
                    )
                    NavigationBarItem(
                        selected = tab == 3,
                        onClick = { onSelectTab(3) },
                        icon = { Icon(Icons.Rounded.Settings, null) },
                        label = { Text(tr("Настройки")) }
                    )
                }
            }
        }
    }
}
