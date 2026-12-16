package dev.ftune.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

    private var statusFn by mutableStateOf<(() -> String)?>(null)
    private fun setStatus(text: () -> String) { statusFn = text }
    /** Текст состояния; пока ничего не проверяли, он берётся на текущем языке. */
    var status: String
        get() = statusFn?.invoke() ?: tr("Нажмите, чтобы проверить")
        private set(value) { statusFn = { value } }
    /** Идёт проверка или скачивание. */
    var busy by mutableStateOf(false)
        private set
    /** Найдена новая версия: следующее нажатие её установит. */
    var hasUpdate by mutableStateOf(false)
        private set
    private var installerUrl: String? = null
    private var checkedOnce = false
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

    /** Один раз за запуск проверяет сам, когда открывают настройки («О приложении»). */
    fun autoCheck() {
        if (checkedOnce) return
        checkedOnce = true
        onClick()
    }

    /** Первое нажатие проверяет, второе (если есть новая версия) устанавливает. */
    fun onClick() {
        if (busy) return
        busy = true
        checkedOnce = true
        scope.launch {
            try {
                val url = installerUrl
                if (url == null) check() else install(url)
            } catch (e: Exception) {
                hasUpdate = false
                installerUrl = null
                setStatus { tr("Не получилось: {0}. Нажмите, чтобы повторить", e.message) }
            } finally {
                busy = false
            }
        }
    }

    private suspend fun check() {
        setStatus { tr("Проверяю…") }
        val json = withContext(Dispatchers.IO) {
            http.newCall(Request.Builder().url(LATEST).build()).execute().use {
                if (!it.isSuccessful) throw IOException(tr("GitHub ответил {0}", it.code))
                JSONObject(it.body!!.string())
            }
        }
        val version = json.getString("tag_name").removePrefix("v")
        if (!isNewer(version, AppInfo.VERSION)) {
            hasUpdate = false
            setStatus { tr("У вас последняя версия {0}", AppInfo.VERSION) }
            return
        }
        if (!System.getProperty("os.name").startsWith("Windows")) {
            installerUrl = PAGE
            hasUpdate = true
            setStatus { tr("Вышла версия {0}. Нажмите, чтобы открыть страницу релиза", version) }
            return
        }
        val assets = json.getJSONArray("assets")
        installerUrl = (0 until assets.length())
            .map { assets.getJSONObject(it).getString("browser_download_url") }
            .firstOrNull { it.endsWith(".msi") }
            ?: throw IOException(tr("в релизе {0} пока нет .msi", version))
        hasUpdate = true
        setStatus { tr("Вышла версия {0}. Нажмите, чтобы установить (приложение закроется)", version) }
    }

    private suspend fun install(url: String) {
        if (url == PAGE) {
            Desktop.getDesktop().browse(URI(PAGE))
            return
        }
        setStatus { tr("Скачиваю…") }
        val file = withContext(Dispatchers.IO) {
            val target = File.createTempFile("Ftune-update-", ".msi")
            http.newCall(Request.Builder().url(url).build()).execute().use {
                if (!it.isSuccessful) throw IOException(tr("скачивание: {0}", it.code))
                target.outputStream().use { out -> it.body!!.byteStream().copyTo(out) }
            }
            target
        }
        ProcessBuilder("msiexec", "/i", file.absolutePath).start()
        exitProcess(0)
    }
}

/** Строка проверки обновлений в настройках, прямо под заголовком «О приложении» рядом с Ftune и Telegram. */
@Composable
fun UpdateRow() {
    LaunchedEffect(Unit) { Updater.autoCheck() }
    ListItem(
        headlineContent = { Text(tr("Обновления")) },
        supportingContent = { Text(Updater.status) },
        trailingContent = {
            Button(onClick = { Updater.onClick() }, enabled = !Updater.busy) {
                Text(if (Updater.hasUpdate) tr("Установить") else tr("Проверить"))
            }
        }
    )
}
