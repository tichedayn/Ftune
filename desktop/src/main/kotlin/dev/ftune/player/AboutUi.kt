package dev.ftune.player

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

/** Сведения о приложении. Версия берётся из `build.gradle.kts`. */
object AppInfo {
    const val NAME = "Ftune"
    val VERSION: String = java.util.Properties()
        .apply { AppInfo::class.java.getResourceAsStream("/version.properties")?.use { load(it) } }
        .getProperty("version", "dev")
    const val TELEGRAM_HANDLE = "fftune"
    const val TELEGRAM_URL = "https://t.me/fftune"
    const val YEAR = "2026"
}

/** Что нового в текущей версии. */
private val whatsNew = listOf(
    "18 тем оформления (9 новых), у каждой есть светлый и тёмный вариант",
    "Исправлено: при частых нажатиях на паузу трек иногда не останавливался",
    "Быстрее удаление сразу нескольких треков",
    "Новый раздел «О приложении»",
    "Чистка проекта: единое название, новый идентификатор пакета, сборка в GitHub Actions"
)

/** Использованные открытые компоненты. */
private val libraries = listOf(
    "Compose Multiplatform и Material 3 — Apache-2.0",
    "OpenJFX (воспроизведение) — GPL-2.0 с Classpath Exception",
    "VLCJ / VLC (воспроизведение) — GPL-3.0",
    "NewPipe Extractor — GPL-3.0",
    "OkHttp — Apache-2.0",
    "jsoup — MIT",
    "jaudiotagger — LGPL-2.1",
    "JNA — LGPL-2.1 / Apache-2.0",
    "JNativeHook, JFLAC, VorbisSPI"
)

@Composable
private fun AboutBlock(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    val uri = LocalUriHandler.current
    var copied by remember { mutableStateOf(false) }
    val details = remember {
        "${AppInfo.NAME} ${AppInfo.VERSION}\n" +
            "${System.getProperty("os.name")} ${System.getProperty("os.version")} (${System.getProperty("os.arch")})\n" +
            "Java ${System.getProperty("java.version")} (${System.getProperty("java.vendor")})"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("О приложении")) },
        text = {
            SelectionContainer {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                UpdateItem()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(56.dp).clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(AppInfo.NAME, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text("Версия ${AppInfo.VERSION}", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(
                    "Музыкальный плеер для ПК: поиск и загрузка треков, плейлисты, история, горячие клавиши, " +
                        "импорт из Spotify, Яндекс Музыки, SoundCloud и YouTube, экспорт и импорт библиотеки одним файлом.",
                    fontSize = 14.sp
                )
                AboutBlock("Что нового в ${AppInfo.VERSION}") {
                    Text(whatsNew.joinToString("\n") { "• $it" }, fontSize = 13.sp)
                }
                AboutBlock(tr("Связь")) {
                    Text("Вопросы, ошибки и предложения — в Telegram.", fontSize = 13.sp)
                    TextButton(onClick = { uri.openUri(AppInfo.TELEGRAM_URL) }) { Text("Telegram: @${AppInfo.TELEGRAM_HANDLE}") }
                }
                AboutBlock("Сведения для отчёта об ошибке") {
                    Text(details, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = {
                        try {
                            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(details), null)
                            copied = true
                        } catch (e: Exception) {
                            copied = false
                        }
                    }) { Text(if (copied) tr("Скопировано") else tr("Копировать")) }
                }
                AboutBlock(tr("Данные")) {
                    Text(
                        "Библиотека, плейлисты, история и настройки хранятся на вашем компьютере. " +
                            "Интернет нужен для поиска, загрузки треков и импорта плейлистов.",
                        fontSize = 13.sp
                    )
                }
                AboutBlock(tr("Использованные компоненты")) {
                    Text(libraries.joinToString("\n") { "• $it" }, fontSize = 13.sp)
                }
                AboutBlock(tr("Важно")) {
                    Text(
                        "Приложение предназначено для личного использования. Загружайте только то, на что у вас есть права, " +
                            "и соблюдайте условия сервисов и законы вашей страны.",
                        fontSize = 13.sp
                    )
                }
                Text("© ${AppInfo.YEAR} ${AppInfo.NAME}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Закрыть")) } }
    )
}
