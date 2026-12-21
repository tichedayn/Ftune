@file:OptIn(
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package dev.ftune.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.ExperimentalComposeUiApi

/** Заголовок раздела и кнопка «Добавить треки». */
@Composable
internal fun ScreenHeader(s: ScreenState) {
    with(s) {
        val libraryShown = s.libraryShown

        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 20.dp, end = 8.dp, top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                when (tab) {
                    0 -> if (homeOpen) (activeGroup ?: tr("Библиотека")) else tr("Главная")
                    1 -> tr("Библиотека")
                    2 -> tr("Поиск")
                    3 -> tr("Настройки")
                    else -> tr("История")
                },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Кнопка не появляется и не пропадает рывком: уплывает вправо вместе с закрытием плейлиста
                AnimatedVisibility(
                    visible = libraryShown,
                    enter = slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it / 2 } + fadeIn(tween(240)),
                    exit = slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 2 } + fadeOut(tween(200))
                ) {
                    TextButton(onClick = addOwnTracks) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("Добавить треки"))
                    }
                }
                // Вкладка «Поиск»: справа от названия — импорт по ссылке (раньше был только в настройках)
                if (tab == 2) {
                    TextButton(onClick = { importDialog = true }, enabled = !importing) {
                        Text(tr("Ссылки"))
                    }
                }
                Spacer(Modifier.height(48.dp))
            }
        }
    }
}
