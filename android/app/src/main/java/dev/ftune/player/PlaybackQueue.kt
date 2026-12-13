package dev.ftune.player

import androidx.media3.common.MediaItem
import androidx.media3.common.Player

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
        val ordered: List<MediaItem>
        val index: Int
        if (shuffle && items.size > 1) {
            ordered = listOf(items[s]) + items.filterIndexed { i, _ -> i != s }.shuffled()
            index = 0
        } else {
            ordered = items
            index = s
        }
        player.shuffleModeEnabled = false
        player.setMediaItems(ordered, index, 0L)
        player.prepare()
        player.play()
    }

    /** Запуск приложения: ставит трек на нужную секунду, но не включает звук. */
    fun restore(items: List<MediaItem>, start: Int, positionMs: Long) {
        if (items.isEmpty()) return
        val s = start.coerceIn(0, items.lastIndex)
        original = items
        player.shuffleModeEnabled = false
        player.setMediaItems(items, s, positionMs.coerceAtLeast(0L))
        player.prepare()
        player.pause()
    }

    /** Включить/выключить случайный порядок, не прерывая текущий трек. */
    fun applyShuffle(on: Boolean) {
        shuffle = on
        player.shuffleModeEnabled = false
        val count = player.mediaItemCount
        if (count < 2) return
        syncOriginal()
        val cur = player.currentMediaItemIndex
        val curItem = player.getMediaItemAt(cur)
        if (cur + 1 < count) player.removeMediaItems(cur + 1, count)
        if (cur > 0) player.removeMediaItems(0, cur)
        val others = original.filter { it.mediaId != curItem.mediaId }
        if (on) {
            player.addMediaItems(others.shuffled())
        } else {
            val pos = original.indexOfFirst { it.mediaId == curItem.mediaId }
            if (pos < 0) {
                player.addMediaItems(others)
            } else {
                if (pos > 0) player.addMediaItems(0, original.subList(0, pos))
                if (pos + 1 < original.size) player.addMediaItems(original.subList(pos + 1, original.size))
            }
        }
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
