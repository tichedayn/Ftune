@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.ftune.player

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

/** Вкладка «Главная»: карточка плейлиста раскрывается в экран плейлиста. */
@Composable
internal fun ColumnScope.ScreenHomeTab(s: ScreenState) {
    with(s) {
        val current = s.current

        // ======= «Главная»: карточка плейлиста раскрывается в экран плейлиста, всё в одной вкладке =======
        SharedTransitionLayout(Modifier.weight(1f).fillMaxWidth()) {
            AnimatedContent(
                targetState = homeOpen,
                transitionSpec = {
                    val spec = if (targetState) {
                        // без scaleIn: масштабирование всего живого экрана на каждом кадре и давало лаги при открытии
                        fadeIn(tween(260, delayMillis = 40)) togetherWith fadeOut(tween(160))
                    } else {
                        fadeIn(tween(260)) togetherWith fadeOut(tween(200))
                    }
                    spec using null
                },
                label = "home-open"
            ) { open ->
                CompositionLocalProvider(LocalSharedNav provides SharedNav(this@SharedTransitionLayout, this@AnimatedContent, homeKey)) {
                    if (!open) {
                        // ========================= Вкладка «Главная» =========================
                        HomeTab(
                            modifier = Modifier.fillMaxSize(),
                            tracks = tracks,
                            playlists = groups,
                            customCovers = groupCovers,
                            onOpenPlaylist = { name ->
                                activeGroup = name
                                libSel = emptySet()
                                homeKey = name ?: SharedNav.ALL
                                homeOpen = true
                            },
                            onPlayPlaylist = playPlaylist,
                            onRenamePlaylist = { g -> activeGroup = g; renameText = g; renameGroupDialog = true },
                            onChangeCover = { g -> activeGroup = g; pickCoverLauncher.launch("image/*") },
                            onDeletePlaylist = { g -> activeGroup = g; deleteGroupDialog = true },
                            onCreatePlaylist = { name ->
                                store.addToGroup(name, emptyList())
                                groups = store.groups()
                            },
                            hasCurrent = current != null,
                            playingFrom = playingFrom,
                            isPlaying = isPlaying
                        )
                    } else {
                        Column(Modifier.fillMaxSize()) { ScreenLibraryBody(s) }
                    }
                }
            }
        }
    }
}
