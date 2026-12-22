@file:OptIn(
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package dev.ftune.player

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.ExperimentalComposeUiApi
import java.io.File

/** Побочные эффекты экрана (в том же порядке, как они шли внутри Screen()). */
@Composable
internal fun ScreenEffects(s: ScreenState) {
    with(s) {
        val sharedUrl = s.sharedUrl
        val onSharedConsumed = s.onSharedConsumed
        val onPlayerExpanded = s.onPlayerExpanded
        val focusManager = s.focusManager
        val libraryShown = s.libraryShown
        val current = s.current

        // язык ставится сразу, до первого кадра, а не после него
        remember(store) { setAppLanguage(store.language) }

        SideEffect { setAppLanguage(appLanguage) }

        LaunchedEffect(expanded) { onPlayerExpanded(expanded) }

        LaunchedEffect(volume) {
            while (true) {
                volume.sync()
                kotlinx.coroutines.delay(300)
            }
        }

        LaunchedEffect(tab) { if (tab == 1) tab = 0 else if (tab != 0) homeOpen = false }

        // после закрытия, когда анимация уже прошла, выбор плейлиста сбрасывается (во вкладке «Библиотека» снова «Все»)
        LaunchedEffect(homeOpen) {
            if (!homeOpen) {
                // сброс — только когда анимация возврата уже закончилась, иначе список под ней перестраивается
                delay(250)
                if (!homeOpen && tab == 0) { activeGroup = null; libSel = emptySet() }
            }
        }

        LaunchedEffect(tab) { if (tab == 2) searchOpen = false }

        // Окно поиска открыто (любым способом) — вводить запрос можно только в строке сверху, она раскрыта
        LaunchedEffect(searchSheet) { if (searchSheet) searchOpen = true }

        LaunchedEffect(dl) {
            val now = System.currentTimeMillis()
            lastDlActivity = now
            dlClock = now
            delay(121_000)
            dlClock = System.currentTimeMillis()
        }

        LaunchedEffect(player) {
            queue.shuffle = shuffle
            player.shuffleModeEnabled = shuffle
            player.volume = store.volume
            queue.applyRepeat(repeatMode)
        }

        LaunchedEffect(playingFrom) { store.lastSource = playingFrom }

        // Запуск приложения: возвращаем трек и секунду, на которых остановились в прошлый раз (на паузе, звук не включаем)
        LaunchedEffect(player) {
            if (player.currentMediaItem != null) return@LaunchedEffect
            val base = store.lastTrack ?: return@LaunchedEffect
            val src = store.lastSource
            val inGroup = src?.let { g -> groups[g]?.toSet() }
            var list = if (inGroup != null) tracks.filter { it.title in inGroup } else tracks
            var idx = list.indexOfFirst { it.title == base }
            if (idx < 0 && inGroup != null) {
                list = tracks
                idx = list.indexOfFirst { it.title == base }
                playingFrom = null
            }
            if (idx < 0) return@LaunchedEffect
            if (inGroup == null && src != null) playingFrom = null
            queue.restore(list.map { it.toItem() }, idx, store.lastPos)
        }

        // Запоминаем текущий трек и позицию каждые несколько секунд (на случай, если приложение закроют аварийно)
        LaunchedEffect(player) {
            var savedId: String? = null
            var savedPos = -1L
            while (true) {
                delay(4_000)
                val item = player.currentMediaItem ?: continue
                val pos = player.currentPosition
                if (item.mediaId == savedId && kotlin.math.abs(pos - savedPos) < 1_000) continue
                savedId = item.mediaId
                savedPos = pos
                store.savePlayback(File(item.mediaId).nameWithoutExtension, pos)
            }
        }

        // Аналог onResume на Android: сверяемся с файлами, когда окно снова в фокусе
        val windowFocused = LocalWindowInfo.current.isWindowFocused

        LaunchedEffect(windowFocused, tab) { if (windowFocused) refreshLibrary() }

        // поиск по библиотеке сбрасывается, когда уходим с неё
        LaunchedEffect(libraryShown) { if (!libraryShown) libQuery = "" }
        LaunchedEffect(tab, searchSheet) { if (tab != 2 && !searchSheet) closeImportResult() }

        DisposableEffect(player) {
            val l = object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }

                override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                    currentId = item?.mediaId
                }
            }
            player.addListener(l)
            onDispose { player.removeListener(l) }
        }

        LaunchedEffect(currentId, isPlaying) {
            val id = currentId ?: return@LaunchedEffect
            if (!isPlaying || historyCountedId == id) return@LaunchedEffect
            delay(5_000)
            if (currentId == id && tracks.any { it.file.absolutePath == id }) {
                historyCountedId = id
                store.addHistory(File(id).nameWithoutExtension)
                history = store.history()
            }
        }

        LaunchedEffect(sharedUrl) {
            if (sharedUrl != null) {
                url = sharedUrl
                openSearch()
                onSharedConsumed()
            }
        }

        LaunchedEffect(url) {
            val q = url.trim()
            if (q.length < 2 || q.startsWith("http")) {
                suggestions = emptyList()
                return@LaunchedEffect
            }
            delay(300)
            suggestions = withContext(Dispatchers.IO) { youtubeSuggestions(q) }
        }

        LaunchedEffect(groups, activeGroup) {
            val g = activeGroup
            if (g != null && g !in groups) activeGroup = null
        }

        // мини-плеер из трея работает с теми же перемешиванием, повтором и громкостью
        LaunchedEffect(shuffle, repeatMode) {
            TrayControls.shuffle = shuffle
            TrayControls.repeat = repeatMode
        }

        SideEffect {
            TrayControls.toggleShuffle = toggleShuffle
            TrayControls.cycleRepeat = cycleRepeat
            TrayControls.volume = volume
        }

        // Ушли с вкладки «Поиск» — строка, результаты, подсказки и выбор очищаются
        LaunchedEffect(tab, searchSheet) {
            if (tab != 2 && !searchSheet) {
                searchGen++
                cancelSearch()
                url = ""
                results = emptyList()
                nextPage = null
                searchedQuery = ""
                suggestions = emptyList()
                showSuggestions = false
                importedPlaylist = emptyList()
                playlistMatches = emptyMap()
                importKeys = emptySet()
                importTarget = null
                selected = emptySet()
                searching = false
                loadingMore = false
                error = null
                searchOpen = false
            }
        }

        LaunchedEffect(nearEnd, nextPage, results.size) {
            if ((tab == 2 || searchSheet) && nearEnd && nextPage != null && results.isNotEmpty()) loadMore()
        }

        // Esc — аналог системной кнопки «назад» на Android
        SideEffect {
            BackHost.handler = {
                when {
                    expanded -> { expanded = false; true }
                    dlOpen -> { dlOpen = false; true }
                    searchOpen -> { searchOpen = false; focusManager.clearFocus(); searchSheet = false; true }
                    searchSheet -> { searchSheet = false; true }
                    libraryShown && libSel.isNotEmpty() -> { libSel = emptySet(); true }
                    tab == 0 && homeOpen -> { homeOpen = false; true }
                    else -> false
                }
            }
        }
    }
}
