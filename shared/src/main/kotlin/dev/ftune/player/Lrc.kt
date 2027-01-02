package dev.ftune.player

/** Метка LRC: мм:сс.сс */
internal fun lrcTime(ms: Long): String {
    val cs = (ms.coerceAtLeast(0) + 5) / 10
    return "%02d:%02d.%02d".format(java.util.Locale.ROOT, cs / 6000, cs / 100 % 60, cs % 100)
}

/** Тег [offset:±мс] из чужого файла: положительный показывает текст раньше. */
internal fun lrcOffset(text: String): Long =
    Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L

/** Строки файла без меток — для обычного текста без тайминга. */
internal fun lrcPlainLines(text: String): List<String> =
    text.removePrefix("\uFEFF").lines().map { it.trim() }
        .filter { it.isNotEmpty() && !it.matches(Regex("""\[[a-zA-Z#]+:.*]""")) }
