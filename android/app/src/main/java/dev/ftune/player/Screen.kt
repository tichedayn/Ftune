@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.ftune.player

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.Player
import java.io.File

@Composable
fun Screen(
    dir: File,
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
    resumeTick: Int
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { LibraryStore(ctx) }
    val saved = ScreenSaved(
        activeGroup = rememberSaveable { mutableStateOf<String?>(null) },
        libQuery = rememberSaveable { mutableStateOf("") },
        tab = rememberSaveable { mutableIntStateOf(0) },
        homeOpen = rememberSaveable { mutableStateOf(false) },
        homeKey = rememberSaveable { mutableStateOf(SharedNav.ALL) },
        kind = rememberSaveable { mutableStateOf(SearchKind.MUSIC) }
    )
    val s = remember(player) { ScreenState(ctx, dir, store, player, scope, saved) }
    s.dark = dark
    s.onToggleTheme = onToggleTheme
    s.onSetDark = onSetDark
    s.theme = theme
    s.onSetTheme = onSetTheme
    s.dynamicThemes = dynamicThemes
    s.onSetDynamicThemes = onSetDynamicThemes
    s.sharedUrl = sharedUrl
    s.onSharedConsumed = onSharedConsumed
    s.resumeTick = resumeTick
    s.systemDark = isSystemInDarkTheme()
    s.libListState = rememberLazyListState()
    s.listState = rememberLazyListState()

    ScreenEffects(s)
    ScreenRoot(s)
    ScreenDialogs(s)
}
