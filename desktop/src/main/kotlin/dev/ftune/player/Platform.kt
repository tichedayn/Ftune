package dev.ftune.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

// ---------------- «Toast» ----------------

/** Замена android.widget.Toast: короткое сообщение внизу окна. */
object Toaster {
    var message by mutableStateOf<String?>(null)
        private set
    private var stamp by mutableStateOf(0L)

    fun show(text: String) {
        message = text
        stamp = System.nanoTime()
    }

    fun clear() {
        message = null
    }

    val token: Long get() = stamp
}

@Composable
fun ToastHost() {
    val m = Toaster.message
    LaunchedEffect(m, Toaster.token) {
        if (m != null) {
            delay(3000)
            Toaster.clear()
        }
    }
    if (m != null) {
        Box(Modifier.fillMaxSize().padding(bottom = 104.dp, start = 16.dp, end = 16.dp), contentAlignment = Alignment.BottomCenter) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                tonalElevation = 6.dp,
                shadowElevation = 6.dp
            ) {
                Text(m, Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
            }
        }
    }
}

// ---------------- «Назад» (Esc) ----------------

/** Замена BackHandler: Esc закрывает плеер / окно загрузок / режим выбора. */
object BackHost {
    var handler: (() -> Boolean)? = null

    fun onKey(e: KeyEvent): Boolean =
        e.type == KeyEventType.KeyDown && e.key == Key.Escape && (handler?.invoke() ?: false)
}

// ---------------- Диалоги выбора файла ----------------

fun pickOpenFile(title: String): File? {
    val d = FileDialog(null as Frame?, title, FileDialog.LOAD)
    d.isVisible = true
    val name = d.file ?: return null
    return File(d.directory, name)
}

/** Выбор одного или нескольких аудиофайлов. */
fun pickOpenFiles(title: String): List<File> {
    val d = FileDialog(null as Frame?, title, FileDialog.LOAD)
    d.isMultipleMode = true
    d.setFilenameFilter { _, name -> name.substringAfterLast('.', "").lowercase() in AUDIO_EXT }
    d.isVisible = true
    return d.files?.toList().orEmpty()
}

fun pickSaveFile(title: String, defaultName: String): File? {
    val d = FileDialog(null as Frame?, title, FileDialog.SAVE)
    d.file = defaultName
    d.isVisible = true
    val name = d.file ?: return null
    return File(d.directory, name)
}

fun File.withExtension(ext: String): File =
    if (name.endsWith(".$ext", ignoreCase = true)) this else File(parentFile, "$name.$ext")

// ---------------- Файлы ----------------

/** Копия трека в Музыка/Ftune (аналог MediaStore на Android). */
fun exportToMusic(file: File) {
    val dir = AppPaths.systemMusicDir
    dir.mkdirs()
    file.copyTo(File(dir, file.name), overwrite = true)
}

/** Показывает файл в проводнике. false — не получилось. */
fun openTrackLocation(file: File): Boolean = try {
    val os = (System.getProperty("os.name") ?: "").lowercase()
    when {
        "win" in os -> ProcessBuilder("explorer.exe", "/select,${file.absolutePath}").start()
        "mac" in os -> ProcessBuilder("open", "-R", file.absolutePath).start()
        else -> ProcessBuilder("xdg-open", (file.parentFile ?: file).absolutePath).start()
    }
    true
} catch (e: Exception) {
    false
}

/** Показывает файл в проводнике (Windows: с выделением файла, macOS: Finder, Linux: папка в файловом менеджере). */
fun revealInFolder(file: File) {
    try {
        val os = System.getProperty("os.name").lowercase()
        when {
            os.contains("win") -> ProcessBuilder("explorer.exe", "/select,", file.absolutePath).start()
            os.contains("mac") -> ProcessBuilder("open", "-R", file.absolutePath).start()
            else -> java.awt.Desktop.getDesktop().open(file.parentFile ?: file)
        }
    } catch (e: Exception) {
        AppLog.error("Failed to reveal file in folder", e)
    }
}
