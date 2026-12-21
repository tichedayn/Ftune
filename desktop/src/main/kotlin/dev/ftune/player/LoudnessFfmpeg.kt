package dev.ftune.player

import java.io.File

/** ffmpeg из установщика (ресурсы приложения); при запуске из исходников — тот, что есть в PATH. */
private val ffmpegPath: String by lazy {
    val name = if (System.getProperty("os.name").startsWith("Windows")) "ffmpeg.exe" else "ffmpeg"
    System.getProperty("compose.application.resources.dir")
        ?.let { File(it, name) }?.takeIf { it.exists() }?.absolutePath ?: name
}

/** Интегральная громкость файла по EBU R128, LUFS. */
fun measureLoudness(file: File): Float? {
    val p = ProcessBuilder(
        ffmpegPath, "-hide_banner", "-nostats", "-nostdin", "-i", file.absolutePath,
        "-vn", "-af", "ebur128=framelog=verbose", "-f", "null", "-"
    ).redirectErrorStream(true).start()
    val out = p.inputStream.bufferedReader().readText()
    if (p.waitFor() != 0) return null
    return Regex("""\sI:\s+(-?[\d.]+) LUFS""").findAll(out).lastOrNull()?.groupValues?.get(1)?.toFloatOrNull()
        ?.takeIf { it > -60f } // тишину не трогаем
}
