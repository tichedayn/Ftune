package dev.ftune.player

import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.draw.clip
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp)
    ) {
        Icon(icon, null)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    copyToMusic: Boolean,
    onCopyToMusic: (Boolean) -> Unit,
    language: String,
    onSetLanguage: (String) -> Unit,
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
    onResetAll: (wipeTracks: Boolean) -> Unit = {}
) {
    val lyricsOptionsContext = androidx.compose.ui.platform.LocalContext.current
    var preferWordSynced by remember { mutableStateOf(LyricsOptions.preferWordSynced(lyricsOptionsContext)) }
    var autoSyncLyrics by remember { mutableStateOf(LyricsOptions.autoSync(lyricsOptionsContext)) }
    var resetDialog by remember { mutableStateOf(false) }
    var historyDialog by remember { mutableStateOf(false) }
    var aboutOpen by remember { mutableStateOf(false) }
    var themesOpen by remember { mutableStateOf(false) }
    var languageOpen by remember { mutableStateOf(false) }
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val pages = listOf(
        SettingsPageInfo(tr("Основное"), tr("Общее"), tr("Язык, тема и оформление"), Icons.Rounded.Tune),
        SettingsPageInfo(tr("Плеер"), tr("Звук и музыка"), tr("Эквалайзер, переход между треками, свои файлы"), Icons.Rounded.GraphicEq),
        SettingsPageInfo(tr("Библиотека"), tr("Данные"), tr("Экспорт, импорт и сброс"), Icons.Rounded.Storage),
        SettingsPageInfo(tr("Ещё"), tr("О приложении"), tr("Версия, обновления, связь"), Icons.Rounded.Info)
    )
    SettingsPager(
        pages, modifier,
        backHandler = { enabled, onBack -> androidx.activity.compose.BackHandler(enabled, onBack) }
    ) { p ->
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
                        trailingContent = { Switch(checked = dark, onCheckedChange = { onToggleTheme() }) }
                    )
                    ListItem(
                        leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.AutoAwesome, null) },
                        headlineContent = { Text(tr("Динамичные темы")) },
                        supportingContent = { Text(tr("Палитры плавно сменяют друг друга, примерно раз в 45 секунд")) },
                        trailingContent = { androidx.compose.material3.Switch(checked = dynamicThemes, onCheckedChange = onSetDynamicThemes) }
                    )
                    OutlinedButton(
                        onClick = { themesOpen = true },
                        enabled = !dynamicThemes,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    ) {
                        Text(if (dynamicThemes) tr("Тема оформления: динамичная") else tr("Тема оформления: {0}", AppTheme.byId(theme).title))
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
                                    ids.split(" ").map { AppTheme.byId(it) }.chunked(2).forEach { rowThemes ->
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            rowThemes.forEach { t ->
                                                ThemeCard(t, selected = AppTheme.byId(theme) == t, dark = dark, modifier = Modifier.weight(1f)) {
                                                    onSetTheme(t.id)
                                                }
                                            }
                                            repeat(2 - rowThemes.size) { Spacer(Modifier.weight(1f)) }
                                        }
                                    }
                                    }
                                }
                            },
                            confirmButton = { TextButton(onClick = { themesOpen = false }) { Text(tr("Готово")) } }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
            1 -> {
                SettingsGroup(tr("Звук")) {
                    SoundSection()
                }
                SettingsGroup(tr("Музыка")) {
                    ListItem(
                        leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.LibraryAdd, null) },
                        headlineContent = { Text(tr("Добавить треки с устройства…")) },
                        supportingContent = { Text(tr("Один или несколько файлов: mp3, m4a, flac, ogg, wav… Обложка и исполнитель берутся из тегов")) },
                        modifier = Modifier.clickable(onClick = onAddTracks)
                    )
                    ListItem(
                        leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.FolderCopy, null) },
                        headlineContent = { Text(tr("Копировать в папку «Музыка»")) },
                        supportingContent = { Text(tr("Скачанные треки появятся в плеере телефона (Android 10+)")) },
                        trailingContent = { Switch(checked = copyToMusic, onCheckedChange = onCopyToMusic) }
                    )
                    ListItem(
                        leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.AutoFixHigh, null) },
                        headlineContent = { Text(tr("Чистить названия новых треков")) },
                        supportingContent = { Text(tr("Убирает «Official Video», «[Lyrics]» и т. п. и берёт исполнителя из «Артист - Название»")) },
                        trailingContent = { Switch(checked = AutoNames.enabled, onCheckedChange = { AutoNames.set(it) }) }
                    )
                    ListItem(
                        leadingContent = { androidx.compose.material3.Icon(Icons.Rounded.Lyrics, null) },
                        headlineContent = { Text(tr("Предпочитать пословную синхронизацию")) },
                        supportingContent = { Text(tr("Если выключено, тип синхронизации не влияет на выбор текста")) },
                        trailingContent = { Switch(checked = preferWordSynced, onCheckedChange = {
                            preferWordSynced = it
                            LyricsOptions.setPreferWordSynced(lyricsOptionsContext, it)
                        }) }
                    )
                    ListItem(
                        leadingContent = { androidx.compose.material3.Icon(Icons.Rounded.Tune, null) },
                        headlineContent = { Text(tr("Автоматически подгонять текст")) },
                        supportingContent = { Text(tr("Коррекция по вокалу работает только для YouTube-видео")) },
                        trailingContent = { Switch(checked = autoSyncLyrics, onCheckedChange = {
                            autoSyncLyrics = it
                            LyricsOptions.setAutoSync(lyricsOptionsContext, it)
                        }) }
                    )
                    SleepTimerItem()
                }
            }
            2 -> {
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
                            tr("Всё в одном архиве: треки, обложки, авторы, настройки, плейлисты и история"), canExport
                        ) { onExport(ExportFormat.ZIP) }
                        ExportButton(
                            Icons.Rounded.Code, "JSON",
                            tr("Список треков со ссылками и плейлистами (без аудио)"), canExport
                        ) { onExport(ExportFormat.JSON) }
                        ExportButton(
                            Icons.Rounded.TableChart, "CSV",
                            tr("Таблица для Excel / Google Таблиц"), canExport
                        ) { onExport(ExportFormat.CSV) }
                        if (exporting) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp))
                            Text(
                                tr("Экспорт… для ZIP с большой библиотекой это может занять время"),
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
                            Icons.Rounded.Archive, tr("Импортировать ZIP"),
                            tr("Архив, созданный экспортом: вместе с треками вернутся настройки, плейлисты и история. Существующие треки не заменяются"),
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
                    val lyricsContext = androidx.compose.ui.platform.LocalContext.current
                    val lyricsDir = java.io.File(lyricsContext.filesDir, "lyrics4")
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
                    ListItem(
                        leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.CheckCircle, null) },
                        headlineContent = { Text(tr("Отмечено в списках: {0}", markedCount)) },
                        supportingContent = { Text(tr("Сами файлы не удаляются, сбрасываются только галочки в поиске и плейлистах")) },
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
                    Text(tr("Вернутся настройки по умолчанию, пропадут плейлисты, история, отметки «скачано» и запомненный трек. Это нельзя отменить."))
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
                    OutlinedTextField(
                        value = typed,
                        onValueChange = { typed = it },
                        label = { Text(tr("Для подтверждения введите {0}", word)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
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


/** Карточка выбора темы: миниатюра в цветах темы (фон, плашка играющего трека, три акцента), название, описание. */
@Composable
private fun ThemeCard(theme: AppTheme, selected: Boolean, dark: Boolean, modifier: Modifier, onClick: () -> Unit) {
    // у «Динамичной» миниатюра сама перетекает из палитры в палитру
    val preview = rememberDynamicTheme(theme == AppTheme.DYNAMIC, 3_000L)
    val scheme = if (theme == AppTheme.DYNAMIC) animatedScheme(appColorScheme(preview, dark, androidx.compose.ui.platform.LocalContext.current), 1_400)
        else appColorScheme(theme, dark, androidx.compose.ui.platform.LocalContext.current)
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
    val line = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Column(
        modifier.background(MaterialTheme.colorScheme.surfaceColorAtElevation(2.dp), shape)
            .border(androidx.compose.foundation.BorderStroke(if (selected) 2.dp else 1.dp, line), shape)
            .clip(shape)
            .clickable(onClick = onClick)
            .padding(10.dp)
    ) {
        val inner = androidx.compose.foundation.shape.RoundedCornerShape(10.dp)
        Box(
            Modifier.fillMaxWidth().height(64.dp).clip(inner).background(scheme.surface)
                .border(1.dp, scheme.outlineVariant, inner)
                .padding(8.dp)
        ) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                val pill = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
                Box(
                    Modifier.fillMaxWidth().height(16.dp).clip(pill)
                        .background(scheme.primary.copy(alpha = 0.18f))
                        .border(1.dp, scheme.primary.copy(alpha = 0.6f), pill)
                )
                Box(
                    Modifier.fillMaxWidth(0.7f).height(6.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(3.dp))
                        .background(scheme.onSurface.copy(alpha = 0.25f))
                )
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (c in listOf(scheme.primary, scheme.secondary, scheme.tertiary)) {
                        Box(Modifier.size(12.dp).clip(androidx.compose.foundation.shape.CircleShape).background(c))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                theme.title, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
            )
            if (selected) Icon(
                Icons.Rounded.Check, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary
            )
        }
        Text(
            theme.description, fontSize = 11.sp, maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
