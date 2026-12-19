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
import java.io.File

/** Полное состояние экрана: все слои логики собраны в один класс. */
internal class ScreenState(
    d: File, st: LibraryStore, pl: Player, sc: kotlinx.coroutines.CoroutineScope
) : ScreenStateSearch(d, st, pl, sc)
