package dev.ftune.player

import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Info
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.res.useResource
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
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

/** Что нового: раздел текущей версии из GLOBALCHANGES, который кладётся в ресурсы при сборке. */
private fun whatsNew(): List<String> {
    // tr возвращает русский ключ только при русском интерфейсе
    val name = if (tr("Закрыть") == "Закрыть") "/GLOBALCHANGES_RU.md" else "/GLOBALCHANGES.md"
    val text = AppInfo::class.java.getResource(name)?.readText(Charsets.UTF_8) ?: return emptyList()
    return text.lines()
        .dropWhile { !it.startsWith("## [${AppInfo.VERSION}]") }
        .drop(1)
        .takeWhile { !it.startsWith("## ") }
        .filter { it.startsWith("- ") }
        .map { it.removePrefix("- ") }
}

/** Использованные открытые компоненты. */
private fun libraries() = listOf(
    tr("Compose Multiplatform и Material 3 — Apache-2.0"),
    tr("OpenJFX (воспроизведение) — GPL-2.0 с Classpath Exception"),
    tr("VLCJ / VLC (воспроизведение) — GPL-3.0"),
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
    // нет значка в ресурсах — показываем запасной, окно не должно падать
    val appIcon = remember {
        try {
            useResource("icon.png", ::loadImageBitmap)
        } catch (e: Throwable) {
            AppLog.error("AboutDialog.appIcon", e)
            null
        }
    }
    val details = remember {
        "${AppInfo.NAME} ${AppInfo.VERSION}\n" +
            "${System.getProperty("os.name")} ${System.getProperty("os.version")} (${System.getProperty("os.arch")})\n" +
            "Java ${System.getProperty("java.version")} (${System.getProperty("java.vendor")})"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(Icons.Rounded.Info, tr("О приложении")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (appIcon != null) {
                        Image(
                            bitmap = appIcon,
                            contentDescription = null,
                            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(14.dp))
                        )
                    } else {
                        Box(
                            Modifier.size(56.dp).clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(AppInfo.NAME, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(tr("Версия {0}", AppInfo.VERSION), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    tr("Музыкальный плеер для ПК: поиск и загрузка треков, плейлисты, история, горячие клавиши, ") +
                        tr("импорт из Spotify, Яндекс Музыки, SoundCloud и YouTube, экспорт и импорт библиотеки одним файлом."),
                    fontSize = 14.sp
                )
                AboutBlock(tr("Что нового в {0}", AppInfo.VERSION)) {
                    Text(whatsNew().joinToString("\n") { "• $it" }, fontSize = 13.sp)
                }
                AboutBlock(tr("Связь")) {
                    Text(tr("Вопросы, ошибки и предложения — в Telegram."), fontSize = 13.sp)
                    TextButton(onClick = { uri.openUri(AppInfo.TELEGRAM_URL) }) {
                        TelegramPlaneIcon(18.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Telegram: @${AppInfo.TELEGRAM_HANDLE}")
                    }
                }
                AboutBlock(tr("Сведения для отчёта об ошибке")) {
                    Text(details, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row {
                    TextButton(onClick = {
                        try {
                            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(details), null)
                            copied = true
                        } catch (e: Exception) {
                            AppLog.error("Failed to copy diagnostic details", e)
                            copied = false
                        }
                    }) { Text(if (copied) tr("Скопировано") else tr("Копировать")) }
                    TextButton(onClick = {
                        try {
                            val log = AppLog.readAll().ifBlank { tr("Журнал ошибок пуст") }
                            val report = java.io.File(AppPaths.dataDir, "ftune-log.txt")
                            report.writeText("$details\n\n${tr("Журнал ошибок")}\n$log", Charsets.UTF_8)
                            java.awt.Desktop.getDesktop().open(report)
                        } catch (e: Exception) {
                            AppLog.error("Failed to open application log", e)
                        }
                    }) { Text(tr("Открыть лог")) }
                    }
                }
                AboutBlock(tr("Данные")) {
                    Text(
                        tr("Библиотека, плейлисты, история и настройки хранятся на вашем компьютере. ") +
                            tr("Интернет нужен для поиска, загрузки треков и импорта плейлистов."),
                        fontSize = 13.sp
                    )
                }
                AboutBlock(tr("Использованные компоненты")) {
                    Text(libraries().joinToString("\n") { "• $it" }, fontSize = 13.sp)
                }
                AboutBlock(tr("Важно")) {
                    Text(
                        tr("Приложение предназначено для личного использования. Загружайте только то, на что у вас есть права, ") +
                            tr("и соблюдайте условия сервисов и законы вашей страны."),
                        fontSize = 13.sp
                    )
                }
                Text("© ${AppInfo.YEAR} ${AppInfo.NAME}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Закрыть")) } }
    )
}
