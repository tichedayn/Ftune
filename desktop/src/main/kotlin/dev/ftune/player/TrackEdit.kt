package dev.ftune.player

import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

private val BAD_CHARS = Regex("""[\\/:*?"<>|\u0000-\u001F]""")

fun sanitizeTrackName(raw: String): String =
    raw.replace(BAD_CHARS, "_").trim().trimEnd('.', ' ').take(100)

/** Сохраняет любую поддерживаемую картинку как JPEG (до 1000 px по большой стороне) в <название>.jpg. */
fun saveCoverAsJpeg(src: File, dst: File) {
    val img = ImageIO.read(src) ?: throw IllegalArgumentException(tr("Не удалось прочитать изображение (нужен JPG, PNG, GIF или BMP)"))
    val scale = minOf(1.0, 1000.0 / maxOf(img.width, img.height))
    val w = maxOf(1, (img.width * scale).toInt())
    val h = maxOf(1, (img.height * scale).toInt())
    val rgb = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
    val g = rgb.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
    g.color = Color.WHITE
    g.fillRect(0, 0, w, h)
    g.drawImage(img, 0, 0, w, h, null)
    g.dispose()
    val tmp = File(dst.path + ".tmp")
    if (!ImageIO.write(rgb, "jpg", tmp)) throw IllegalStateException(tr("Не удалось сохранить обложку"))
    if (dst.exists()) dst.delete()
    if (!tmp.renameTo(dst)) throw IllegalStateException(tr("Не удалось сохранить обложку"))
}

/**
 * Применяет правку: переименование файла (и обложки/автора/плейлистов/истории) и исполнитель.
 * Возвращает текст ошибки или null, если всё сохранено.
 */
fun applyTrackEdit(
    dir: File,
    store: LibraryStore,
    t: Track,
    rawTitle: String,
    rawArtist: String
): String? {
    val oldBase = t.file.nameWithoutExtension
    val newBase = sanitizeTrackName(rawTitle)
    if (newBase.isBlank()) return tr("Название не может быть пустым")
    val ext = t.file.extension
    var base = oldBase
    try {
        if (newBase != oldBase) {
            val sameNameDifferentCase = newBase.equals(oldBase, ignoreCase = true)
            if (!sameNameDifferentCase && AUDIO_EXT.any { File(dir, "$newBase.$it").exists() }) {
                return tr("Трек с названием «{0}» уже есть в библиотеке", newBase)
            }
            val target = File(dir, "$newBase.$ext")
            if (!t.file.renameTo(target)) return tr("Не удалось переименовать файл (его может держать плеер). Переключитесь на другой трек и повторите")
            coverFile(dir, oldBase).takeIf { it.exists() }?.renameTo(coverFile(dir, newBase))
            infoFile(dir, oldBase).takeIf { it.exists() }?.renameTo(infoFile(dir, newBase))
            // копия в «Музыке» (если она была сделана), чтобы не осталось дубликата со старым именем
            try {
                val copy = File(AppPaths.systemMusicDir, t.file.name)
                if (copy.exists()) copy.renameTo(File(AppPaths.systemMusicDir, "$newBase.$ext"))
            } catch (loggedError: Exception) { AppLog.error("Caught exception in TrackEdit.applyTrackEdit", loggedError) }
            store.renameTrack(oldBase, newBase)
            base = newBase
        }
        val artist = rawArtist.trim()
        writeArtist(dir, base, artist)
    } catch (e: Exception) {
        return e.message ?: e.toString()
    }
    return null
}

/** Окно «Изменить трек»: название и исполнитель. */
@Composable
fun EditTrackDialog(
    track: Track,
    /** Трек сейчас играет. */
    isCurrent: Boolean,
    onDismiss: () -> Unit,
    onSave: (title: String, artist: String, cover: File?) -> Unit
) {
    var title by remember(track.file.absolutePath) { mutableStateOf(track.title) }
    var cover by remember(track.file.absolutePath) { mutableStateOf<File?>(null) }
    var artist by remember(track.file.absolutePath) { mutableStateOf(track.artist) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(Icons.Rounded.Edit, tr("Изменить трек")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FtuneTextField(
                    value = title,
                    onValueChange = { title = it },
                    autoFocus = true,
                    label = { Text(tr("Название")) },
                    singleLine = true,
                    modifier = Modifier.trackTextFocus().fillMaxWidth()
                )
                FtuneTextField(
                    value = artist,
                    onValueChange = { artist = it },
                    label = { Text(tr("Исполнитель")) },
                    singleLine = true,
                    modifier = Modifier.trackTextFocus().fillMaxWidth()
                )
                TextButton(onClick = {
                    pickOpenFile(tr("Выберите картинку для обложки трека"))?.let { cover = it }
                }) {
                    Text(tr("Сменить обложку…") + if (cover != null) " ✓" else "")
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = { onSave(title, artist, cover) }
            ) { Text(tr("Сохранить")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Отмена")) } }
    )
}
