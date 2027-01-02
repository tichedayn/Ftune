package dev.ftune.player

import java.io.File

/**
 * Замена androidx.media3: тот же набор методов, который использует остальной код
 * (QueueManager, MiniPlayer, FullPlayer, Screen), поэтому UI остаётся без изменений.
 */
data class MediaItem(
    val mediaId: String,
    val file: File,
    val title: String,
    val artist: String?
)

interface Player {
    interface Listener {
        fun onIsPlayingChanged(isPlaying: Boolean) {}
        fun onMediaItemTransition(item: MediaItem?, reason: Int) {}
    }

    companion object {
        const val REPEAT_MODE_OFF = 0
        const val REPEAT_MODE_ONE = 1
        const val REPEAT_MODE_ALL = 2
    }

    val isPlaying: Boolean
    val currentPosition: Long
    /** Длительность в мс; отрицательное или 0 — пока неизвестна. */
    val duration: Long
    /** Уровень звука 0..1 прямо сейчас (для визуализации). */
    val level: Float get() = 0f
    val voice: Float get() = 0f
    val mediaItemCount: Int
    val currentMediaItemIndex: Int
    val currentMediaItem: MediaItem?
    var repeatMode: Int
    var shuffleModeEnabled: Boolean

    fun getMediaItemAt(index: Int): MediaItem

    /** Какой трек включится кнопкой «Вперёд», если известно заранее; ничего в очереди не меняет. */
    fun peekNextMediaItem(): MediaItem? = null

    fun setMediaItems(items: List<MediaItem>, startIndex: Int, startPositionMs: Long)
    fun addMediaItem(index: Int, item: MediaItem)
    fun addMediaItems(items: List<MediaItem>)
    fun addMediaItems(index: Int, items: List<MediaItem>)
    fun removeMediaItem(index: Int)
    fun removeMediaItems(fromIndex: Int, toIndex: Int)

    /** Громкость 0..100. */
    var volume: Int
    fun togglePlayPause()

    fun prepare()
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun seekTo(mediaItemIndex: Int, positionMs: Long)
    fun seekToNextMediaItem()
    fun seekToPreviousMediaItem()

    /** Загрузить очередь и встать на трек [index] на позиции [positionMs] — на паузе, без запуска звука. */
    fun restore(items: List<MediaItem>, index: Int, positionMs: Long) {}

    /** Сыграть этот трек (уже лежит в очереди) сразу после текущего, даже при случайном порядке. */
    fun markUpNext(mediaId: String) {}

    /** Закрыть файлы, если плеер держит их открытыми (иначе на Windows их не удалить). */
    fun releaseFiles(files: Collection<File>) {}

    /** Новые название, обложка или путь у трека в очереди; воспроизведение не трогает. */
    fun replaceItem(oldId: String, item: MediaItem) {}

    fun addListener(listener: Listener)
    fun removeListener(listener: Listener)
    fun release()
}
