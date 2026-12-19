@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.ftune.player

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable

/** Состояние, которое переживает пересоздание активности (rememberSaveable); создаётся в Screen() и передаётся в ScreenState. */
internal class ScreenSaved(
    val activeGroup: MutableState<String?>,
    val libQuery: MutableState<String>,
    val tab: MutableIntState,
    val homeOpen: MutableState<Boolean>,
    val homeKey: MutableState<String>,
    val kind: MutableState<SearchKind>
)
