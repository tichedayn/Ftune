package com.example.a1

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

/** Что сделать с обложкой при сохранении. */
sealed class CoverEdit {
    object Keep : CoverEdit()
    object Remove : CoverEdit()
    class Set(val file: File) : CoverEdit()
}

private val BAD_CHARS = Regex("""[\\/:*?"<>|\u0000-\u001F]""")

fun sanitizeTrackName(raw: String): String =
    raw.replace(BAD_CHARS, "_").trim().trimEnd('.', ' ').take(100)

/** Сохраняет любую поддерживаемую картинку как JPEG (до 1000 px по большой стороне) в <название>.jpg. */
fun saveCoverAsJpeg(src: File, dst: File) {
    val img = ImageIO.read(src) ?: throw IllegalArgumentException("Не удалось прочитать изображение (нужен JPG, PNG, GIF или BMP)")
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
    if (!ImageIO.write(rgb, "jpg", tmp)) throw IllegalStateException("Не удалось сохранить обложку")
    if (dst.exists()) dst.delete()
    if (!tmp.renameTo(dst)) throw IllegalStateException("Не удалось сохранить обложку")
}

/**
 * Применяет правку: переименование файла (и обложки/автора/плейлистов/истории), исполнитель, обложка.
 * Возвращает текст ошибки или null, если всё сохранено.
 */
fun applyTrackEdit(
    dir: File,
    store: LibraryStore,
    t: Track,
    rawTitle: String,
    rawArtist: String,
    cover: CoverEdit
): String? {
    val oldBase = t.file.nameWithoutExtension
    val newBase = sanitizeTrackName(rawTitle)
    if (newBase.isBlank()) return "Название не может быть пустым"
    val ext = t.file.extension
    var base = oldBase
    try {
        if (newBase != oldBase) {
            val sameNameDifferentCase = newBase.equals(oldBase, ignoreCase = true)
            if (!sameNameDifferentCase && AUDIO_EXT.any { File(dir, "$newBase.$it").exists() }) {
                return "Трек с названием «$newBase» уже есть в библиотеке"
            }
            val target = File(dir, "$newBase.$ext")
            if (!t.file.renameTo(target)) return "Не удалось переименовать файл (его может держать плеер). Переключитесь на другой трек и повторите"
            File(dir, "$oldBase.jpg").takeIf { it.exists() }?.renameTo(File(dir, "$newBase.jpg"))
            File(dir, "$oldBase.txt").takeIf { it.exists() }?.renameTo(File(dir, "$newBase.txt"))
            // копия в «Музыке» (если она была сделана), чтобы не осталось дубликата со старым именем
            try {
                val copy = File(AppPaths.systemMusicDir, t.file.name)
                if (copy.exists()) copy.renameTo(File(AppPaths.systemMusicDir, "$newBase.$ext"))
            } catch (_: Exception) {
            }
            store.renameTrack(oldBase, newBase)
            base = newBase
        }
        val txt = File(dir, "$base.txt")
        val artist = rawArtist.trim()
        if (artist.isEmpty()) txt.delete() else txt.writeText(artist, Charsets.UTF_8)
        when (cover) {
            CoverEdit.Keep -> {}
            CoverEdit.Remove -> File(dir, "$base.jpg").delete()
            is CoverEdit.Set -> saveCoverAsJpeg(cover.file, File(dir, "$base.jpg"))
        }
    } catch (e: Exception) {
        return e.message ?: e.toString()
    }
    return null
}

/** Окно «Изменить трек»: название, исполнитель, обложка. */
@Composable
fun EditTrackDialog(
    track: Track,
    /** Трек сейчас играет: файл занят плеером, переименовать нельзя. */
    isCurrent: Boolean,
    onDismiss: () -> Unit,
    onSave: (title: String, artist: String, cover: CoverEdit) -> Unit
) {
    var title by remember(track.file.absolutePath) { mutableStateOf(track.title) }
    var artist by remember(track.file.absolutePath) { mutableStateOf(track.artist) }
    var cover by remember(track.file.absolutePath) { mutableStateOf<CoverEdit>(CoverEdit.Keep) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Изменить трек") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val shown: File? = when (val c = cover) {
                        CoverEdit.Keep -> track.cover
                        CoverEdit.Remove -> null
                        is CoverEdit.Set -> c.file
                    }
                    Cover(shown, Modifier.size(96.dp), corner = 12.dp, iconSize = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(onClick = {
                            val picked = pickOpenFile("Выберите картинку для обложки")
                            if (picked != null) cover = CoverEdit.Set(picked)
                        }) { Text("Выбрать обложку…") }
                        TextButton(
                            enabled = cover != CoverEdit.Remove && (track.cover != null || cover is CoverEdit.Set),
                            onClick = { cover = CoverEdit.Remove }
                        ) { Text("Убрать обложку") }
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Название") },
                    singleLine = true,
                    enabled = !isCurrent,
                    modifier = Modifier.trackTextFocus().fillMaxWidth()
                )
                if (isCurrent) {
                    Text(
                        "Название нельзя менять, пока трек играет: файл занят. Исполнителя и обложку можно.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedTextField(
                    value = artist,
                    onValueChange = { artist = it },
                    label = { Text("Исполнитель") },
                    singleLine = true,
                    modifier = Modifier.trackTextFocus().fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = { onSave(title, artist, cover) }
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}
