package dev.ftune.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * Обновление из GitHub Releases: проверяет последний релиз, скачивает .apk и открывает системную установку.
 * Установится только поверх приложения, подписанного тем же ключом (см. docs/RELEASE_RU.md).
 */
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
    private var apkUrl: String? = null
    private var latestVersion = ""
    private var checkedOnce = false
    private val http = OkHttpClient()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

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

    /** Один раз за запуск проверяет сам, когда открывают «О приложении». */
    fun autoCheck(ctx: Context) {
        if (checkedOnce) return
        onClick(ctx)
    }

    /** Первое нажатие проверяет, второе (если есть новая версия) скачивает и ставит. */
    fun onClick(ctx: Context) {
        if (busy) return
        busy = true
        checkedOnce = true
        val app = ctx.applicationContext
        scope.launch {
            try {
                val url = apkUrl
                if (url == null) check(installedVersion(app)) else install(app, url)
            } catch (e: Exception) {
                hasUpdate = false
                apkUrl = null
                setStatus { tr("Не получилось: {0}. Нажмите, чтобы повторить", e.message) }
            } finally {
                busy = false
            }
        }
    }

    private suspend fun check(current: String) {
        setStatus { tr("Проверяю…") }
        val json = withContext(Dispatchers.IO) {
            http.newCall(Request.Builder().url(LATEST).build()).execute().use {
                if (!it.isSuccessful) throw IOException(tr("GitHub ответил {0}", it.code))
                JSONObject(it.body!!.string())
            }
        }
        val version = json.getString("tag_name").removePrefix("v")
        if (!isNewer(version, current)) {
            hasUpdate = false
            setStatus { tr("У вас последняя версия {0}", current) }
            return
        }
        val assets = json.getJSONArray("assets")
        val apk = (0 until assets.length())
            .map { assets.getJSONObject(it).getString("browser_download_url") }
            .firstOrNull { it.endsWith(".apk") }
            ?: throw IOException(tr("в релизе {0} пока нет .apk", version))
        latestVersion = version
        apkUrl = apk
        hasUpdate = true
        setStatus { tr("Вышла версия {0}. Нажмите, чтобы скачать и установить", version) }
    }

    private suspend fun install(ctx: Context, url: String) {
        // Без разрешения «Установка неизвестных приложений» система установку не запустит
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            setStatus { tr("Разрешите Ftune устанавливать приложения и нажмите ещё раз") }
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        setStatus { tr("Скачиваю…") }
        val file = withContext(Dispatchers.IO) {
            val dir = File(ctx.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
            val target = File(dir, "Ftune-$latestVersion.apk")
            http.newCall(Request.Builder().url(url).build()).execute().use {
                if (!it.isSuccessful) throw IOException(tr("скачивание: {0}", it.code))
                target.outputStream().use { out -> it.body!!.byteStream().copyTo(out) }
            }
            target
        }
        // слишком маленький файл — не приложение (ошибка сборки или обрезанная загрузка)
        if (file.length() < 1_000_000L) {
            file.delete()
            throw IOException(tr("файл обновления повреждён ({0} КБ)", file.length() / 1024))
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        setStatus { tr("Подтвердите установку в окне системы") }
    }
}

/** Строка проверки обновлений в настройках, прямо под заголовком «О приложении» рядом с Ftune и Telegram. */
@Composable
fun UpdateRow() {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { Updater.autoCheck(ctx) }
    ListItem(
        headlineContent = { Text(tr("Обновления")) },
        supportingContent = { Text(Updater.status) },
        trailingContent = {
            Button(onClick = { Updater.onClick(ctx) }, enabled = !Updater.busy) {
                Text(if (Updater.hasUpdate) tr("Установить") else tr("Проверить"))
            }
        }
    )
}
