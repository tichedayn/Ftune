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
import androidx.compose.ui.ExperimentalComposeUiApi

/** Плеер на весь экран. */
@Composable
internal fun ScreenFullPlayer(s: ScreenState) {
    with(s) {
        val topInset = s.topInset
        val current = s.current

        PlayerTransform(morph, expanded, current?.cover) {
            FullPlayer(
                player = player,
                track = current,
                isPlaying = isPlaying,
                source = playingFrom ?: tr("Вся библиотека"),
                shuffle = shuffle,
                repeatMode = repeatMode,
                onAddToPlaylist = {
                    current?.let { t ->
                        newGroupName = ""
                        groupTargets = listOf(t.title)
                    }
                },
                onEdit = { current?.let { t -> editTarget = t } },
                onDelete = { current?.let { t -> toDelete = t } },
                onOpenLocation = {
                    current?.let { t ->
                        if (!openTrackLocation(t.file)) {
                            Toaster.show(tr("Файл: {0}", t.file.absolutePath))
                        }
                    }
                },
                onToggleShuffle = toggleShuffle,
                onCycleRepeat = cycleRepeat,
                volume = volume,
                morph = morph,
                onClose = { expanded = false },
                topInset = topInset
            )
        }
    }
}
