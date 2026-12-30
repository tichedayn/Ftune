package dev.ftune.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Общий переключатель типа поиска для Android и Desktop.
 * Логика запуска поиска остаётся у вызывающей стороны.
 */
@Composable
fun SearchKindSelector(
    selected: SearchKind,
    onSelected: (SearchKind) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SearchKind.values().filter { it.selectable }.forEach { kind ->
            FilterChip(
                selected = selected == kind,
                onClick = { if (selected != kind) onSelected(kind) },
                label = { Text(kind.label) },
                leadingIcon = {
                    Icon(
                        when (kind) {
                            SearchKind.VIDEOS -> Icons.Rounded.Videocam
                            SearchKind.SOUNDCLOUD -> Icons.Rounded.Cloud
                            else -> Icons.Rounded.MusicNote
                        },
                        null, Modifier.size(FilterChipDefaults.IconSize)
                    )
                }
            )
        }
    }
}
