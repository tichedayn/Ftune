@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.ftune.player

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.media3.common.Player
import java.io.File

/** Полное состояние экрана: все слои логики собраны в один класс. */
internal class ScreenState(
    c: android.content.Context, d: File, st: LibraryStore, pl: Player, sc: kotlinx.coroutines.CoroutineScope, sv: ScreenSaved
) : ScreenStateSearch(c, d, st, pl, sc, sv)
