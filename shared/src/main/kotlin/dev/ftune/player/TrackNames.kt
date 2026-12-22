package dev.ftune.player

import org.json.JSONObject
import java.io.File

/** Название и исполнитель после очистки; artist пустой, если определить не удалось. */
data class ParsedName(val title: String, val artist: String)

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
private val SPLIT = Regex("""^(.+?)\s+[-–—]\s+(.+)$""")
private val NUMBER = Regex("""^\d{1,3}\s*[.)]\s*(?=\D)|^\d{1,3}\s+[-–—]\s+""")
private val TRASH_END = Regex("""[\s\-–—|:,;/]+$""")

private fun junkGroup(g: String): Boolean {
    val inner = g.substring(1, g.length - 1).lowercase()
    if (inner.isBlank()) return true
    if (KEEP.containsMatchIn(inner)) return false
    if (SITE.containsMatchIn(inner)) return true
    return inner.split(Regex("""[^\p{L}\p{N}]+""")).any { it in JUNK }
}

private fun squash(s: String) = s.replace(Regex("""\s+"""), " ").trim()

/** Убирает из названия служебный мусор: скобки «Official Video», хвосты «| Lyrics», хэштеги, подчёркивания. */
fun stripNameJunk(raw: String, leadingNumber: Boolean = false): String {
    var s = raw.trim()
    if (!s.contains(' ') && s.contains('_')) s = s.replace('_', ' ')
    s = GROUP.replace(s) { if (junkGroup(it.value)) " " else it.value }
    s = HASHTAG.replace(" $s", "")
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
    return ParsedName(text, fallbackArtist)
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
    fun same(b: String) = runCatching { JSONObject(File(dir, "$b.info").readText()).optString("url") == url }.getOrDefault(false)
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
    fun taken(b: String) = exts.any { File(dir, "$b.$it").exists() } || File(dir, "$b.jpg").exists() || File(dir, "$b.txt").exists()
    var candidate = want
    var n = 2
    while (taken(candidate)) candidate = "$want ($n)".also { n++ }
    if (!File(dir, "$base.$ext").renameTo(File(dir, "$candidate.$ext"))) return base
    for (e in listOf("jpg", "txt", "info")) File(dir, "$base.$e").takeIf { it.exists() }?.renameTo(File(dir, "$candidate.$e"))
    return candidate
}
