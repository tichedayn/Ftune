package dev.ftune.player

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AppLog {
    private const val FILE_NAME = "ftune.log"
    private const val MAX_FILE_SIZE = 1_000_000L
    private const val ROTATED_FILES = 4
    private const val DUPLICATE_LOG_WINDOW_MS = 30_000L
    private val urlQuery = Regex("""(https?://[^\s?#]+)\?[^\s)"']+""", RegexOption.IGNORE_CASE)
    private val lock = Any()
    private val lastLogged = LinkedHashMap<String, Long>()
    @Volatile private var directory: File? = null

    fun initialize(dataDirectory: File) {
        val logs = File(dataDirectory, "logs")
        if (!logs.exists() && !logs.mkdirs()) {
            System.err.println("Ftune: cannot create log directory: $logs")
            return
        }
        directory = logs
    }

    /**
     * Выполняет [block]; любое исключение пишется в журнал с понятным контекстом (например, "Файл.функция"),
     * а не пробрасывается. Заменяет повторявшиеся `try { ... } catch (e: Throwable) { AppLog.error("...:123", e) }`:
     * контекст теперь не содержит номер строки, который устаревал при каждой правке.
     */
    inline fun <T> logged(context: String, block: () -> T): T? =
        try { block() } catch (e: Throwable) { error(context, e); null }

    fun error(context: String, error: Throwable) {
        val dir = directory ?: return
        synchronized(lock) {
            try {
                val now = System.currentTimeMillis()
                val key = "${context}|${error.javaClass.name}|${error.message.orEmpty()}"
                val previous = lastLogged.put(key, now)
                if (previous != null && now - previous < DUPLICATE_LOG_WINDOW_MS) return
                while (lastLogged.size > 256) lastLogged.remove(lastLogged.keys.first())
                val file = File(dir, FILE_NAME)
                if (file.length() >= MAX_FILE_SIZE) rotate(dir)
                val stack = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).format(Date())
                val origin = Throwable().stackTrace.firstOrNull { it.className != AppLog::class.java.name }
                    ?.let { "${it.className}.${it.methodName}:${it.lineNumber}" }
                    .orEmpty()
                file.appendText(
                    "[$timestamp] ${redactUrls(context)} [$origin]\n${redactUrls(stack)}\n",
                    Charsets.UTF_8
                )
            } catch (loggingError: Exception) {
                System.err.println("Ftune: failed to write application log")
                loggingError.printStackTrace(System.err)
                error.printStackTrace(System.err)
            }
        }
    }

    fun readAll(): String {
        val dir = directory ?: return ""
        synchronized(lock) {
            return (ROTATED_FILES downTo 1)
                .map { File(dir, "$FILE_NAME.$it") }
                .plus(File(dir, FILE_NAME))
                .filter { it.isFile }
                .joinToString("\n") { it.readText(Charsets.UTF_8) }
        }
    }

    private fun rotate(dir: File) {
        File(dir, "$FILE_NAME.$ROTATED_FILES").delete()
        for (index in ROTATED_FILES - 1 downTo 1) {
            val current = File(dir, "$FILE_NAME.$index")
            if (current.exists() && !current.renameTo(File(dir, "$FILE_NAME.${index + 1}"))) {
                throw IllegalStateException("Cannot rotate $current")
            }
        }
        val current = File(dir, FILE_NAME)
        if (current.exists() && !current.renameTo(File(dir, "$FILE_NAME.1"))) {
            throw IllegalStateException("Cannot rotate $current")
        }
    }

    private fun redactUrls(text: String): String =
        urlQuery.replace(text) { match -> "${match.groupValues[1]}?<redacted>" }
}
