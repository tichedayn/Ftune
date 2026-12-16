package dev.ftune.player

import androidx.compose.ui.draw.clip
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 24.dp, top = 16.dp, bottom = 6.dp)
    )
    // Фон карточки совпадает с фоном строк: иначе строка (ListItem) рисует свой прямоугольник
    // с острыми углами поверх скруглённой рамки
    OutlinedCard(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = ListItemDefaults.containerColor)
    ) {
        // подсветка строк при наведении обрезается по скруглённой рамке карточки
        Column(Modifier.clip(CardDefaults.outlinedShape).padding(vertical = 4.dp), content = content)
    }
}

/** Строка, которая по нажатию раскрывает содержимое. [forceOpen] — пока есть что показать. */
@Composable
fun Expandable(title: String, forceOpen: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text(title) },
        trailingContent = { Text(if (open || forceOpen) "▲" else "▼") },
        modifier = Modifier.clickable { open = !open }
    )
    if (open || forceOpen) Column(content = content)
}
