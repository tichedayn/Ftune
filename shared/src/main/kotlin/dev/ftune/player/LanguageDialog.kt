package dev.ftune.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale

/** Выбор языка: карточки со значком языка, выбранная подсвечена. */
@Composable
fun LanguageDialog(language: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    val systemRussian = Locale.getDefault().language in setOf("ru", "uk", "be", "kk")
    // id, значок (null — «как в системе»), название, пояснение
    val options = listOf(
        LanguageOption("system", null, tr("Как в системе"), if (systemRussian) "Русский" else "English"),
        LanguageOption("ru", "RU", "Русский", "Russian"),
        LanguageOption("en", "EN", "English", tr("Английский"))
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(Icons.Rounded.Language, tr("Язык приложения")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { option ->
                    val selected = language == option.id
                    val colors = MaterialTheme.colorScheme
                    Surface(
                        onClick = { onSelect(option.id); onDismiss() },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) colors.primary.copy(alpha = 0.14f) else colors.onSurface.copy(alpha = 0.05f),
                        border = if (selected) BorderStroke(1.5.dp, colors.primary) else null
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(40.dp)
                                    .background(if (selected) colors.primary else colors.onSurface.copy(alpha = 0.08f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                val tint = if (selected) colors.onPrimary else colors.onSurfaceVariant
                                if (option.badge == null) Icon(if (isAndroid) Icons.Rounded.PhoneAndroid else Icons.Rounded.Computer, null, tint = tint)
                                else Text(option.badge, color = tint, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(option.title, style = MaterialTheme.typography.titleMedium)
                                Text(option.note, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                            if (selected) Icon(Icons.Rounded.CheckCircle, null, tint = colors.primary)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Закрыть")) } }
    )
}

private data class LanguageOption(val id: String, val badge: String?, val title: String, val note: String)

private val isAndroid = System.getProperty("java.vm.name").orEmpty().contains("Dalvik", ignoreCase = true)
