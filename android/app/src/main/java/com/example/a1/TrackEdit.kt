package com.example.a1

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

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
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(src.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        throw IllegalArgumentException("Не удалось прочитать изображение (нужен JPG, PNG, WebP или BMP)")
    }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1000) sample *= 2
    val img = BitmapFactory.decodeFile(
        src.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample }
    ) ?: throw IllegalArgumentException("Не удалось прочитать изображение (нужен JPG, PNG, WebP или BMP)")
    val scale = minOf(1f, 1000f / maxOf(img.width, img.height))
    val w = maxOf(1, (img.width * scale).toInt())
    val h = maxOf(1, (img.height * scale).toInt())
    // белая подложка: у PNG/WebP может быть прозрачность, а JPEG её не хранит
    val flat = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(flat)
    canvas.drawColor(Color.WHITE)
    canvas.drawBitmap(
        if (scale < 1f) Bitmap.createScaledBitmap(img, w, h, true) else img,
        0f, 0f, null
    )
    val tmp = File(dst.path + ".tmp")
    tmp.outputStream().use { out ->
        if (!flat.compress(Bitmap.CompressFormat.JPEG, 90, out)) {
            throw IllegalStateException("Не удалось сохранить обложку")
        }
    }
    if (dst.exists()) dst.delete()
    if (!tmp.renameTo(dst)) throw IllegalStateException("Не удалось сохранить обложку")
}

/** Копирует выбранную картинку (content://) во временный файл, чтобы её можно было прочитать как File. */
fun copyUriToCache(ctx: Context, uri: Uri): File? {
    return try {
        val out = File(ctx.cacheDir, "cover_pick_${System.currentTimeMillis()}.img")
        val input = ctx.contentResolver.openInputStream(uri) ?: return null
        input.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
        out
    } catch (e: Exception) {
        null
    }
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
            if (!t.file.renameTo(target)) return "Не удалось переименовать файл"
            File(dir, "$oldBase.jpg").takeIf { it.exists() }?.renameTo(File(dir, "$newBase.jpg"))
            File(dir, "$oldBase.txt").takeIf { it.exists() }?.renameTo(File(dir, "$newBase.txt"))
            store.renameTrack(oldBase, newBase)
            base = newBase
        }
        val txt = File(dir, "$base.txt")
        val artist = rawArtist.trim()
        if (artist.isEmpty()) txt.delete() else txt.writeText(artist, Charsets.UTF_8)
        when (cover) {
            CoverEdit.Keep -> {}
            CoverEdit.Remove -> File(dir, "$base.jpg").delete()
            is CoverEdit.Set -> {
                saveCoverAsJpeg(cover.file, File(dir, "$base.jpg"))
                try { cover.file.delete() } catch (_: Exception) {}
            }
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
    /** Трек сейчас играет: переименование отключено, чтобы не сбить очередь. */
    isCurrent: Boolean,
    onDismiss: () -> Unit,
    onSave: (title: String, artist: String, cover: CoverEdit) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember(track.file.absolutePath) { mutableStateOf(track.title) }
    var artist by remember(track.file.absolutePath) { mutableStateOf(track.artist) }
    var cover by remember(track.file.absolutePath) { mutableStateOf<CoverEdit>(CoverEdit.Keep) }

    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val f = withContext(Dispatchers.IO) { copyUriToCache(ctx, uri) }
                if (f != null) cover = CoverEdit.Set(f)
            }
        }
    }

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
                        OutlinedButton(onClick = { pickCover.launch("image/*") }) { Text("Выбрать обложку…") }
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
                    modifier = Modifier.fillMaxWidth()
                )
                if (isCurrent) {
                    Text(
                        "Название нельзя менять, пока трек играет. Исполнителя и обложку можно.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedTextField(
                    value = artist,
                    onValueChange = { artist = it },
                    label = { Text("Исполнитель") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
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
