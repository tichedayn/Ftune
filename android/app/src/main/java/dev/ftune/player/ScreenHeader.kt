@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.ftune.player

import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Заголовок раздела и кнопки действий. */
@Composable
internal fun ScreenHeader(s: ScreenState) {
    with(s) {
        val current = s.current

        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp),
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
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            // Вкладка «Поиск»: справа — импорт по ссылке (раньше был только в настройках)
            if (tab == 2) {
                TextButton(onClick = { importDialog = true }, enabled = !importing) {
                    Text(tr("Ссылки"))
                }
            }
            // Кнопка загрузок видна, пока что-то качается, есть ошибки или недавно что-то менялось
            val dlVisible = dl.any { it.status != DlStatus.DONE } ||
                    (dl.isNotEmpty() && dlClock - lastDlActivity < 120_000)
            if (dlVisible) {
                val liveCount = dl.count { it.status == DlStatus.ACTIVE || it.status == DlStatus.QUEUED }
                val failedCount = dl.count { it.status == DlStatus.FAILED }
                val errColor = MaterialTheme.colorScheme.error
                val success = failedCount == 0 && liveCount == 0 && dl.any { it.status == DlStatus.DONE }
                val green = androidx.compose.ui.graphics.Color(0xFF34A853)
                // при ошибках значок краснеет, красное кольцо слегка пульсирует
                val pulse by androidx.compose.animation.core.rememberInfiniteTransition(label = "dl-err").animateFloat(
                    0.25f, 0.9f,
                    androidx.compose.animation.core.infiniteRepeatable(
                        androidx.compose.animation.core.tween(900),
                        androidx.compose.animation.core.RepeatMode.Reverse
                    ),
                    label = "dl-err-pulse"
                )
                // Один размер во всех состояниях; рамка, подсветка нажатия и кнопка совпадают по форме
                val ring = when {
                    failedCount > 0 -> errColor.copy(alpha = pulse)
                    success -> green
                    else -> MaterialTheme.colorScheme.outlineVariant
                }
                Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                    // значок-счётчик рисуется вне clip, чтобы круг его не обрезал
                    BadgedBox(badge = {
                        // обычный счётчик серый: красный только у ошибок
                        if (liveCount > 1) Badge(
                            Modifier.offset(x = (-2).dp, y = 2.dp),
                            containerColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            contentColor = MaterialTheme.colorScheme.surface
                        ) { Text("$liveCount", fontSize = 9.sp) }
                        else if (failedCount > 0) Badge(Modifier.offset(x = (-2).dp, y = 2.dp), containerColor = errColor) { Text("$failedCount", fontSize = 9.sp) }
                    }) {
                        Box(
                            Modifier.size(22.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .clickable(role = androidx.compose.ui.semantics.Role.Button) { dlOpen = true }
                                .border(1.5.dp, ring, androidx.compose.foundation.shape.CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Download, tr("Загрузки"),
                                modifier = Modifier.size(12.dp),
                                tint = when {
                                    failedCount > 0 -> errColor
                                    success -> green
                                    liveCount > 0 -> MaterialTheme.colorScheme.primary
                                    else -> LocalContentColor.current
                                }
                            )
                        }
                    }
                }
            } else {
                Spacer(Modifier.size(22.dp))
            }
        }
    }
}
