package dev.ftune.player

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** Мягкий «туман» по краям списка: только с той стороны, куда ещё можно прокрутить. */
internal fun Modifier.edgeFade(state: LazyListState): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val edge = 28.dp.toPx()
        if (state.canScrollBackward) drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, edge), blendMode = BlendMode.DstIn)
        if (state.canScrollForward) drawRect(
            Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - edge, size.height), blendMode = BlendMode.DstIn)
    }
