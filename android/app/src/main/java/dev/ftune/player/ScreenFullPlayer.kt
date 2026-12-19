@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.ftune.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*

/** Плеер на весь экран. */
@Composable
internal fun ScreenFullPlayer(s: ScreenState) {
    with(s) {
        val current = s.current

        AnimatedVisibility(
            visible = expanded,
            enter = slideInVertically { it },
            exit = slideOutVertically { it }
        ) {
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
                onDelete = { current?.let { t -> toDelete = t } },
                onEdit = { current?.let { t -> editTarget = t } },
                onOpenLocation = {
                    current?.let { t ->
                        if (!openTrackLocation(ctx, t.file, copyToMusic)) {
                            android.widget.Toast.makeText(
                                ctx, tr("Файл: {0}", t.file.absolutePath), android.widget.Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                },
                onToggleShuffle = toggleShuffle,
                onCycleRepeat = cycleRepeat,
                onClose = { expanded = false }
            )
        }
    }
}
