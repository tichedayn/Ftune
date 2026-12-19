package dev.ftune.player

import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.sp

/** Пункт правой панели вкладок. */
@Composable
internal fun RailTab(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    NavigationRailItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, label, Modifier.popOnChange(selected)) },
        label = { Text(label, fontSize = 10.sp, maxLines = 1, softWrap = false) }
    )
}
