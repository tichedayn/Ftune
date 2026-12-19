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
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi

/** Выпадающая панель загрузок. */
@Composable
internal fun BoxScope.ScreenDownloadsSheet(s: ScreenState) {
    with(s) {
        val topInset = s.topInset

        TopSheet(
            visible = dlOpen,
            topInset = topInset,
            onDismiss = { dlOpen = false }
        ) {
            DownloadsPanel(
                modifier = Modifier.weight(1f).fillMaxWidth(),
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
