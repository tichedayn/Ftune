package dev.ftune.player

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.rounded.*
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageInstaller
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import java.util.concurrent.TimeUnit

/**
 * Обновление из GitHub Releases: проверяет последний релиз, скачивает .apk и открывает системную установку.
 * Установится только поверх приложения, подписанного тем же ключом (см. README_RU.md).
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
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    /** Последняя попытка не удалась: рядом с кнопкой появляется ссылка на страницу релиза. */
    var failed by mutableStateOf(false)
        private set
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
        failed = false
        checkedOnce = true
        val app = ctx.applicationContext
        scope.launch {
            try {
                val url = apkUrl
                if (url == null) check(installedVersion(app)) else install(app, url)
            } catch (e: Exception) {
                hasUpdate = false
                apkUrl = null
                failed = true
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
        setStatus { tr("Устанавливаю…") }
        // Основной путь — сеанс PackageInstaller: система сама сообщает, почему установка не удалась.
        // Если он недоступен, открываем файл обычной системной установкой.
        val viaSession = runCatching { withContext(Dispatchers.IO) { commitSession(ctx, file) } }
        if (viaSession.isFailure) viewInstall(ctx, file)
        setStatus { tr("Подтвердите установку в окне системы") }
    }

    private fun commitSession(ctx: Context, file: File) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setSize(file.length())
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            file.inputStream().use { input ->
                session.openWrite("ftune.apk", 0, file.length()).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            val intent = Intent(ctx, InstallResultReceiver::class.java).setPackage(ctx.packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            session.commit(PendingIntent.getBroadcast(ctx, id, intent, flags).intentSender)
        }
    }

    private fun viewInstall(ctx: Context, file: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /** Итог установки от системы (приходит из [InstallResultReceiver]). */
    fun installResult(status: Int, message: String?) {
        busy = false
        failed = status != PackageInstaller.STATUS_SUCCESS && status != PackageInstaller.STATUS_FAILURE_ABORTED
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> {
                hasUpdate = false
                setStatus { tr("Установлено") }
            }
            PackageInstaller.STATUS_FAILURE_ABORTED ->
                setStatus { tr("Установка отменена. Нажмите, чтобы повторить") }
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                setStatus {
                    tr("Android отклонил обновление (другая подпись или версия): {0}. Экспортируйте библиотеку, удалите Ftune и установите новую версию заново", message ?: status)
                }
            PackageInstaller.STATUS_FAILURE_STORAGE ->
                setStatus { tr("Не хватает места для установки") }
            PackageInstaller.STATUS_FAILURE_BLOCKED ->
                setStatus { tr("Установка заблокирована системой: {0}", message ?: status) }
            else ->
                setStatus { tr("Не получилось: {0}. Нажмите, чтобы повторить", message ?: status) }
        }
    }

    /** Открывает страницу последнего релиза в браузере (запасной путь). */
    fun openReleasePage(ctx: Context) {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PAGE)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Принимает ответ системы об установке обновления и показывает окно подтверждения. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            } else {
                intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            }
            confirm?.let { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            return
        }
        Updater.installResult(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
    }
}

/** Строка проверки обновлений в настройках, прямо под заголовком «О приложении» рядом с Ftune и Telegram. */
@Composable
fun UpdateRow() {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { Updater.autoCheck(ctx) }
    ListItem(leadingContent = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.SystemUpdate, null) }, 
        headlineContent = { Text(tr("Обновления")) },
        supportingContent = { Text(Updater.status) },
        trailingContent = {
            Row {
                if (Updater.failed) {
                    TextButton(
                        onClick = { Updater.openReleasePage(ctx) },
                        modifier = Modifier.height(32.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) { Text(tr("Релиз"), fontSize = 12.sp, maxLines = 1) }
                }
                Button(
                    onClick = { Updater.onClick(ctx) },
                    enabled = !Updater.busy,
                    modifier = Modifier.width(96.dp).height(32.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp)
                ) {
                    Text(if (Updater.hasUpdate) tr("Установить") else tr("Проверить"), fontSize = 12.sp, maxLines = 1)
                }
            }
        }
    )
}

/** Небольшое уведомление о новой версии: проверка при запуске, можно закрыть. */
@Composable
internal fun UpdateBanner() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { Updater.autoCheck(ctx) }
    var closed by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    if (!Updater.hasUpdate || closed) return
    androidx.compose.material3.Surface(
        modifier = androidx.compose.ui.Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        color = androidx.compose.material3.MaterialTheme.colorScheme.secondaryContainer
    ) {
        Row(
            androidx.compose.ui.Modifier.padding(start = 14.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            Text(if (Updater.busy) Updater.status else tr("Доступно обновление"), fontSize = 13.sp, maxLines = 1)
            androidx.compose.material3.TextButton(onClick = { Updater.onClick(ctx) }, enabled = !Updater.busy) {
                Text(tr("Установить"), fontSize = 13.sp)
            }
            androidx.compose.material3.IconButton(onClick = { closed = true }) {
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Close, tr("Закрыть"))
            }
        }
    }
}
