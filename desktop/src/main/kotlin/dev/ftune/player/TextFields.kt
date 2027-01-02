package dev.ftune.player

import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/**
 * Поле ввода для диалогов. Первое нажатие мышью в поле без фокуса только фокусировало его и не задавало
 * начало выделения: выделение тянулось от старой каретки, а не от места нажатия. Поэтому с [autoFocus] поле
 * получает фокус само при открытии диалога, и первое же нажатие работает как обычное. Каретка стоит в конце текста.
 * Внешние изменения строки (очистка, подстановка) подхватываются как обычно.
 */
@Composable
fun FtuneTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: @Composable (() -> Unit)? = null,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    autoFocus: Boolean = false
) {
    val focus = remember { FocusRequester() }
    if (autoFocus && enabled) {
        LaunchedEffect(Unit) { AppLog.logged("FtuneTextField.autoFocus") { focus.requestFocus() } }
    }
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val shown = if (field.text == value) field else TextFieldValue(value, TextRange(value.length))
    OutlinedTextField(
        value = shown,
        onValueChange = {
            field = it
            if (it.text != value) onValueChange(it.text)
        },
        modifier = modifier.focusRequester(focus).trackTextFocus(),
        label = label,
        singleLine = singleLine,
        enabled = enabled
    )
}
