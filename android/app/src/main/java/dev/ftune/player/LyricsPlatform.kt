package dev.ftune.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import java.io.File
import kotlinx.coroutines.delay

/** Окна выбора файла .lrc. */
internal class LrcFiles(val open: () -> Unit, val save: (String, String) -> Unit)

@Composable
internal fun rememberLrcFiles(onImport: (String) -> Unit): LrcFiles {
    val context = androidx.compose.ui.platform.LocalContext.current
    var pending by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    val create = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(pending.toByteArray()) } }
            .onFailure { AppLog.error("Lyrics.export", it) }
    }
    val open = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) runCatching { context.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() } }
            .onFailure { AppLog.error("Lyrics.import", it) }.getOrNull()?.let(onImport)
    }
    // у .lrc нет общепринятого типа, поэтому показываем все файлы
    return LrcFiles({ open.launch(arrayOf("*/*")) }) { name, text ->
        pending = text
        create.launch(name)
    }
}

/** Настройки поиска и автоматической синхронизации текста. */
internal object LyricsOptions {
    private const val FILE = "lyrics_options"
    fun preferWordSynced(context: android.content.Context) =
        context.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE).getBoolean("prefer_word_synced", true)
    fun setPreferWordSynced(context: android.content.Context, value: Boolean) {
        context.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE).edit().putBoolean("prefer_word_synced", value).apply()
    }
    fun autoSync(context: android.content.Context) =
        context.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE).getBoolean("auto_sync", false)
    fun setAutoSync(context: android.content.Context, value: Boolean) {
        context.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE).edit().putBoolean("auto_sync", value).apply()
    }
}

@Composable
internal fun lyricsPreferWordSynced() = LyricsOptions.preferWordSynced(androidx.compose.ui.platform.LocalContext.current)

@Composable
internal fun lyricsAutoSync() = LyricsOptions.autoSync(androidx.compose.ui.platform.LocalContext.current)

@Composable
internal fun lyricsDir() = File(androidx.compose.ui.platform.LocalContext.current.filesDir, "lyrics4")

@Composable
internal fun LyricsView(
    title: String?,
    artist: String?,
    duration: () -> Long,
    position: () -> Long,
    onSeek: (Long) -> Unit,
    vocals: VocalAligner,
    modifier: Modifier,
    track: File? = null,
    tools: Boolean = false,
    onTools: (Boolean) -> Unit = {},
    beat: () -> Float = { 0f },
    background: Boolean = false
) {
    LyricsPanel(title, artist, duration, position, onSeek, vocals, modifier, track, tools, onTools, beat, background)
}

/** Вступления вокала по заранее посчитанным уровням всего трека; расчёт сдвига в [VocalAligner]. */
internal fun scanVocals(level: (Long) -> Float): VocalAligner {
    val follower = VoiceFollower()
    val aligner = VocalAligner()
    for (t in 0L..600_000L step 20) aligner.listen(follower.update(level(t), (t + 1) * 1_000_000), t)
    return aligner
}

/** Ищет и кеширует текст сразу после включения трека, не дожидаясь открытия экрана текста. */
@Composable
internal fun PrefetchLyrics(player: androidx.media3.common.Player, title: String, artist: String, file: File) {
    androidx.compose.runtime.key(file.path) {
        val id = remember { player.currentMediaItem?.mediaId }
        LyricsView(title, artist, { if (player.currentMediaItem?.mediaId == id) player.duration else 0L }, { 0L }, {}, remember { VocalAligner() }, Modifier, file, background = true)
    }
}
