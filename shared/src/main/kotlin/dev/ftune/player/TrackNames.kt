package dev.ftune.player

import org.json.JSONObject
import java.io.File

/** Название и исполнитель после очистки; artist пустой, если определить не удалось. */
data class ParsedName(
    val title: String,
    val artist: String,
    /** Взято из готовых данных площадки, а не угадано по заголовку: перепроверять не нужно. */
    val exact: Boolean = false
)

// Слова, по которым скобки в названии ролика считаются мусором: «(Official Video)», «[Lyrics]», «【MV】».
private val JUNK = setOf(
    "official", "video", "audio", "lyric", "lyrics", "mv", "clip", "hd", "hq", "4k", "8k", "hdr", "visualizer", "visualiser",
    "explicit", "oficial", "clipe", "1080p", "720p", "dir", "directed",
    "клип", "премьера", "текст", "видео", "аудио", "официальный", "официальное"
)

// Скобки с такими словами несут смысл (другая версия трека) и остаются, даже если рядом есть «official».
private val KEEP = Regex(
    """remix|\bmix\b|cover|\blive\b|acoustic|version|\bedit\b|sped|slowed|reverb|instrumental|nightcore|extended|remaster|demo|feat|\bft\b|ремикс|кавер|лайв|акустик""",
    RegexOption.IGNORE_CASE
)

private val GROUP = Regex("""[(\[{【「『][^)\]}】」』]*[)\]}】」』]""")
private val SITE = Regex("""[a-z0-9-]+\.(com|net|org|ru|me|fm|io|to|cc|su|ua)\b""", RegexOption.IGNORE_CASE)
private val TAIL = Regex(
    """\s*(?:[|/·•]+|\s[-–—]\s)\s*(?:official|lyrics?|audio|video|music video|full|clip|hd|hq|клип|текст|премьера|слушать)\b.*$""",
    RegexOption.IGNORE_CASE
)
private val HASHTAG = Regex("""\s#\S+""")
private val SPLIT = Regex("""^(.+?)(?:\s+[-–—]+\s*|\s*[-–—]+\s+)(.+)$""")
// «Артист «Название»», «Артист: Название», «Название | Артист»: делим, только если одна из частей — имя канала
private val QUOTED = Regex("""^(.+?)\s*[«"“](.+)[»"”]$""")
private val OTHER_SPLIT = Regex("""^(.+?)(?:\s*[|｜：]\s*|:\s+)(.+)$""")
private val NUMBER = Regex("""^\d{1,3}\s*[.)]\s*(?=\D)|^\d{1,3}\s+[-–—]\s+""")
private val TRASH_END = Regex("""[\s\-–—|:,;/]+$""")

private fun junkGroup(g: String): Boolean {
    val inner = g.substring(1, g.length - 1).lowercase()
    if (inner.isBlank()) return true
    if (KEEP.containsMatchIn(inner)) return false
    if (SITE.containsMatchIn(inner)) return true
    return inner.split(Regex("""[^\p{L}\p{N}]+""")).any { it in JUNK }
}

// «(prod. by X)», «[Prod. X]» и хвост «prod. by X» — это автор бита, а не название
private val PROD_GROUP = Regex("""(?i)[(\[{【]\s*(?:prod(?:\.|\s+by\b|uced\s+by\b)|прод\.)[^)\]}】]*[)\]}】]""")
private val PROD_TAIL = Regex("""(?i)\s*(?:[|/,]\s*|\s[-–—]\s*)?(?<!\p{L})(?:prod\.|prod\s+by\b|produced\s+by\b|прод\.).*$""")

fun stripProducer(title: String): String {
    val clean = PROD_TAIL.replace(PROD_GROUP.replace(title, " "), "").replace(Regex("""\s+"""), " ").trim()
    return clean.ifEmpty { title }
}

// Пометки версии, которые показываются мелко и тускло после названия
private val MARK = Regex("""(?i)(?<!\p{L})(instrumental|инструментал|минус|karaoke|караоке|remix|ремикс|acoustic|sped[ -]?up|slowed|reverb|nightcore|remaster(?:ed)?|cover|кавер|live|demo|extended)(?!\p{L})""")
// без скобок отделяем только то, что вряд ли бывает частью самого названия («Long Live» остаётся как есть)
private val BARE_MARK = Regex("""(?i)^(.*?\S)\s*(?:[-–—|]\s*|\s)(instrumental|инструментал|минус|karaoke|караоке)(\s*\(\d+\))?$""")
private val MARK_GROUP = Regex("""\s*[(\[]([^)\]]*)[)\]]""")

// «(feat. X)» в скобках или хвост «feat. X» / «ft. X»; без скобок точка обязательна для ft («6 ft Under»)
private val FEAT_INNER = Regex("""(?i)^(?:feat\.?|ft\.?|featuring)\s+(.+)$""")
private val FEAT_TAIL = Regex("""(?i)^(.*?\S)\s+(?:feat\.|ft\.|featuring\s)\s*([^(\[]+?)(\s*[(\[].*)?$""")

/** Название без пометок версии и «feat.», и сами пометки («feat. X» идёт первой). */
fun splitVersionMarks(title: String): Pair<String, List<String>> {
    val marks = mutableListOf<String>()
    var feat: String? = null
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
    }
    BARE_MARK.find(main)?.let {
        main = it.groupValues[1] + it.groupValues[3]
        marks.add(0, it.groupValues[2])
    }
    feat?.let { marks.add(0, it) }
    return if (main.isBlank()) title to emptyList() else main to marks
}

private fun squash(s: String) = s.replace(Regex("""\s+"""), " ").trim()

/** Убирает из названия служебный мусор: скобки «Official Video», хвосты «| Lyrics», хэштеги, подчёркивания. */
fun stripNameJunk(raw: String, leadingNumber: Boolean = false): String {
    var s = raw.trim()
    if (!s.contains(' ') && s.contains('_')) s = s.replace('_', ' ')
    s = GROUP.replace(s) { if (junkGroup(it.value)) " " else it.value }
    s = HASHTAG.replace(" $s", "")
    s = stripProducer(s)
    s = TAIL.replace(s, "")
    if (leadingNumber) s = NUMBER.replace(squash(s), "")
    s = squash(s).replace(TRASH_END, "")
    // название целиком в кавычках
    if (s.length > 2 && ((s.first() == '«' && s.last() == '»') || (s.first() == '"' && s.last() == '"'))) s = s.substring(1, s.length - 1)
    return squash(s)
}

/** Имя канала → имя исполнителя: «Artist - Topic», «ArtistVEVO», «Artist Official». */
fun cleanArtistName(raw: String): String =
    squash(raw.replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""(?<=\p{L})VEVO$|\s+VEVO$""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s+Official$""", RegexOption.IGNORE_CASE), ""))

private fun key(s: String) = s.lowercase().replace('ё', 'е').filter { it.isLetterOrDigit() }

/**
 * Название и исполнитель из заголовка ролика или имени файла: «Артист - Название (Official Video)».
 * [uploader] — запасной исполнитель (канал). [knownArtist] — исполнитель, которому можно доверять: тогда левая часть
 * «X - Y» отделяется, только если она совпадает с ним (у сервисов плейлистов «Part - 1» — это название).
 */
fun cleanTrackName(raw: String, uploader: String? = null, knownArtist: String? = null, fromFile: Boolean = false): ParsedName {
    val text = stripNameJunk(raw, fromFile)
    val fallbackArtist = cleanArtistName(uploader.orEmpty())
    if (text.isBlank()) return ParsedName(raw.trim(), fallbackArtist)
    // «Песни» YouTube Music: канал «X - Topic» — это исполнитель, а всё название — это название песни
    if (knownArtist == null && uploader?.trim()?.endsWith("- Topic", ignoreCase = true) == true)
        return ParsedName(text, fallbackArtist)
    val m = SPLIT.find(text)
    if (m != null) {
        val left = cleanArtistName(m.groupValues[1])
        val right = m.groupValues[2].trim()
        val trusted = knownArtist?.takeIf { it.isNotBlank() }
        // обратный порядок «Название - Артист»: правая часть совпала с исполнителем
        val hint = key(trusted ?: fallbackArtist)
        if (hint.isNotEmpty() && key(cleanArtistName(right)) == hint && key(left) != hint)
            return ParsedName(m.groupValues[1].trim(), cleanArtistName(right))
        val ok = left.isNotEmpty() && right.isNotEmpty() && left.length <= 60 &&
            (trusted == null || key(trusted).contains(key(left)) || key(left).contains(key(trusted)))
        if (ok) return ParsedName(right, left)
    }
    val channel = key(cleanArtistName(knownArtist ?: fallbackArtist))
    if (m == null && channel.isNotEmpty()) {
        for (pattern in listOf(QUOTED, OTHER_SPLIT)) {
            val parts = pattern.find(text) ?: continue
            val (first, second) = parts.destructured
            if (key(cleanArtistName(first)) == channel) return ParsedName(second.trim(), cleanArtistName(first))
            if (pattern == OTHER_SPLIT && key(cleanArtistName(second)) == channel)
                return ParsedName(first.trim(), cleanArtistName(second))
        }
    }
    return ParsedName(text, fallbackArtist)
}

/**
 * Описание автоматически созданных роликов YouTube («Provided to YouTube by …») содержит точные
 * название и исполнителей: строка «Название · Артист · Артист». null — описание не такое.
 */
fun parseAutoDescription(description: String): ParsedName? {
    val plain = description
        .replace(Regex("""(?i)<br\s*/?>"""), "\n")
        .replace(Regex("<[^>]+>"), "")
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
    val lines = plain.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.firstOrNull()?.startsWith("Provided to YouTube by", ignoreCase = true) != true) return null
    val parts = lines.getOrNull(1)?.split(" · ")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: return null
    if (parts.size < 2) return null
    return ParsedName(parts.first(), parts.drop(1).distinct().joinToString(", "), exact = true)
}

/** Название и исполнитель ролика: сначала точные данные из описания, иначе разбор заголовка. */
fun videoTrackName(title: String, uploader: String?, description: String?): ParsedName =
    description?.let { parseAutoDescription(it) } ?: cleanTrackName(title, uploader)

private val AUTHOR_PREFIX = Regex("""^(.+?)\s+[-–—]\s+(.+)$""")

/**
 * Название для показа: «Артист - Название» без автора, если он совпадает с исполнителем трека.
 * Файл не переименовывается, поэтому это действует и на уже скачанные треки.
 */
fun shownTitle(raw: String, artist: String): String {
    val title = stripProducer(raw)
    val m = AUTHOR_PREFIX.find(title) ?: return title
    val (left, right) = m.destructured
    val who = key(cleanArtistName(artist))
    return if (who.isNotEmpty() && key(cleanArtistName(left)) == who) right.trim() else title
}

private val PLACEHOLDER = Regex("""(?i)^(track|трек|unknown|untitled|без названия|audio)\s*\d*$""")

/** Для своего файла: название берём из тега, если он осмысленный, иначе из имени файла. */
fun cleanImportName(fileBase: String, tagTitle: String?, tagArtist: String?): ParsedName {
    val title = tagTitle?.trim().orEmpty()
    val artist = tagArtist?.trim().orEmpty()
    val source = if (title.isNotBlank() && !PLACEHOLDER.matches(title)) title else fileBase
    val parsed = cleanTrackName(source, knownArtist = artist.ifBlank { null }, fromFile = true)
    return ParsedName(parsed.title.ifBlank { fileBase }, artist.ifBlank { parsed.artist })
}

/**
 * Имя файла для нового трека: [base]; если занято чужим треком — [alt] («Артист - Название»); если и оно занято — «(2)».
 * Занятое именем того же ролика (тот же url в .info) можно перезаписать, как раньше.
 */
fun freeTrackBase(dir: File, base: String, alt: String?, url: String, exts: Collection<String>): String {
    fun taken(b: String) = exts.any { File(dir, "$b.$it").exists() }
    fun same(b: String) = runCatching { JSONObject(infoFile(dir, b).readText()).optString("url") == url }.getOrDefault(false)
    for (c in listOfNotNull(base, alt)) if (!taken(c) || same(c)) return c
    var n = 2
    while (taken("$base ($n)") && !same("$base ($n)")) n++
    return "$base ($n)"
}

/**
 * Варианты запроса текста песни: сначала как есть, затем без мусора, только первый исполнитель, без скобок
 * и (в самом конце) с переставленными исполнителем и названием.
 */
fun lyricsQueryVariants(who: String, name: String): List<Pair<String, String>> {
    val out = LinkedHashMap<String, Pair<String, String>>()
    fun add(w: String, n: String) {
        val a = squash(w)
        val b = squash(n)
        if (b.isNotEmpty()) out.putIfAbsent(key(a) + "|" + key(b), a to b)
    }
    add(who, name)
    val parsed = cleanTrackName(name, who)
    val artist = parsed.artist.ifBlank { cleanArtistName(who) }
    add(artist, parsed.title)
    val first = artist.split(Regex("""\s*(?:,|&|;|\+|\bfeat\.?|\bft\.?|\bx\b|\bи\b|\band\b)\s*""", RegexOption.IGNORE_CASE)).first()
    val bare = squash(parsed.title.replace(GROUP, " ").replace(Regex("""\s+(?:feat|ft)\b\.?.*$""", RegexOption.IGNORE_CASE), ""))
    add(first, bare)
    add(artist, bare)
    if (artist.isNotBlank()) add(parsed.title, artist)
    return out.values.toList()
}

private val BAD_FILE_CHARS = Regex("""[\\/:*?"<>|\u0000-\u001F]""")

/** Название → допустимое имя файла. */
fun cleanBase(title: String): String = title.replace(BAD_FILE_CHARS, "_").trim().take(100).trimEnd('.', ' ')

/**
 * Для уже скопированного своего файла: подбирает чистое имя ([wanted]) и переименовывает файл вместе с
 * обложкой, автором и .info. Возвращает новое имя без расширения (или прежнее, если менять нечего или не вышло).
 */
fun renameImported(dir: File, base: String, ext: String, wanted: String, exts: Collection<String>): String {
    val want = cleanBase(wanted)
    if (want.isEmpty() || want == base) return base
    fun taken(b: String) = exts.any { File(dir, "$b.$it").exists() } || coverFile(dir, b).exists() || infoFile(dir, b).exists()
    var candidate = want
    var n = 2
    while (taken(candidate)) candidate = "$want ($n)".also { n++ }
    if (!File(dir, "$base.$ext").renameTo(File(dir, "$candidate.$ext"))) return base
    coverFile(dir, base).takeIf { it.exists() }?.renameTo(coverFile(dir, candidate))
    infoFile(dir, base).takeIf { it.exists() }?.renameTo(infoFile(dir, candidate))
    return candidate
}
