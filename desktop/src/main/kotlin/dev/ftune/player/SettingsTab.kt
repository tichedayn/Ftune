package dev.ftune.player

import androidx.compose.material.icons.rounded.*
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.material.icons.rounded.Check
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> tr("%.1f ГБ").format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> tr("%.1f МБ").format(bytes / (1L shl 20).toDouble())
    bytes >= 1L shl 10 -> tr("%.0f КБ").format(bytes / 1024.0)
    else -> tr("{0} Б", bytes)
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
    )
}

@Composable
private fun ExportButton(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    // Тональная кнопка со значком в круге: заметно отличается от строк и рамки раздела, в котором лежит
    val scheme = MaterialTheme.colorScheme
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = scheme.secondaryContainer,
            contentColor = scheme.onSecondaryContainer
        ),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(scheme.primary.copy(alpha = if (enabled) 0.18f else 0.08f)),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, Modifier.size(20.dp), tint = scheme.primary.copy(alpha = if (enabled) 1f else 0.4f)) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(subtitle, fontSize = 12.sp, color = scheme.onSecondaryContainer.copy(alpha = 0.72f))
        }
    }
}

@Composable
fun SettingsTab(
    modifier: Modifier,
    dark: Boolean,
    onToggleTheme: () -> Unit,
    theme: String,
    onSetTheme: (String) -> Unit,
    dynamicThemes: Boolean,
    onSetDynamicThemes: (Boolean) -> Unit,
    language: String,
    onSetLanguage: (String) -> Unit,
    customFrame: Boolean,
    onCustomFrame: (Boolean) -> Unit,
    trayOnClose: Boolean,
    onTrayOnClose: (Boolean) -> Unit,
    copyToMusic: Boolean,
    onCopyToMusic: (Boolean) -> Unit,
    globalHotkeys: Boolean,
    onGlobalHotkeys: (Boolean) -> Unit,
    pulseEnabled: Boolean = true,
    onPulseEnabled: (Boolean) -> Unit = {},
    pulseStrength: Float = 1f,
    onPulseStrength: (Float) -> Unit = {},
    onPulseStrengthDone: () -> Unit = {},
    pulseSensitivity: Float = 1f,
    onPulseSensitivity: (Float) -> Unit = {},
    onPulseSensitivityDone: () -> Unit = {},
    pulseVocal: Boolean = true,
    onPulseVocal: (Boolean) -> Unit = {},
    coverBounce: Boolean = true,
    onCoverBounce: (Boolean) -> Unit = {},
    onAddTracks: () -> Unit,
    trackCount: Int,
    totalBytes: Long,
    markedCount: Int,
    exporting: Boolean,
    exportMessage: String?,
    onExport: (ExportFormat) -> Unit,
    onImportZip: () -> Unit,
    onImportFile: () -> Unit = {},
    importMessage: String?,
    onClearMarks: () -> Unit,
    historyCount: Int,
    onClearHistory: () -> Unit,
    onResetAll: (wipeTracks: Boolean) -> Unit
) {
    var preferWordSynced by remember { mutableStateOf(LyricsOptions.preferWordSynced()) }
    var autoSyncLyrics by remember { mutableStateOf(LyricsOptions.autoSync()) }
    var pulseOpen by remember { mutableStateOf(false) }
    var resetDialog by remember { mutableStateOf(false) }
    var historyDialog by remember { mutableStateOf(false) }
    var aboutOpen by remember { mutableStateOf(false) }
    var themesOpen by remember { mutableStateOf(false) }
    var languageOpen by remember { mutableStateOf(false) }
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val pages = listOf(
        SettingsPageInfo(tr("Основное"), tr("Общее"), tr("Язык, тема и оформление"), Icons.Rounded.Tune),
        SettingsPageInfo(tr("Основное"), tr("Поведение"), tr("Трей, пульс фона, горячие клавиши"), Icons.Rounded.Keyboard),
        SettingsPageInfo(tr("Плеер"), tr("Звук и музыка"), tr("Эквалайзер, переход между треками, свои файлы"), Icons.Rounded.GraphicEq),
        SettingsPageInfo(tr("Библиотека"), tr("Данные"), tr("Экспорт, импорт и сброс"), Icons.Rounded.Storage),
        SettingsPageInfo(tr("Ещё"), tr("О приложении"), tr("Версия, обновления, связь"), Icons.Rounded.Info)
    )
    SettingsPager(pages, modifier) { p ->
        when (p) {
            0 -> {
            SettingsGroup(tr("Язык")) {
                ListItem(
                    leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Language, null) },
                    headlineContent = { Text(tr("Язык приложения")) },
                    supportingContent = { Text(tr(when (language) { "ru" -> "Русский"; "en" -> "Английский"; else -> "Как в системе" })) },
                    modifier = Modifier.clickable { languageOpen = true }
                )
                if (languageOpen) {
                    AlertDialog(
                        onDismissRequest = { languageOpen = false },
                        title = { DialogTitle(Icons.Rounded.Language, tr("Язык приложения")) },
                        text = {
                            Column {
                                listOf("system" to tr("Как в системе"), "ru" to "Русский", "en" to "English").forEach { (id, label) ->
                                    TextButton(onClick = { onSetLanguage(id); languageOpen = false }, modifier = Modifier.fillMaxWidth()) {
                                        Text(if (language == id) "✓  $label" else label)
                                    }
                                }
                            }
                        },
                        confirmButton = { TextButton(onClick = { languageOpen = false }) { Text(tr("Закрыть")) } }
                    )
                }
            }
            SettingsGroup(tr("Оформление")) {
                ListItem(
                    leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.DarkMode, null) },
                    headlineContent = { Text(tr("Тёмная тема")) },
                    trailingContent = { SmallSwitch(checked = dark, onCheckedChange = { onToggleTheme() }) }
                )
                ListItem(
                    leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.AutoAwesome, null) },
                    headlineContent = { Text(tr("Динамичные темы")) },
                    supportingContent = { Text(tr("Палитры плавно сменяют друг друга, примерно раз в 45 секунд")) },
                    trailingContent = { SmallSwitch(checked = dynamicThemes, onCheckedChange = onSetDynamicThemes) }
                )
                OutlinedButton(
                    onClick = { themesOpen = true },
                    enabled = !dynamicThemes,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                ) {
                    Text(
                        if (dynamicThemes) tr("Тема оформления: динамичная")
                        else tr("Тема оформления: {0}", AppTheme.byId(theme).title)
                    )
                }
                if (themesOpen) {
                    AlertDialog(
                        onDismissRequest = { themesOpen = false },
                        title = { DialogTitle(Icons.Rounded.Palette, tr("Тема оформления")) },
                        text = {
                            Column(
                                Modifier.verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (theme == AppTheme.CUSTOM.id) CustomThemeEditor()
                                themeGroups.forEach { (group, ids) ->
                                Text(tr(group), style = MaterialTheme.typography.titleSmall)
                                ids.split(" ").map { AppTheme.byId(it) }.chunked(3).forEach { rowThemes ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        rowThemes.forEach { t ->
                                            ThemeCard(t, selected = AppTheme.byId(theme) == t, dark = dark, modifier = Modifier.weight(1f)) {
                                                onSetTheme(t.id)
                                            }
                                        }
                                        repeat(3 - rowThemes.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                                }
                            }
                        },
                        confirmButton = { TextButton(onClick = { themesOpen = false }) { Text(tr("Готово")) } }
                    )
                }
                if (WinFrame.isWindows) {
                    ListItem(leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Opacity, null) }, 
                        headlineContent = { Text(tr("Прозрачный верх окна (экспериментально)")) },
                        supportingContent = {
                            Text(tr("Своя верхняя полоса: в большом плеере фон трека идёт под ней. Окно двигает и растягивает сама Windows. Нужен перезапуск"))
                        },
                        trailingContent = { SmallSwitch(checked = customFrame, onCheckedChange = onCustomFrame) }
                    )
                }
            }
            }
            1 -> {
            SettingsGroup(tr("Окно и клавиши")) {
                ListItem(leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.MoveToInbox, null) }, 
                    headlineContent = { Text(tr("Закрытие в трей")) },
                    supportingContent = { Text(tr("Крестик прячет окно, музыка играет. Выход — в трее")) },
                    trailingContent = { SmallSwitch(checked = trayOnClose, onCheckedChange = onTrayOnClose) }
                )
                ListItem(leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Favorite, null) }, 
                    headlineContent = { Text(tr("Пульс")) },
                    supportingContent = { Text(if (pulseEnabled) tr("Включено") else tr("Выключено")) },
                    modifier = Modifier.clickable { pulseOpen = true }
                )
                if (pulseOpen) {
                    AlertDialog(
                        onDismissRequest = { pulseOpen = false },
                        title = { DialogTitle(Icons.Rounded.GraphicEq, tr("Пульс")) },
                        text = {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                ListItem(leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Waves, null) }, 
                                    headlineContent = { Text(tr("Пульс фона под музыку")) },
                                    supportingContent = { Text(tr("Фон большого плеера бьётся в такт басу. Выключите, если мешает или нагружает систему")) },
                                    trailingContent = { SmallSwitch(checked = pulseEnabled, onCheckedChange = onPulseEnabled) }
                                )
                                if (pulseEnabled) {
                                    ListItem(leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Bolt, null) }, 
                                        headlineContent = { Text(tr("Сила пульса: {0}%", (pulseStrength * 100).toInt())) },
                                        supportingContent = {
                                            MiniSlider(pulseStrength, onPulseStrength, 0.25f..2f, onValueChangeFinished = onPulseStrengthDone)
                                        }
                                    )
                                    ListItem(leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Tune, null) }, 
                                        headlineContent = { Text(tr("Чувствительность: {0}%", Math.round(pulseSensitivity * 100))) },
                                        supportingContent = {
                                            // шкала степенная: середина ползунка — обычные 100%, края — 50% и 200%
                                            MiniSlider(
                                                kotlin.math.log2(pulseSensitivity),
                                                { onPulseSensitivity(Math.pow(2.0, it.toDouble()).toFloat()) },
                                                -1f..1f,
                                                onValueChangeFinished = onPulseSensitivityDone
                                            )
                                        }
                                    )
                                    ListItem(leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Mic, null) }, 
                                        headlineContent = { Text(tr("Реагировать на вокал")) },
                                        supportingContent = { Text(tr("Мягкое светлое свечение в такт голосу, поверх басового пульса")) },
                                        trailingContent = { SmallSwitch(checked = pulseVocal, onCheckedChange = onPulseVocal) }
                                    )
                                    ListItem(leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Album, null) }, 
                                        headlineContent = { Text(tr("Обложка подпрыгивает в бит")) },
                                        trailingContent = { SmallSwitch(checked = coverBounce, onCheckedChange = onCoverBounce) }
                                    )
                                }
                            }
                        },
                        confirmButton = { TextButton(onClick = { pulseOpen = false }) { Text(tr("Готово")) } }
                    )
                }
                ListItem(leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Keyboard, null) }, 
                    headlineContent = { Text(tr("Горячие клавиши")) },
                    supportingContent = { Text(if (globalHotkeys) tr("Включены") else tr("Выключены. Включите, чтобы сочетания заработали")) },
                    trailingContent = { SmallSwitch(checked = globalHotkeys, onCheckedChange = onGlobalHotkeys) }
                )
                AnimatedVisibility(
                    visible = globalHotkeys,
                    enter = expandVertically(tween(300)) + fadeIn(tween(300)),
                    exit = shrinkVertically(tween(220)) + fadeOut(tween(160))
                ) { HotkeySettings(active = true) }
            }
            }
            2 -> {
            SettingsGroup(tr("Звук")) {
                SoundSection(switch = { c, f -> SmallSwitch(checked = c, onCheckedChange = f) }, crossfadeLimited = true)
            }
            SettingsGroup(tr("Музыка")) {
                ListItem(leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.LibraryAdd, null) }, 
                    headlineContent = { Text(tr("Добавить треки")) },
                    supportingContent = { Text(tr("mp3, m4a, flac, ogg, wav… Обложка и автор — из тегов")) },
                    modifier = Modifier.clickable(onClick = onAddTracks)
                )
                ListItem(leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.FolderCopy, null) }, 
                    headlineContent = { Text(tr("Копия в «Музыка»")) },
                    supportingContent = { Text(tr("Каждый трек копируется в «Музыка/Ftune»")) },
                    trailingContent = { SmallSwitch(checked = copyToMusic, onCheckedChange = onCopyToMusic) }
                )
                ListItem(
                    leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.AutoFixHigh, null) },
                    headlineContent = { Text(tr("Чистить названия новых треков")) },
                    supportingContent = { Text(tr("Убирает «Official Video», «[Lyrics]» и т. п. и берёт исполнителя из «Артист - Название»")) },
                    trailingContent = { SmallSwitch(checked = AutoNames.enabled, onCheckedChange = { AutoNames.set(it) }) }
                )
                ListItem(
                    leadingContent = { androidx.compose.material3.Icon(Icons.Rounded.Lyrics, null) },
                    headlineContent = { Text(tr("Предпочитать пословную синхронизацию")) },
                    supportingContent = { Text(tr("Если выключено, тип синхронизации не влияет на выбор текста")) },
                    trailingContent = { SmallSwitch(checked = preferWordSynced, onCheckedChange = {
                        preferWordSynced = it
                        LyricsOptions.setPreferWordSynced(it)
                    }) }
                )
                ListItem(
                    leadingContent = { androidx.compose.material3.Icon(Icons.Rounded.Tune, null) },
                    headlineContent = { Text(tr("Автоматически подгонять текст")) },
                    supportingContent = { Text(tr("Коррекция по вокалу работает только для YouTube-видео")) },
                    trailingContent = { SmallSwitch(checked = autoSyncLyrics, onCheckedChange = {
                        autoSyncLyrics = it
                        LyricsOptions.setAutoSync(it)
                    }) }
                )
                SleepTimerItem()
            }
            }
            3 -> {
            SettingsGroup(tr("Перенос библиотеки")) {
                Expandable(tr("Экспорт"), exporting || exportMessage != null) {
                    Text(
                        tr("Треков: {0} · {1}", trackCount, formatSize(totalBytes)),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    val canExport = trackCount > 0 && !exporting
                    ExportButton(
                        Icons.Rounded.Archive, "ZIP",
                        tr("Треки, обложки, плейлисты, история, настройки"), canExport
                    ) { onExport(ExportFormat.ZIP) }
                    ExportButton(
                        Icons.Rounded.Code, "JSON",
                        tr("Список со ссылками и плейлистами, без аудио"), canExport
                    ) { onExport(ExportFormat.JSON) }
                    ExportButton(
                        Icons.Rounded.TableChart, "CSV",
                        tr("Таблица для Excel"), canExport
                    ) { onExport(ExportFormat.CSV) }
                    if (exporting) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp))
                        Text(
                            tr("Экспорт… ZIP с большой библиотекой может идти долго"),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                        )
                    }
                    exportMessage?.let {
                        Text(
                            it,
                            fontSize = 13.sp,
                            color = if (it.startsWith(tr("Ошибка"))) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                        )
                    }
                }
                Expandable(tr("Импорт"), importMessage != null) {
                    ExportButton(
                        Icons.Rounded.Archive, tr("Импорт ZIP"),
                        tr("Архив из экспорта; существующие треки не заменяются"),
                        !exporting, onImportZip
                    )
                    ExportButton(
                        Icons.Rounded.Code, "JSON / CSV / M3U",
                        tr("Список со ссылками, например файл экспорта: выберите файл, затем плейлист и треки для скачивания"),
                        !exporting, onImportFile
                    )
                    Text(
                        tr("Архивы переносятся между версиями, ПК и Android. Такой же трек не копируется второй раз, занятое имя получает «(2)»"),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                    )
                    importMessage?.let {
                        Text(
                            it,
                            fontSize = 13.sp,
                            color = if (it.startsWith(tr("Ошибка"))) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                        )
                    }
                }
            }
            SettingsGroup(tr("Сброс")) {
                val lyricsDir = java.io.File(System.getProperty("user.home"), ".ftune/lyrics4")
                var lyricsCount by remember { mutableStateOf(lyricsDir.listFiles()?.count { it.isFile && (it.extension == "json" || it.name.endsWith(".json.sync")) } ?: 0) }
                ListItem(leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.CleaningServices, null) }, 
                    headlineContent = { Text(tr("Очистить кеш текстов")) },
                    supportingContent = { Text(tr("Сохранено треков: {0}", lyricsCount)) },
                    modifier = Modifier.clickable(enabled = lyricsCount > 0) {
                        lyricsDir.deleteRecursively()
                        lyricsCount = 0
                    }
                )
                ListItem(
                    leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.DeleteSweep, null) },
                    headlineContent = { Text(tr("Очистить историю")) },
                    supportingContent = { Text(tr("Будет удалён список прослушиваний. Сами треки останутся.")) },
                    modifier = Modifier.clickable(enabled = historyCount > 0) { historyDialog = true }
                )
                ListItem(leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.CheckCircle, null) }, 
                    headlineContent = { Text(tr("Отметки: {0}", markedCount)) },
                    supportingContent = { Text(tr("Сбрасываются только галочки, файлы целы")) },
                    trailingContent = {
                        IconButtonWithIcon(enabled = markedCount > 0, onClick = onClearMarks)
                    }
                )
                ListItem(
                    leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.RestartAlt, null) },
                    headlineContent = { Text(tr("Сбросить всё…"), color = MaterialTheme.colorScheme.error) },
                    supportingContent = { Text(tr("Настройки, плейлисты, история, отметки и запомненный трек. Потребуется подтверждение")) },
                    modifier = Modifier.clickable { resetDialog = true }
                )
            }
            }
            else -> {
            SettingsGroup(tr("Версия и связь")) {
                UpdateRow()
                ListItem(
                    leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Info, null) },
                    headlineContent = { Text("${AppInfo.NAME} ${AppInfo.VERSION}") },
                    supportingContent = { Text(tr("Что нового, сведения, компоненты и лицензии")) },
                    modifier = Modifier.clickable { aboutOpen = true }
                )
                ListItem(
                    leadingContent = { TelegramPlaneIcon() },
                    headlineContent = { Text("Telegram: @${AppInfo.TELEGRAM_HANDLE}") },
                    supportingContent = { Text(tr("Вопросы, ошибки и предложения")) },
                    modifier = Modifier.clickable { uriHandler.openUri(AppInfo.TELEGRAM_URL) }
                )
            }
            }
        }
    }

    if (aboutOpen) AboutDialog(onDismiss = { aboutOpen = false })

    if (historyDialog) {
        AlertDialog(
            onDismissRequest = { historyDialog = false },
            title = { DialogTitle(Icons.Rounded.History, tr("Очистить историю?")) },
            text = { Text(tr("Будет удалён список прослушиваний. Сами треки останутся.")) },
            confirmButton = {
                TextButton(onClick = {
                    onClearHistory()
                    historyDialog = false
                }) { Text(tr("Очистить")) }
            },
            dismissButton = { TextButton(onClick = { historyDialog = false }) { Text(tr("Отмена")) } }
        )
    }

    if (resetDialog) {
        var wipe by remember { mutableStateOf(false) }
        var typed by remember { mutableStateOf("") }
        val word = tr("СБРОС")
        AlertDialog(
            onDismissRequest = { resetDialog = false },
            title = { DialogTitle(Icons.Rounded.RestartAlt, tr("Сбросить всё?")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(tr("Вернутся настройки по умолчанию, пропадут плейлисты, история, отметки «скачано», горячие клавиши и запомненный трек. Это нельзя отменить."))
                    Row(
                        Modifier.fillMaxWidth().clickable { wipe = !wipe },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = wipe, onCheckedChange = { wipe = it })
                        Text(
                            if (trackCount > 0) tr("Ещё и удалить все треки ({0}, {1})", trackCount, formatSize(totalBytes))
                            else tr("Ещё и удалить все треки"),
                            color = if (wipe) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    FtuneTextField(
                        value = typed,
                        onValueChange = { typed = it },
                        autoFocus = true,
                        label = { Text(tr("Для подтверждения введите {0}", word)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().trackTextFocus()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = typed.trim().equals(word, ignoreCase = true),
                    onClick = {
                        resetDialog = false
                        onResetAll(wipe)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(tr("Сбросить")) }
            },
            dismissButton = { TextButton(onClick = { resetDialog = false }) { Text(tr("Отмена")) } }
        )
    }
}

@Composable
private fun IconButtonWithIcon(enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(Icons.Rounded.DeleteSweep, tr("Сбросить отметки"))
    }
}

// ====================== Горячие клавиши ======================

@Composable
private fun HotkeySettings(active: Boolean) {
    // что назначаем прямо сейчас: действие + область
    var capturing by remember { mutableStateOf<Pair<HotkeyAction, HotkeyScope>?>(null) }
    // счётчик, чтобы перечитать сочетания после изменения
    var version by remember { mutableStateOf(0) }

    // забыли про поле — через 10 секунд назначение само отменяется
    LaunchedEffect(capturing) {
        val c = capturing ?: return@LaunchedEffect
        delay(10_000)
        if (capturing == c) {
            Hotkeys.endCapture()
            capturing = null
        }
    }
    DisposableEffect(Unit) { onDispose { Hotkeys.endCapture() } }

    fun start(action: HotkeyAction, scope: HotkeyScope) {
        capturing = action to scope
        Hotkeys.beginCapture(scope) { cap ->
            when (cap) {
                Capture.Cancel -> capturing = null
                Capture.Clear -> {
                    capturing = null
                    Hotkeys.setChord(action, scope, null)
                    version++
                }
                is Capture.Bad -> Toaster.show(cap.reason) // назначение продолжается
                is Capture.Picked -> {
                    capturing = null
                    val other = Hotkeys.conflict(cap.chord, scope, action)
                    if (other != null) {
                        Toaster.show(tr("Уже занято: «{0}»", other.label))
                    } else {
                        Hotkeys.setChord(action, scope, cap.chord)
                        version++
                    }
                }
            }
        }
    }

    Column(Modifier.padding(horizontal = 20.dp)) {
        Text(
            tr("Нажмите на поле, затем на любую клавишу или сочетание. Backspace — убрать, Esc — отмена. ") +
                tr("«В окне» — пока приложение открыто, «Везде» — и при свёрнутом окне ") +
                tr("(Win и медиаклавиши ловятся только в «Везде»). Не берите сочетания, занятые Windows."),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        for (action in HotkeyAction.values()) {
            Text(action.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (scope in HotkeyScope.values()) {
                    val isCapturing = capturing == (action to scope)
                    val chord = remember(version, action, scope) { Hotkeys.chordFor(action, scope) }
                    HotkeyField(
                        caption = if (scope == HotkeyScope.WINDOW) tr("В окне") else tr("Везде"),
                        chord = chord,
                        capturing = isCapturing,
                        dimmed = !active,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (isCapturing) {
                                Hotkeys.endCapture()
                                capturing = null
                            } else start(action, scope)
                        }
                    )
                }
            }
        }
        TextButton(
            onClick = { Hotkeys.endCapture(); capturing = null; Hotkeys.resetDefaults(); version++ },
            modifier = Modifier.padding(top = 6.dp)
        ) { Text(tr("Сбросить всё")) }
    }
}

/** Поле с сочетанием. Клик — ждём нажатие (его ловит Hotkeys на уровне AWT, фокус поля не нужен). */
@Composable
private fun HotkeyField(
    caption: String,
    chord: Chord?,
    capturing: Boolean,
    dimmed: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Column(modifier.alpha(if (dimmed && !capturing) 0.55f else 1f)) {
        Text(caption, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (capturing) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp),
            border = BorderStroke(
                1.dp,
                if (capturing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = Modifier.fillMaxWidth().height(40.dp).clickable(onClick = onClick)
        ) {
            Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
                Text(
                    when {
                        capturing -> tr("Нажмите клавишу…")
                        chord == null -> tr("нет")
                        else -> chord.label()
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 13.sp,
                    fontWeight = if (chord != null && !capturing) FontWeight.Medium else FontWeight.Normal,
                    color = if (chord == null && !capturing) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}


/** Карточка выбора темы: миниатюра в цветах темы (фон, плашка играющего трека, три акцента), название, описание. */
@Composable
private fun ThemeCard(theme: AppTheme, selected: Boolean, dark: Boolean, modifier: Modifier, onClick: () -> Unit) {
    // у «Динамичной» миниатюра сама перетекает из палитры в палитру
    val preview = rememberDynamicTheme(theme == AppTheme.DYNAMIC, 3_000L)
    val scheme = if (theme == AppTheme.DYNAMIC) animatedScheme(appColorScheme(preview, dark), 1_400)
        else appColorScheme(theme, dark)
    val shape = RoundedCornerShape(16.dp)
    val line = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Column(
        modifier.clip(shape)
            .background(MaterialTheme.colorScheme.surfaceColorAtElevation(2.dp))
            .border(BorderStroke(if (selected) 2.dp else 1.dp, line), shape)
            .clickable(onClick = onClick)
            .padding(10.dp)
    ) {
        Box(
            Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(10.dp)).background(scheme.surface)
                .border(1.dp, scheme.outlineVariant, RoundedCornerShape(10.dp))
                .padding(8.dp)
        ) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(
                    Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(8.dp))
                        .background(scheme.primary.copy(alpha = 0.18f))
                        .border(1.dp, scheme.primary.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                )
                Box(Modifier.fillMaxWidth(0.7f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(scheme.onSurface.copy(alpha = 0.25f)))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (c in listOf(scheme.primary, scheme.secondary, scheme.tertiary)) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(c))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(theme.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Text(
            theme.description, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}


/** Переключатель чуть меньше стандартного: занимает 42×26 dp вместо 52×32. */
@Composable
fun SmallSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?) {
    Box(Modifier.size(width = 42.dp, height = 26.dp), contentAlignment = Alignment.Center) {
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.requiredSize(52.dp, 32.dp).scale(0.8f)
        )
    }
}
