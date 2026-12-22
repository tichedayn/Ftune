package dev.ftune.player

import androidx.compose.material.icons.rounded.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/** Таймер сна: ставит музыку на паузу, когда время вышло. Вызывать из UI-потока. */
object SleepTimer {
    var onExpire: (() -> Unit)? = null
    var minutesLeft by mutableStateOf<Int?>(null)
        private set
    private var endsAt = 0L
    private val timer = javax.swing.Timer(1000) { tick() }

    private fun tick() {
        val left = endsAt - System.currentTimeMillis()
        if (left <= 0) {
            cancel()
            onExpire?.invoke()
        } else {
            minutesLeft = ((left + 59_999) / 60_000).toInt()
        }
    }

    fun start(minutes: Int) {
        endsAt = System.currentTimeMillis() + minutes * 60_000L
        tick()
        timer.restart()
    }

    fun cancel() {
        timer.stop()
        minutesLeft = null
    }
}

@Composable
fun SleepTimerItem() {
    var menu by remember { mutableStateOf(false) }
    Box {
        ListItem(leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Bedtime, null) }, 
            headlineContent = { Text(tr("Таймер сна")) },
            supportingContent = {
                Text(SleepTimer.minutesLeft?.let { tr("Пауза через {0} мин", it) } ?: tr("Выключен"))
            },
            modifier = Modifier.clickable { menu = true }
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            for (m in listOf(15, 30, 45, 60, 90)) {
                DropdownMenuItem(leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Timer, null) }, text = { Text(tr("{0} минут", m)) }, onClick = { menu = false; SleepTimer.start(m) })
            }
            DropdownMenuItem(leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.TimerOff, null) }, text = { Text(tr("Выключить")) }, onClick = { menu = false; SleepTimer.cancel() })
        }
    }
}
