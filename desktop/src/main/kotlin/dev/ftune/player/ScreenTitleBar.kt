@file:OptIn(
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package dev.ftune.player

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.ExperimentalComposeUiApi

/** Полоса заголовка окна: поиск по центру и кнопка загрузок. */
@Composable
internal fun BoxScope.ScreenTitleBar(s: ScreenState) {
    with(s) {
        val titleBar = s.titleBar
        val current = s.current
        val isLink = s.isLink
        val busy = s.busy

        val windowW = with(androidx.compose.ui.platform.LocalDensity.current) {
            LocalWindowInfo.current.containerSize.width.toDp()
        }
        val dlVisible = dl.any { it.status != DlStatus.DONE } ||
                (dl.isNotEmpty() && dlClock - lastDlActivity < 120_000)
        val liveCount = dl.count { it.status == DlStatus.ACTIVE || it.status == DlStatus.QUEUED }
        val failedCount = dl.count { it.status == DlStatus.FAILED }
        // новая ошибка загрузки — короткое сообщение сверху (значок загрузок при этом красный)
        var seenFailed by remember { mutableIntStateOf(0) }
        LaunchedEffect(failedCount) {
            if (failedCount > seenFailed) Toaster.show(tr("Не удалось скачать: {0}. Подробности — в загрузках", failedCount))
            seenFailed = failedCount
        }
        val barAlpha by androidx.compose.animation.core.animateFloatAsState(
            if (UserActivity.clean) 0f else 1f, androidx.compose.animation.core.tween(900)
        )
        Box(Modifier.align(Alignment.TopStart).fillMaxWidth().graphicsLayer { alpha = barAlpha }) {
            titleBar(expanded) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                if (tab != 2) {
                Spacer(Modifier.width(DL_SLOT)) // зеркало кнопки загрузок: поиск остаётся ровно по центру
                TitleSearch(
                    modifier = Modifier.onGloballyPositioned { searchBounds = it.boundsInRoot() },
                    query = url,
                    onQueryChange = {
                        typeQuery(it)
                        if (it.isNotBlank()) openSearch()
                    },
                    open = searchOpen,
                    onOpenChange = {
                        if (it) {
                            searchOpen = true
                            openSearch() // нажали на поиск сверху — сразу открывается окно поиска, вкладка не меняется
                        } else if (!searchSheet) {
                            searchOpen = false // пока окно поиска открыто, строка сверху не сворачивается (клики по фильтрам и результатам)
                        }
                    },
                    isLink = isLink,
                    busy = busy,
                    onSubmit = {
                        if (url.isNotBlank() && !busy) {
                            if (!isLink) openSearch()
                            action()
                        }
                    },
                    collapsedWidth = if (windowW >= 620.dp) 190.dp else 32.dp,
                    // по центру, не заходя на кнопки окна справа (и симметрично слева)
                    expandedWidth = (windowW - 200.dp).coerceIn(40.dp, 420.dp)
                )
                }
                Box(Modifier.onGloballyPositioned { dlButtonBounds = it.boundsInRoot() }) {
                TitleDownloads(
                    visible = dlVisible,
                    liveCount = liveCount,
                    failedCount = failedCount,
                    doneCount = dl.count { it.status == DlStatus.DONE },
                    progress = activeProgress / 100f,
                    onClick = {
                        // кнопка загрузок работает как поиск: выезжает шторка, вкладка остаётся прежней
                        searchSheet = false
                        searchOpen = false
                        dlOpen = !dlOpen
                    }
                )
                }
              }
            }
        }
    }
}
