@file:OptIn(
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package dev.ftune.player

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi

/** Вкладка «Главная»: карточка плейлиста раскрывается в экран плейлиста. */
@Composable
internal fun ColumnScope.ScreenHomeTab(s: ScreenState) {
    with(s) {
        // ======= «Главная»: карточка плейлиста раскрывается в экран плейлиста, всё в одной вкладке =======
        SharedTransitionLayout(Modifier.weight(1f).fillMaxWidth()) {
            AnimatedContent(
                targetState = homeOpen,
                transitionSpec = {
                    val spec = if (targetState) {
                        // без scaleIn: масштабирование всего живого экрана на каждом кадре и давало лаги при открытии
                        fadeIn(tween(260, delayMillis = 40)) togetherWith fadeOut(tween(160))
                    } else {
                        fadeIn(tween(90)) togetherWith fadeOut(tween(60))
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
                            playingFrom = playingFrom,
                            hasCurrent = currentId != null,
                            isPlaying = isPlaying,
                            onRenamePlaylist = { g -> activeGroup = g; renameText = g; renameGroupDialog = true },
                            onChangeCover = { g ->
                                val picked = pickOpenFile(tr("Выберите картинку для обложки плейлиста"))
                                if (picked != null) scope.launch {
                                    val err = withContext(Dispatchers.IO) {
                                        try { store.setGroupCover(g, picked); null } catch (e: Exception) { e.message ?: e.toString() }
                                    }
                                    groupCovers = store.groupCovers()
                                    Toaster.show(err ?: tr("Обложка плейлиста изменена"))
                                }
                            },
                            onDeletePlaylist = { g -> activeGroup = g; deleteGroupDialog = true },
                            onCreatePlaylist = { name ->
                                store.addToGroup(name, emptyList())
                                groups = store.groups()
                            }
                        )
                    } else {
                        Column(Modifier.fillMaxSize()) { ScreenLibraryBody(s) }
                    }
                }
            }
        }
    }
}
