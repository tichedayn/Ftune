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

/** Вкладка «История». */
@Composable
internal fun ColumnScope.ScreenHistoryTab(s: ScreenState) {
    with(s) {
        // ========================= Вкладка «История» =========================
        HistoryTab(
            modifier = Modifier.weight(1f),
            tracks = tracks,
            history = history,
            currentId = currentId,
            isPlaying = isPlaying,
            onPlay = { list, t ->
                if (t.file.absolutePath == currentId) {
                    // повторное нажатие на играющий трек — пауза / продолжить
                    if (isPlaying) player.pause() else player.play()
                } else {
                    playList(list, list.indexOfFirst { it.file.absolutePath == t.file.absolutePath }.coerceAtLeast(0))
                    playingFrom = tr("История")
                }
            }
        )
    }
}
