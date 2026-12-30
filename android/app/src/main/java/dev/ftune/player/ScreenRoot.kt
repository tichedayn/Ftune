@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.ftune.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

/** Корневая разметка экрана: заголовок, вкладки, мини-плеер, нижняя навигация и оверлеи. */
@Composable
internal fun ScreenRoot(s: ScreenState) {
    with(s) {
        val current = s.current
        val pendingSel = s.pendingSel

        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                ScreenHeader(s)

                ScreenStatusMessage(
                    visible = !searchSheet,
                    importing = importing,
                    info = info,
                    error = error,
                    onDismissInfo = { info = null },
                    onDismissError = { error = null }
                )

                Column(Modifier.weight(1f).fillMaxWidth()) {
                if (tab == 0) {
                    ScreenHomeTab(s)
                } else if (tab == 1) {
                    ScreenLibraryBody(s)
                } else if (tab == 2) {
                    // ========================= Вкладка «Поиск» =========================
                    ScreenSearchPane(s, Modifier.weight(1f))
                } else if (tab == 3) {
                    ScreenSettingsTab(s)
                } else {
                    ScreenHistoryTab(s)
                }
                }

                if (tab == 2 && pendingSel > 0) {
                    SelectionBar(
                        count = pendingSel,
                        onDownload = startBatch,
                        onClear = { selected = emptySet() }
                    )
                }

                UpdateBanner()
                if (current != null) PrefetchLyrics(player, current.title, current.artist, current.file)

                ScreenBottomNavigation(
                    tab = tab,
                    searchSheet = searchSheet,
                    homeOpen = homeOpen,
                    onOpenSearch = openSearch,
                    onSelectTab = { selectedTab ->
                        tab = selectedTab
                        if (selectedTab == 0) homeOpen = false
                    },
                    above = {
                        if (current != null) {
                            MiniPlayer(player, current, isPlaying, onOpen = { expanded = true })
                        }
                    }
                )
            }

            ScreenDownloadsOverlay(s)

            BackHandler(enabled = expanded) { expanded = false }
            ScreenFullPlayer(s)
        }
    }
}
