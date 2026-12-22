package dev.ftune.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Автоочистка названий и исполнителей у новых треков (при скачивании и добавлении своих файлов). */
object AutoNames {
    var enabled by mutableStateOf(true)
        private set
    @Volatile var persist: (() -> Unit)? = null

    fun restore(on: Boolean) { enabled = on }

    fun set(on: Boolean) {
        enabled = on
        persist?.invoke()
    }
}
