@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.ftune.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

/** Экран загрузок поверх содержимого. */
@Composable
internal fun ScreenDownloadsOverlay(s: ScreenState) {
    with(s) {
        if (dlOpen) {
            BackHandler { dlOpen = false }
            Surface(Modifier.fillMaxSize()) {
                DownloadsPanel(
                    modifier = Modifier.fillMaxSize().statusBarsPadding(),
                    downloads = dl,
                    activeProgress = activeProgress,
                    onStopDownloads = stopDownloads,
                    onRetry = retryEntry,
                    onRetryFailed = retryFailed,
                    onFindInSearch = findInSearch,
                    onDismiss = dismissEntry,
                    onClearFinished = clearFinished,
                    onGoSearch = {
                        dlOpen = false
                        openSearch()
                    },
                    onClose = { dlOpen = false }
                )
            }
        }
    }
}
