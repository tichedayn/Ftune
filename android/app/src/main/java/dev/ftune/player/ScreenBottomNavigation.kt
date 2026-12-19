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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** Нижняя навигация Android. Состояние вкладок остаётся в Screen. */
@Composable
fun ScreenBottomNavigation(
    tab: Int,
    searchSheet: Boolean,
    homeOpen: Boolean,
    onOpenSearch: () -> Unit,
    onSelectTab: (Int) -> Unit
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
    Column(Modifier.background(barBg).navigationBarsPadding()) {
        AnimatedVisibility(
            visible = !barHidden,
            // Высота панели не анимируется кадр за кадром: пока играет переход плейлиста, это заставляло
            // перемеривать весь экран и сдвигать целевые границы общей обложки (главный источник лагов).
            // Панель сначала уезжает вниз (сдвиг), а место освобождается одним скачком в конце перехода;
            // при возврате место возвращается сразу, а панель выезжает снизу на своё место.
            enter = expandVertically(tween(1)),
            exit = shrinkVertically(tween(1, delayMillis = 400))
        ) {
            NavigationBar(
                modifier = Modifier.graphicsLayer {
                    translationY = slide * (size.height + 48.dp.toPx())
                    alpha = 1f - 0.6f * slide
                },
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
