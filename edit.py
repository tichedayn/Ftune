import io
S='shared/src/main/kotlin/dev/ftune/player/'
D='desktop/src/main/kotlin/dev/ftune/player/'
A='android/app/src/main/java/dev/ftune/player/'
def rd(p): return open(p,encoding='utf-8',newline='').read().replace('\r\n','\n')
def wr(p,s): open(p,'w',encoding='utf-8',newline='').write(s.replace('\n','\r\n'))
def sub(p,old,new,count=1):
    s=rd(p); assert s.count(old)==count,(p,old,s.count(old)); wr(p,s.replace(old,new))

# ---- очередь: миниатюры и перетаскивание
p=S+'UserQueue.kt'; s=rd(p)
a=s.index('                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {')
b=s.index('        confirmButton = {')
s=s[:a]+'''                QueueList(ids, onMove, onRemove)
            }
        },
'''+s[b:]
s+='''
private val QUEUE_ROW = 56.dp

/** Список очереди: строку можно тащить мышью, а пальцем — за значок слева или после долгого нажатия. */
@Composable
private fun QueueList(ids: List<String>, onMove: (Int, Int) -> Unit, onRemove: (String) -> Unit) {
    val state = rememberLazyListState()
    val rowPx = with(LocalDensity.current) { QUEUE_ROW.toPx() }
    var dragId by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableStateOf(0f) }
    var local by remember { mutableStateOf<List<String>?>(null) }
    // пока тащим, порядок свой; если очередь за это время изменилась (сменился трек), берём новую
    val current by rememberUpdatedState(ids)
    val shown = local?.takeIf { it.size == ids.size && it.toSet() == ids.toSet() } ?: ids
    val move by rememberUpdatedState(onMove)

    /** Меняет местами с соседями, пока смещение больше половины строки. */
    fun settle() {
        val id = dragId ?: return
        val list = (local?.takeIf { it.toSet() == current.toSet() } ?: current).toMutableList()
        var i = list.indexOf(id)
        if (i < 0) return
        val first = state.firstVisibleItemIndex
        val scroll = state.firstVisibleItemScrollOffset
        var touched = false
        while (offset > rowPx / 2 && i < list.lastIndex) {
            touched = touched || i == first || i + 1 == first
            list.add(i + 1, list.removeAt(i)); i++; offset -= rowPx
        }
        while (offset < -rowPx / 2 && i > 0) {
            touched = touched || i == first || i - 1 == first
            list.add(i - 1, list.removeAt(i)); i--; offset += rowPx
        }
        offset = offset.coerceIn(-rowPx, rowPx)
        local = list
        // LazyColumn держится за ключ первой строки: без этого список прыгает при её перестановке
        if (touched) state.requestScrollToItem(first, scroll)
    }

    fun finish() {
        val id = dragId ?: return
        val from = current.indexOf(id)
        val to = local?.indexOf(id) ?: from
        if (from >= 0 && to >= 0 && from != to) move(from, to.coerceAtMost(current.lastIndex))
        dragId = null
        local = null
        offset = 0f
    }

    // автопрокрутка, когда строку подвели к краю списка
    LaunchedEffect(dragId) {
        while (dragId != null) {
            withFrameNanos { }
            val info = state.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == dragId } ?: continue
            val top = item.offset + offset
            val step = when {
                top < info.viewportStartOffset -> -rowPx / 8
                top + item.size > info.viewportEndOffset -> rowPx / 8
                else -> 0f
            }
            if (step != 0f) {
                offset += state.scrollBy(step)
                settle()
            }
        }
    }

    fun Modifier.dragRow(id: String, immediate: Boolean) = pointerInput(id, immediate) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val start = if (immediate || down.type == PointerType.Mouse)
                awaitVerticalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
            else awaitLongPressOrCancellation(down.id)
            if (start != null && dragId == null) {
                offset = 0f
                dragId = id
                try {
                    drag(start.id) { change ->
                        offset += change.positionChange().y
                        change.consume()
                        settle()
                    }
                } finally {
                    finish()
                }
            }
        }
    }

    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp), state = state) {
        items(shown, key = { it }) { id ->
            val dragged = id == dragId
            val file = remember(id) { File(id) }
            val cover = remember(id) { File(file.parentFile, file.nameWithoutExtension + ".jpg").takeIf { it.exists() } }
            val artist = remember(id) {
                runCatching { File(file.parentFile, file.nameWithoutExtension + ".txt").readText().trim() }.getOrDefault("")
            }
            val colors = MaterialTheme.colorScheme
            Surface(
                modifier = Modifier.fillMaxWidth().height(QUEUE_ROW)
                    .zIndex(if (dragged) 1f else 0f)
                    .graphicsLayer { translationY = if (dragged) offset else 0f }
                    .dragRow(id, immediate = false),
                shape = RoundedCornerShape(12.dp),
                color = if (dragged) colors.surfaceVariant else Color.Transparent,
                shadowElevation = if (dragged) 6.dp else 0.dp
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(32.dp, QUEUE_ROW).dragRow(id, immediate = true), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.DragHandle, tr("Перетащить"), Modifier.size(20.dp), tint = colors.onSurfaceVariant.copy(alpha = 0.6f))
                    }
                    Cover(cover, Modifier.size(44.dp), corner = 8.dp, iconSize = 20.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            titleText(file.nameWithoutExtension, artist, colors.onSurfaceVariant),
                            style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        if (artist.isNotEmpty()) Text(
                            artist, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onRemove(id) }, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.Close, null) }
                }
            }
        }
    }
}
'''
s=s.replace('''import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
''','''import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
''').replace('''import androidx.compose.ui.Modifier
''','''import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
''')
wr(p,s)

# ---- окно языка
wr(S+'LanguageDialog.kt','''package dev.ftune.player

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
                                if (option.badge == null) Icon(Icons.Rounded.PhoneAndroid.takeIf { isAndroid } ?: Icons.Rounded.Computer, null, tint = tint)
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
''')
for base,ind in ((A,20),(D,16)):
    p=base+'SettingsTab.kt'; s=rd(p)
    a=s.index(' '*ind+'if (languageOpen) {\n')
    end='\n'+' '*ind+'}\n'
    b=s.index(end,a)+len(end)
    wr(p,s[:a]+' '*ind+'if (languageOpen) LanguageDialog(language, onSetLanguage) { languageOpen = false }\n'+s[b:])

# ---- счётчик загрузок
p=D+'TitleSearch.kt'
sub(p,'Badge(Modifier.align(Alignment.TopEnd).offset(x = 5.dp, y = (-4).dp)) { Text("$liveCount", fontSize = 9.sp) }',
'''// обычный счётчик серый: красный только у ошибок
                Badge(Modifier.align(Alignment.TopEnd).offset(x = 5.dp, y = (-4).dp), containerColor = scheme.onSurfaceVariant, contentColor = scheme.surface) {
                    Text("$liveCount", fontSize = 9.sp)
                }''')
p=A+'ScreenHeader.kt'
sub(p,'if (liveCount > 1) Badge(Modifier.offset(x = (-2).dp, y = 2.dp)) { Text("$liveCount", fontSize = 9.sp) }',
'''// обычный счётчик серый: красный только у ошибок
                        if (liveCount > 1) Badge(
                            Modifier.offset(x = (-2).dp, y = 2.dp),
                            containerColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            contentColor = MaterialTheme.colorScheme.surface
                        ) { Text("$liveCount", fontSize = 9.sp) }''')

# ---- feat.
p=S+'TrackNames.kt'
sub(p,'''/** Название без пометок версии и сами пометки. */''','''// «(feat. X)» в скобках или хвост «feat. X» / «ft. X»; без скобок точка обязательна для ft («6 ft Under»)
private val FEAT_INNER = Regex("""(?i)^(?:feat\\.?|ft\\.?|featuring)\\s+(.+)$""")
private val FEAT_TAIL = Regex("""(?i)^(.*?\\S)\\s+(?:feat\\.|ft\\.|featuring\\s)\\s*([^(\\[]+?)(\\s*[(\\[].*)?$""")

/** Название без пометок версии и «feat.», и сами пометки («feat. X» идёт первой). */''')
sub(p,'''    var main = MARK_GROUP.replace(title) {
        val inner = it.groupValues[1].trim()
        if (MARK.containsMatchIn(inner)) { marks.add(inner); "" } else it.value
    }.trim()''','''    var feat: String? = null
    var main = MARK_GROUP.replace(title) {
        val inner = it.groupValues[1].trim()
        val guest = FEAT_INNER.find(inner)
        when {
            guest != null -> { feat = "feat. " + guest.groupValues[1]; "" }
            MARK.containsMatchIn(inner) -> { marks.add(inner); "" }
            else -> it.value
        }
    }.trim()
    FEAT_TAIL.find(main)?.let {
        main = it.groupValues[1] + it.groupValues[3]
        feat = "feat. " + it.groupValues[2].trim()
    }''')
sub(p,'''        marks.add(0, it.groupValues[2])
    }
''','''        marks.add(0, it.groupValues[2])
    }
    feat?.let { marks.add(0, it) }
''')
p=S+'TitleText.kt'
sub(p,'''        if (marks.isNotEmpty()) {
            withStyle''','''        val (feat, versions) = marks.partition { it.startsWith("feat. ") }
        // гости — мелко в строке, имена с заглавных буквами как есть
        feat.firstOrNull()?.let {
            withStyle(SpanStyle(color = dim, fontSize = 0.75.em)) { append(" $it") }
        }
        if (versions.isNotEmpty()) {
            withStyle''')
sub(p,'marks.joinToString(", ").lowercase()','versions.joinToString(", ").lowercase()')
sub(p,'имена с заглавных буквами как есть','регистр имён не меняется')
p='desktop/src/test/kotlin/dev/ftune/player/TrackNamesTest.kt'
sub(p,'''        assertEquals("Long Live" to emptyList<String>(), splitVersionMarks("Long Live"))
''','''        assertEquals("Long Live" to emptyList<String>(), splitVersionMarks("Long Live"))
        assertEquals("Song" to listOf("feat. Some One"), splitVersionMarks("Song (feat. Some One)"))
        assertEquals("Song" to listOf("feat. X", "Remix"), splitVersionMarks("Song ft. X (Remix)"))
        assertEquals("6 ft Under" to emptyList<String>(), splitVersionMarks("6 ft Under"))
''')

# ---- обложка официального трека
wr(S+'OfficialCover.kt','''package dev.ftune.player

/**
 * Квадратная обложка альбома из «Песен» YouTube Music для только что скачиваемого трека.
 * Берётся, только если это тот же ролик или совпали название (с пометками версии), исполнитель и длительность:
 * лучше оставить кадр из ролика, чем поставить чужую обложку.
 */
fun officialCoverUrl(sourceUrl: String, title: String, artist: String, durationSec: Long): String? {
    if (title.isBlank()) return null
    return try {
        pickOfficialCover(searchMusicDirect("$artist $title".trim()).items, sourceUrl, title, artist, durationSec)
    } catch (e: Exception) {
        AppLog.error("Official cover search failed", e)
        null
    }
}

private val VIDEO_ID = Regex("""(?:[?&]v=|youtu\\.be/)([\\w-]{11})""")
private val THUMB_SIZE = Regex("""=w\\d+-h\\d+[^/]*$""")

private fun letters(s: String) = s.lowercase().replace('ё', 'е').filter { it.isLetterOrDigit() }

// название без «feat.», но с пометками версии: ремикс не должен получить обложку оригинала
private fun songKey(title: String, artist: String): String {
    val (main, marks) = splitVersionMarks(shownTitle(stripNameJunk(title), artist))
    return letters(main) + "|" + marks.filterNot { it.startsWith("feat. ") }.map { letters(it) }.sorted().joinToString()
}

private fun artistKeys(s: String): Set<String> =
    s.split(Regex("""(?i)\\s*(?:,|&|;|\\bfeat\\.?|\\bft\\.?|\\s(?:x|и|and)\\s)\\s*"""))
        .map { letters(cleanArtistName(it)) }.filter { it.isNotEmpty() }.toSet()

internal fun pickOfficialCover(found: List<Found>, sourceUrl: String, title: String, artist: String, durationSec: Long): String? {
    val id = VIDEO_ID.find(sourceUrl)?.groupValues?.get(1)
    val wanted = songKey(title, artist)
    val who = artistKeys(artist)
    val match = found.firstOrNull { id != null && VIDEO_ID.find(it.url)?.groupValues?.get(1) == id }
        ?: found.firstOrNull {
            songKey(it.title, it.artist) == wanted &&
                artistKeys(it.artist).any { a -> a in who } &&
                durationSec > 0 && it.duration > 0 && kotlin.math.abs(it.duration - durationSec) <= 7
        }
    val thumb = match?.thumb ?: return null
    // только квадратные обложки альбомов: у них размер задаётся в адресе, просим покрупнее
    return if (THUMB_SIZE.containsMatchIn(thumb)) THUMB_SIZE.replace(thumb, "=w544-h544-l90-rj") else null
}
''')
for p,name in ((D+'Downloader.kt','Downloader'),(A+'Downloads.kt','Downloads')):
    s=rd(p)
    a=s.index('    try {\n        val thumb = info.thumbnails')
    b=s.index('    try {\n        val channel',a)
    end=s.index('\n}\n',b)
    artist=s[b:end]
    artist=artist.replace('        val channel','        val channel').replace('        File(dir, "$base.txt").writeText(artist)\n','        who = artist\n        File(dir, "$base.txt").writeText(artist)\n')
    new='    var who = ""\n'+artist+'''
    // обложка: сначала официальная квадратная, если нашлась, иначе кадр из ролика
    val name = parsed ?: videoTrackName(info.name, info.uploaderName, info.description?.content)
    val official = officialCoverUrl(info.url, name.title, who.ifBlank { name.artist }, info.duration)
    val video = info.thumbnails.maxByOrNull { it.height }?.url
    for (url in listOfNotNull(official, video)) {
        try {
            val rq = okhttp3.Request.Builder().url(url).header("User-Agent", NPDownloader.UA).build()
            val saved = NPDownloader.client.newCall(rq).execute().use { r ->
                if (r.isSuccessful) File(dir, "$base.jpg").writeBytes(r.body!!.bytes())
                r.isSuccessful
            }
            if (saved) break
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }'''
    s=s[:a]+new+s[end:]
    # при импорте не терять обложку, если у сервиса своей нет или она не скачалась
    assert s.count('    File(dir, "$oldBase.jpg").delete()\n')==1
    s=s.replace('    File(dir, "$oldBase.jpg").delete()\n','')
    s=s.replace('    val oldInfo = File(dir, "$oldBase.info")\n','''    // своя обложка сервиса (ниже) заменит эту; если её нет, остаётся уже скачанная
    val oldCover = File(dir, "$oldBase.jpg")
    if (newBase != oldBase && oldCover.exists()) {
        File(dir, "$newBase.jpg").delete()
        oldCover.renameTo(File(dir, "$newBase.jpg"))
    }
    val oldInfo = File(dir, "$oldBase.info")
''')
    wr(p,s)

# ---- строки и список изменений
import glob
p=S+'LangEnglishPart6.kt'; print(rd(p)[-500:])
sub('GLOBALCHANGES_RU.md','- Пометки instrumental, remix и т. п. показываются мелко и тускло\n','''- Пометки instrumental, remix и т. п. показываются мелко и тускло
- «feat.» показывается мелко и тускло
- Очередь: обложки треков и перетаскивание вместо стрелок
- Счётчик загрузок серый, красный только у ошибок
- Новое окно выбора языка
- При скачивании берётся официальная обложка трека, если она нашлась
''')
sub('GLOBALCHANGES.md','- Version marks (instrumental, remix…) are shown small and dimmed\n','''- Version marks (instrumental, remix…) are shown small and dimmed
- “feat.” is shown small and dimmed
- Queue: track covers, drag to reorder instead of arrows
- The download counter is gray; red is for errors only
- Redesigned language dialog
- Downloads use the official track cover when one is found
''')
