package dev.ftune.player

import androidx.compose.foundation.clickable
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.awt.Desktop
import java.io.File
import java.io.IOException
import java.net.URI
import kotlin.system.exitProcess

/** Обновление из GitHub Releases. На Windows скачивает и запускает .msi, на других ОС открывает страницу релиза. */
object Updater {
    private const val LATEST = "https://api.github.com/repos/tichedayn/Ftune/releases/latest"
    private const val PAGE = "https://github.com/tichedayn/Ftune/releases/latest"

    var status by mutableStateOf(tr("Нажмите, чтобы проверить"))
        private set
    private var installerUrl: String? = null
    private var busy = false
    private val http = OkHttpClient()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Swing)

    fun isNewer(latest: String, current: String): Boolean {
        fun parts(v: String) = v.removePrefix("v").split('.').map { it.toIntOrNull() ?: 0 }
        val a = parts(latest)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }

    /** Первое нажатие проверяет, второе (если есть новая версия) устанавливает. */
    fun onClick() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val url = installerUrl
                if (url == null) check() else install(url)
            } catch (e: Exception) {
                status = "Не получилось: ${e.message}. Нажмите, чтобы повторить"
            } finally {
                busy = false
            }
        }
    }

    private suspend fun check() {
        status = tr("Проверяю…")
        val json = withContext(Dispatchers.IO) {
            http.newCall(Request.Builder().url(LATEST).build()).execute().use {
                if (!it.isSuccessful) throw IOException("GitHub ответил ${it.code}")
                JSONObject(it.body!!.string())
            }
        }
        val version = json.getString("tag_name").removePrefix("v")
        if (!isNewer(version, AppInfo.VERSION)) {
            status = "У вас последняя версия ${AppInfo.VERSION}"
            return
        }
        if (!System.getProperty("os.name").startsWith("Windows")) {
            Desktop.getDesktop().browse(URI(PAGE))
            status = "Вышла версия $version"
            return
        }
        val assets = json.getJSONArray("assets")
        installerUrl = (0 until assets.length())
            .map { assets.getJSONObject(it).getString("browser_download_url") }
            .firstOrNull { it.endsWith(".msi") }
            ?: throw IOException("в релизе $version пока нет .msi")
        status = "Вышла версия $version. Нажмите, чтобы установить (приложение закроется)"
    }

    private suspend fun install(url: String) {
        status = tr("Скачиваю…")
        val file = withContext(Dispatchers.IO) {
            val target = File.createTempFile("Ftune-update-", ".msi")
            http.newCall(Request.Builder().url(url).build()).execute().use {
                if (!it.isSuccessful) throw IOException("скачивание: ${it.code}")
                target.outputStream().use { out -> it.body!!.byteStream().copyTo(out) }
            }
            target
        }
        ProcessBuilder("msiexec", "/i", file.absolutePath).start()
        exitProcess(0)
    }
}

@Composable
fun UpdateItem() {
    ListItem(
        headlineContent = { Text(tr("Проверить обновления")) },
        supportingContent = { Text(Updater.status) },
        modifier = Modifier.clickable { Updater.onClick() }
    )
}
