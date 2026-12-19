@file:OptIn(
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package dev.ftune.player

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.ExperimentalComposeUiApi

/** Левая рейка вкладок. */
@Composable
internal fun ScreenNavRail(s: ScreenState) {
    with(s) {
        NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp)) {
            Spacer(Modifier.weight(1f))
            RailTab(tab == 0, Icons.Rounded.Home, tr("Главная")) { tab = 0; homeOpen = false }
            RailTab(tab == 2, Icons.Rounded.Search, tr("Поиск")) {
                // кнопка слева — обычная вкладка в границах интерфейса, как «Библиотека»
                searchSheet = false
                searchOpen = false
                dlOpen = false
                tab = 2
                searchFocusPending = true
            }
            RailTab(tab == 4, Icons.Rounded.History, tr("История")) { tab = 4 }
            RailTab(tab == 3, Icons.Rounded.Settings, tr("Настройки")) { tab = 3 }
            Spacer(Modifier.weight(1f))
        }
    }
}
