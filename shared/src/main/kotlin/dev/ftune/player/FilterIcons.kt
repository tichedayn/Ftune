package dev.ftune.player

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.vector.ImageVector

/** Значок варианта сортировки: по смыслу, а не просто галочка. */
fun LibSort.icon(): ImageVector = when (this) {
    LibSort.NAME_ASC, LibSort.NAME_DESC -> Icons.Rounded.SortByAlpha
    LibSort.ARTIST -> Icons.Rounded.Person
    LibSort.NEWEST -> Icons.Rounded.NewReleases
    LibSort.OLDEST -> Icons.Rounded.History
    LibSort.RECENT_PLAYED -> Icons.Rounded.Schedule
    LibSort.MOST_PLAYED -> Icons.Rounded.TrendingUp
    LibSort.SIZE -> Icons.Rounded.Storage
}

/** Значок пресета эквалайзера (по названию в списке [AudioFx.PRESETS]). */
fun presetIcon(title: String): ImageVector = when (title) {
    "Плоский" -> Icons.Rounded.Remove
    "Бас" -> Icons.Rounded.Speaker
    "Высокие" -> Icons.Rounded.GraphicEq
    "Голос" -> Icons.Rounded.Mic
    "Рок" -> Icons.Rounded.Bolt
    "Поп" -> Icons.Rounded.Celebration
    "Электроника" -> Icons.Rounded.Equalizer
    "Классика" -> Icons.Rounded.Piano
    else -> Icons.Rounded.MusicNote
}
