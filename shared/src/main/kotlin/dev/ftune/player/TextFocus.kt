package dev.ftune.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged

/** Фокус в текстовом поле: пока он там, «голые» клавиши окна (буквы, пробел…) уходят в поле, а не в горячие клавиши. */
object TextFocus {
    private val n = java.util.concurrent.atomic.AtomicInteger(0)
    val active: Boolean get() = n.get() > 0
    fun enter() { n.incrementAndGet() }
    fun leave() { n.updateAndGet { if (it > 0) it - 1 else 0 } }
}

/** Вешается на каждое текстовое поле. */
@Composable
fun Modifier.trackTextFocus(): Modifier {
    val had = remember { BooleanArray(1) }
    DisposableEffect(Unit) {
        onDispose { if (had[0]) { had[0] = false; TextFocus.leave() } }
    }
    return this.onFocusChanged { s ->
        if (s.hasFocus != had[0]) {
            had[0] = s.hasFocus
            if (s.hasFocus) TextFocus.enter() else TextFocus.leave()
        }
    }
}
