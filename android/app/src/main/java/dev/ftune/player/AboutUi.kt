package dev.ftune.player

import androidx.compose.foundation.text.selection.SelectionContainer
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Сведения о приложении. Версия берётся из `build.gradle.kts`. */
object AppInfo {
    const val NAME = "Ftune"
    const val VERSION = BuildConfig.VERSION_NAME
    const val TELEGRAM_HANDLE = "fftune"
    const val TELEGRAM_URL = "https://t.me/fftune"
    const val YEAR = "2026"
}

/** Что нового в текущей версии. */
private val whatsNew = listOf(
    "18 тем оформления (9 новых), у каждой есть светлый и тёмный вариант",
    "Запоминается трек и секунда, на которых остановились; «Сбросить всё» в настройках",
    "Играющий трек: рамка, эквалайзер на обложке, волны в мини-плеере, плавный таймлайн",
    "Кнопка «играть / пауза» у плейлиста на главной",
    "Красный значок и сообщение при ошибке загрузки",
    "Быстрее массовое удаление треков, меньше размер приложения",
    "Новый раздел «О приложении»"
)

/** Использованные открытые компоненты. */
private val libraries = listOf(
    "Jetpack Compose и Material 3 — Apache-2.0",
    "AndroidX Media3 (ExoPlayer) — Apache-2.0",
    "NewPipe Extractor — GPL-3.0",
    "OkHttp — Apache-2.0",
    "Coil — Apache-2.0",
    "jsoup — MIT"
)

private fun installedVersion(ctx: Context): String = try {
    @Suppress("DEPRECATION")
    ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: AppInfo.VERSION
} catch (e: Exception) {
    AppInfo.VERSION
}

@Composable
private fun AboutBlock(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    val version = remember { installedVersion(ctx) }
    val details = remember(version) {
        "${AppInfo.NAME} $version\n" +
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
            "${Build.MANUFACTURER} ${Build.MODEL}"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("О приложении")) },
        text = {
            SelectionContainer {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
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
                        Text("Версия $version", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(
                    "Музыкальный плеер: поиск и загрузка треков, плейлисты, история, импорт из Spotify, Яндекс Музыки, " +
                        "SoundCloud и YouTube, экспорт и импорт всей библиотеки одним файлом.",
                    fontSize = 14.sp
                )
                AboutBlock("Что нового в $version") {
                    Text(whatsNew.joinToString("\n") { "• $it" }, fontSize = 13.sp)
                }
                AboutBlock(tr("Связь")) {
                    Text("Вопросы, ошибки и предложения — в Telegram.", fontSize = 13.sp)
                    TextButton(onClick = { uri.openUri(AppInfo.TELEGRAM_URL) }) { Text("Telegram: @${AppInfo.TELEGRAM_HANDLE}") }
                }
                AboutBlock("Сведения для отчёта об ошибке") {
                    Text(details, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Ftune", details))
                        Toast.makeText(ctx, tr("Скопировано"), Toast.LENGTH_SHORT).show()
                    }) { Text(tr("Копировать")) }
                }
                AboutBlock(tr("Данные")) {
                    Text(
                        "Библиотека, плейлисты, история и настройки хранятся на вашем устройстве. " +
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
