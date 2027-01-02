package dev.ftune.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import java.io.File
import kotlinx.coroutines.delay

/** Окна выбора файла .lrc. */
internal class LrcFiles(val open: () -> Unit, val save: (String, String) -> Unit)

@Composable
internal fun rememberLrcFiles(onImport: (String) -> Unit): LrcFiles {
    val import = androidx.compose.runtime.rememberUpdatedState(onImport)
    return remember {
        LrcFiles({
            pickOpenFile(tr("Загрузить"))?.let { file ->
                runCatching { file.readText() }.onFailure { AppLog.error("Lyrics.import", it) }.getOrNull()?.let(import.value)
            }
        }) { name, text ->
            pickSaveFile(tr("Сохранить"), name)?.let { file ->
                runCatching { file.withExtension("lrc").writeText(text) }.onFailure { AppLog.error("Lyrics.export", it) }
            }
        }
    }
}

/** Настройки поиска и автоматической синхронизации текста. */
internal object LyricsOptions {
    private val prefs = java.util.prefs.Preferences.userRoot().node("dev/ftune/player/lyrics")
    fun preferWordSynced() = prefs.getBoolean("prefer_word_synced", true)
    fun setPreferWordSynced(value: Boolean) = prefs.putBoolean("prefer_word_synced", value)
    fun autoSync() = prefs.getBoolean("auto_sync", false)
    fun setAutoSync(value: Boolean) = prefs.putBoolean("auto_sync", value)
}

@Composable
internal fun lyricsPreferWordSynced() = LyricsOptions.preferWordSynced()

@Composable
internal fun lyricsAutoSync() = LyricsOptions.autoSync()

@Composable
internal fun lyricsDir() = File(System.getProperty("user.home"), ".ftune/lyrics4")

@Composable
internal fun LyricsView(
    title: String?,
    artist: String?,
    duration: () -> Long,
    position: () -> Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier,
    track: File? = null,
    tools: Boolean = false,
    onTools: (Boolean) -> Unit = {},
    beat: () -> Float = { 0f },
    background: Boolean = false
) {
    val vocals = remember(track) { vocalsOf(track) }
    LyricsPanel(title, artist, duration, position, onSeek, vocals, modifier, track, tools, onTools, beat, background)
}

/** Уровень голоса плеера → вступления вокала; сам расчёт сдвига в [VocalAligner]. */
internal class VoiceSync : VocalShift {
    private val follower = VoiceFollower()
    private val aligner = VocalAligner()
    fun listen(level: Float, position: Long) = aligner.listen(follower.update(level, System.nanoTime()), position)
    override fun shift(lines: List<Pair<Long, String>>) = aligner.shift(lines)
}

/** Услышанное переживает закрытие плеера: начало трека второй раз не поймать. */
private val vocals = java.util.concurrent.ConcurrentHashMap<String, VoiceSync>()
private fun vocalsOf(track: File?) = vocals.getOrPut(track?.path.orEmpty()) { VoiceSync() }

/** Ищет и кеширует текст сразу после включения трека, не дожидаясь открытия экрана текста. */
@Composable
internal fun PrefetchLyrics(player: Player, title: String, artist: String, file: File) {
    androidx.compose.runtime.key(file.path) {
        val id = remember { player.currentMediaItem?.mediaId }
        LyricsView(title, artist, { if (player.currentMediaItem?.mediaId == id) player.duration else 0L }, { 0L }, {}, Modifier, file, background = true)
    }
}

/** Слушает вокал с самого начала трека, даже если плеер и текст ещё не открыты. */
@Composable
internal fun ListenVocals(player: Player, track: File?, isPlaying: Boolean) {
    val autoSync = LyricsOptions.autoSync()
    LaunchedEffect(track, isPlaying, autoSync) {
        if (track == null || !isPlaying || !autoSync) return@LaunchedEffect
        if (videoId(sourceInfo(track)?.optString("url").orEmpty()).isEmpty()) return@LaunchedEffect
        val heard = vocalsOf(track)
        while (true) {
            heard.listen(player.voice, player.currentPosition)
            delay(20)
        }
    }
}
