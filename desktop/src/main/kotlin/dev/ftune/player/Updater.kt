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
import androidx.compose.material3.TextButton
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
import kotlinx.coroutines.delay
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
import java.util.concurrent.TimeUnit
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
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    /** Последняя попытка не удалась: рядом с кнопкой появляется ссылка на страницу релиза. */
    var failed by mutableStateOf(false)
        private set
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
        failed = false
        checkedOnce = true
        scope.launch {
            try {
                val url = installerUrl
                if (url == null) check() else install(url)
            } catch (e: Exception) {
                hasUpdate = false
                installerUrl = null
                failed = true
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
        val urls = (0 until assets.length()).map { assets.getJSONObject(it).getString("browser_download_url") }
        // новый установщик (тёмный, с «Запустить Ftune»); у старых релизов был только .msi
        val installer = urls.firstOrNull { it.substringAfterLast('/').let { n -> n.startsWith("Ftune-Setup", true) && n.endsWith(".exe", true) } }
            ?: urls.firstOrNull { it.endsWith(".exe", true) }
            ?: urls.firstOrNull { it.endsWith(".msi", true) }
        hasUpdate = true
        if (installer == null) {
            // Релиз создаётся сразу по тегу, а установщик Windows прикрепляется позже, когда закончится его сборка
            installerUrl = PAGE
            setStatus { tr("Версия {0} вышла, но установщик ещё собирается. Нажмите, чтобы открыть страницу релиза", version) }
            return
        }
        installerUrl = installer
        setStatus { tr("Вышла версия {0}. Нажмите, чтобы установить (приложение закроется)", version) }
    }

    private suspend fun install(url: String) {
        if (url == PAGE) {
            Desktop.getDesktop().browse(URI(PAGE))
            return
        }
        setStatus { tr("Скачиваю…") }
        val file = withContext(Dispatchers.IO) {
            val target = File.createTempFile("Ftune-update-", if (url.endsWith(".exe")) ".exe" else ".msi")
            http.newCall(Request.Builder().url(url).build()).execute().use {
                if (!it.isSuccessful) throw IOException(tr("скачивание: {0}", it.code))
                target.outputStream().use { out -> it.body!!.byteStream().copyTo(out) }
            }
            target
        }
        // слишком маленький файл — не установщик (ошибка сборки или обрезанная загрузка)
        if (file.length() < 1_000_000L) {
            file.delete()
            throw IOException(tr("файл обновления повреждён ({0} КБ)", file.length() / 1024))
        }
        setStatus { tr("Запускаю установщик…") }
        if (file.name.endsWith(".exe", true)) {
            // Тихое обновление: только окно прогресса, без вопросов и без перезагрузки,
            // Ftune закрывается и после установки запускается сам (см. [Run] в ftune.iss).
            // Права администратора запрашиваются через RunAs (UAC).
            val path = file.absolutePath.replace("'", "''")
            val ps = ProcessBuilder(
                "powershell", "-NoProfile", "-WindowStyle", "Hidden", "-Command",
                "try { Start-Process -FilePath '$path' " +
                    "-ArgumentList '/SILENT','/NORESTART','/CLOSEAPPLICATIONS','/SUPPRESSMSGBOXES' " +
                    "-Verb RunAs -ErrorAction Stop } catch { exit 1 }"
            ).redirectErrorStream(true).start()
            val code = withContext(Dispatchers.IO) { ps.waitFor() }
            if (code != 0) throw IOException(tr("установка отменена"))
        } else {
            // старые релизы с .msi
            val opened = runCatching { Desktop.getDesktop().open(file) }
            if (opened.isFailure) ProcessBuilder("msiexec", "/i", file.absolutePath, "/norestart").start()
        }
        // Даём установщику стартовать, потом закрываем приложение, чтобы файлы не были заняты.
        delay(1000)
        exitProcess(0)
    }

    /** Открывает страницу последнего релиза в браузере (запасной путь). */
    fun openReleasePage() {
        runCatching { Desktop.getDesktop().browse(URI(PAGE)) }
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
            Row {
                if (Updater.failed) {
                    TextButton(onClick = { Updater.openReleasePage() }) { Text(tr("Релиз")) }
                }
                Button(onClick = { Updater.onClick() }, enabled = !Updater.busy) {
                    Text(if (Updater.hasUpdate) tr("Установить") else tr("Проверить"))
                }
            }
        }
    )
}