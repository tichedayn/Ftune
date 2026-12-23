package dev.ftune.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em

/** Название для экрана: пометки версии («instrumental», «remix») — мелко и тускло над последним словом. */
fun titleText(title: String, artist: String, dim: Color): AnnotatedString {
    val (main, marks) = splitVersionMarks(shownTitle(title, artist))
    return buildAnnotatedString {
        append(main)
        val (feat, versions) = marks.partition { it.startsWith("feat. ") }
        // гости — мелко в строке, регистр имён не меняется
        feat.firstOrNull()?.let {
            withStyle(SpanStyle(color = dim, fontSize = 0.75.em)) { append(" $it") }
        }
        if (versions.isNotEmpty()) {
            withStyle(SpanStyle(color = dim, fontSize = 0.62.em, baselineShift = BaselineShift.Superscript)) {
                // неразрывный пробел: пометка не переносится отдельно от последнего слова
                append("\u00A0" + versions.joinToString(", ").lowercase())
            }
        }
    }
}
