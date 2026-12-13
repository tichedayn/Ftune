package dev.ftune.player


const val REPEAT_OFF = 0
const val REPEAT_ALL = 1
const val REPEAT_ONE = 2

/**
 * Управляет очередью плеера на стороне приложения.
 *
 * Случайный порядок: при включённом shuffle очередь строится как один «блок» без повторов
 * (выбранный трек первым, остальные в случайном порядке). Когда блок доиграл, при повторе
 * «весь список» он начинается заново в том же порядке, без пауз. Встроенный shuffle ExoPlayer
 * не используется (shuffleModeEnabled всегда false), порядок задаём сами.
 */
class QueueManager(private val player: Player) {
    /** Исходный (не перемешанный) порядок очереди. */
    private var original: List<MediaItem> = emptyList()
    var shuffle: Boolean = false

    fun applyRepeat(mode: Int) {
        player.repeatMode = when (mode) {
            REPEAT_ALL -> Player.REPEAT_MODE_ALL
            REPEAT_ONE -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    private fun currentItems(): List<MediaItem> =
        (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }

    /** Если очередь в плеере изменилась без нас (например, пересоздали Activity), берём её как исходную. */
    private fun syncOriginal() {
        val now = currentItems()
        if (original.map { it.mediaId }.toSet() != now.map { it.mediaId }.toSet()) original = now
    }

    fun play(items: List<MediaItem>, start: Int) {
        if (items.isEmpty()) return
        val s = start.coerceIn(0, items.lastIndex)
        original = items
        // Порядок очереди не трогаем: случайный выбор следующего трека делает сам плеер.
        player.shuffleModeEnabled = shuffle
        player.setMediaItems(items, s, 0L)
        player.prepare()
        player.play()
    }

    /** Вернуть очередь и позицию после перезапуска приложения: трек готов, но стоит на паузе. */
    fun restore(items: List<MediaItem>, start: Int, positionMs: Long) {
        if (items.isEmpty()) return
        original = items
        player.shuffleModeEnabled = shuffle
        player.restore(items, start.coerceIn(0, items.lastIndex), positionMs)
    }

    /** Включить/выключить случайный порядок, не прерывая текущий трек. */
    fun applyShuffle(on: Boolean) {
        shuffle = on
        player.shuffleModeEnabled = on
    }

    /** «Играть следующим»: вставляет трек сразу после текущего. */
    fun playNext(item: MediaItem) {
        if (player.mediaItemCount == 0) {
            play(listOf(item), 0)
            return
        }
        syncOriginal()
        val curId = player.currentMediaItem?.mediaId
        if (curId == item.mediaId) return
        for (i in player.mediaItemCount - 1 downTo 0) {
            if (player.getMediaItemAt(i).mediaId == item.mediaId) player.removeMediaItem(i)
        }
        player.addMediaItem(player.currentMediaItemIndex + 1, item)
        player.markUpNext(item.mediaId)
        val rest = original.filter { it.mediaId != item.mediaId }
        val p = rest.indexOfFirst { it.mediaId == curId }
        original = if (p < 0) rest + item else rest.subList(0, p + 1) + item + rest.subList(p + 1, rest.size)
    }

    /** Убирает трек из очереди (при удалении файла). */
    fun remove(id: String) {
        for (i in player.mediaItemCount - 1 downTo 0) {
            if (player.getMediaItemAt(i).mediaId == id) player.removeMediaItem(i)
        }
        original = original.filter { it.mediaId != id }
    }
}
