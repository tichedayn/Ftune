package dev.ftune.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Видно ли окно: свёрнуто в панель задач или спрятано в трей — анимации (пульс, ползунок) не гоняем. */
object WindowActivity {
    var active by mutableStateOf(true)
}
