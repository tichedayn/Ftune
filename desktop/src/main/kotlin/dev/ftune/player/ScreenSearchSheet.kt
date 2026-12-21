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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.ExperimentalComposeUiApi

/** Выдвижное окно поиска. */
@Composable
internal fun BoxScope.ScreenSearchSheet(s: ScreenState) {
    with(s) {
        val topInset = s.topInset
        val busy = s.busy
        val pendingSel = s.pendingSel

        SearchPanel(
            visible = searchSheet,
            topInset = topInset,
            query = url,
            onQueryChange = {
                url = it
                showSuggestions = true
            },
            onSubmit = { if (url.isNotBlank() && !busy) action() },
            onDismiss = { searchSheet = false },
            onExpand = {
                searchSheet = false
                searchOpen = false
                tab = 2
                searchFocusPending = true
            },
            onBounds = { sheetBounds = it },
            showField = false, // ввод только в строке поиска сверху
            footer = {
                if (pendingSel > 0) {
                    SelectionBar(
                        count = pendingSel,
                        onDownload = startBatch,
                        onClear = { selected = emptySet() }
                    )
                }
            }
        ) {
            if (importing || info != null || error != null) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp)) {
                    if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
                    info?.let { DismissibleMessage(it, MaterialTheme.colorScheme.primary, { info = null }) }
                    error?.let { DismissibleMessage(it, MaterialTheme.colorScheme.error, { error = null }) }
                }
            }
            ScreenSearchPane(s, Modifier.weight(1f))
        }
    }
}
