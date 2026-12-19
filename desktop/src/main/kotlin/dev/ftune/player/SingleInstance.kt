package dev.ftune.player

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * Одна копия приложения. Первая копия занимает локальный порт и слушает его; вторая находит порт занятым,
 * просит первую показать окно (и открыть ссылку, если она была) и сразу завершается.
 * Так в трее не появляется несколько значков при повторном запуске.
 */
object SingleInstance {
    private const val PORT = 47615
    private const val HELLO = "FTUNE-SHOW"
    private var server: ServerSocket? = null

    /** true — это первая копия (можно запускаться); false — уже работает другая, ей всё передано, нужно выйти. */
    fun acquire(url: String?): Boolean {
        val loop = InetAddress.getLoopbackAddress()
        try {
            server = ServerSocket(PORT, 8, loop)
            return true
        } catch (loggedError: Exception) { AppLog.error("Caught exception in SingleInstance.acquire", loggedError) }
        // порт занят — пробуем достучаться до уже запущенной копии
        try {
            Socket(loop, PORT).use { s ->
                s.soTimeout = 3000
                val out = s.getOutputStream()
                out.write("$HELLO ${url.orEmpty()}\n".toByteArray(Charsets.UTF_8))
                out.flush()
                val reply = s.getInputStream().bufferedReader(Charsets.UTF_8).readLine()
                if (reply == "OK") return false
            }
        } catch (loggedError: Exception) { AppLog.error("Caught exception in SingleInstance.acquire #2", loggedError) }
        // порт занят чужой программой или первая копия не отвечает — работаем как обычно
        return true
    }

    /** Вызывается в первой копии: когда запускают вторую, приходит её ссылка (или null). Вызов — из фонового потока. */
    fun listen(onSecondLaunch: (String?) -> Unit) {
        val srv = server ?: return
        thread(name = "single-instance", isDaemon = true) {
            while (!srv.isClosed) {
                try {
                    srv.accept().use { c ->
                        c.soTimeout = 3000
                        val line = c.getInputStream().bufferedReader(Charsets.UTF_8).readLine().orEmpty()
                        if (line.startsWith(HELLO)) {
                            c.getOutputStream().apply { write("OK\n".toByteArray()); flush() }
                            onSecondLaunch(line.removePrefix(HELLO).trim().ifEmpty { null })
                        }
                    }
                } catch (loggedError: Exception) { AppLog.error("Caught exception in SingleInstance.listen", loggedError) }
            }
        }
    }

    fun release() {
        try { server?.close() } catch (loggedError: Exception) { AppLog.error("Caught exception in SingleInstance.release", loggedError) }
    }
}
