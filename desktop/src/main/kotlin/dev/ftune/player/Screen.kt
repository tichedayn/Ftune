@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.ftune.player

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.ExperimentalComposeUiApi
import java.io.File

// ====================== Интерфейс ======================

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
fun Screen(
    dir: File,
    store: LibraryStore,
    player: Player,
    dark: Boolean,
    onToggleTheme: () -> Unit,
    onSetDark: (Boolean) -> Unit,
    theme: String = "classic",
    onSetTheme: (String) -> Unit = {},
    dynamicThemes: Boolean = false,
    onSetDynamicThemes: (Boolean) -> Unit = {},
    sharedUrl: String?,
    onSharedConsumed: () -> Unit,
    /** Высота полосы заголовка окна, лежащей поверх экрана. Плеер на весь экран заходит под неё. */
    topInset: Dp = 0.dp,
    onPlayerExpanded: (Boolean) -> Unit = {},
    /** Полоса заголовка окна; второй параметр — содержимое между названием и кнопками окна (поиск, загрузки). */
    titleBar: @Composable (transparent: Boolean, center: @Composable () -> Unit) -> Unit = { _, _ -> }
) {
    val scope = rememberCoroutineScope()
    val s = remember(store, player) { ScreenState(dir, store, player, scope) }
    s.dark = dark
    s.onToggleTheme = onToggleTheme
    s.onSetDark = onSetDark
    s.theme = theme
    s.onSetTheme = onSetTheme
    s.dynamicThemes = dynamicThemes
    s.onSetDynamicThemes = onSetDynamicThemes
    s.sharedUrl = sharedUrl
    s.onSharedConsumed = onSharedConsumed
    s.topInset = topInset
    s.onPlayerExpanded = onPlayerExpanded
    s.titleBar = titleBar
    s.systemDark = isSystemInDarkTheme()
    s.focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    s.listState = rememberLazyListState()

    ScreenEffects(s)
    ScreenRoot(s)
    ScreenDialogs(s)
}
