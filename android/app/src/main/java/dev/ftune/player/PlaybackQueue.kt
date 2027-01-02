package dev.ftune.player

import androidx.media3.common.MediaItem
import androidx.media3.common.Player

const val REPEAT_OFF = 0
const val REPEAT_ALL = 1
const val REPEAT_ONE = 2

/**
 * Общее состояние между приложением и сервисом воспроизведения (они в одном процессе):
 * исходный порядок очереди и сигналы «режимы изменились». Через это кнопки «перемешать» и
 * «повтор» в уведомлении и в приложении работают с одним и тем же порядком и обновляют друг друга.
 */
object PlaybackHub {
    @Volatile var originalIds: List<String> = emptyList()
    val modeTick = kotlinx.coroutines.flow.MutableStateFlow(0)
    @Volatile var modesListener: (() -> Unit)? = null

    fun modesChanged() {
        modeTick.value = modeTick.value + 1
        modesListener?.invoke()
    }
}

/**
 * Управляет очередью плеера на стороне приложения.
 *
 * Случайный порядок: при включённом shuffle очередь строится как один «блок» без повторов
 * (выбранный трек первым, остальные в случайном порядке). Когда блок доиграл, при повторе
 * «весь список» он начинается заново в том же порядке, без пауз. Встроенный shuffle ExoPlayer
 * не используется (shuffleModeEnabled всегда false), порядок задаём сами.
 *
 * Исходный порядок хранится как список id в [PlaybackHub]; сами MediaItem берутся из плеера, поэтому
 * тот же код работает и в сервисе (кнопки уведомления), где приложения может не быть.
 */
class QueueManager(private val player: Player) {
    /** Исходный (не перемешанный) порядок очереди. */
    private var original: List<String>
        get() = PlaybackHub.originalIds
        set(value) { PlaybackHub.originalIds = value }
    var shuffle: Boolean = false

    /** «В очередь»: после текущего и уже добавленных. */
    fun addToQueue(list: List<MediaItem>) {
        if (list.isEmpty()) return
        if (player.mediaItemCount == 0) {
            play(list, 0)
            arrange(list.drop(1))
            return
        }
        val added = list.filter { it.mediaId != player.currentMediaItem?.mediaId }.distinctBy { it.mediaId }
        val ids = added.map { it.mediaId }.toSet()
        UserQueue.next = UserQueue.next - ids
        arrange(queuedItems().filter { it.mediaId !in ids } + added)
    }

    private fun queuedItems(): List<MediaItem> {
        val byId = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }.associateBy { it.mediaId }
        return UserQueue.ids.mapNotNull { byId[it] }
    }

    /** Ставит треки очереди сразу после текущего, в заданном порядке. */
    private fun arrange(items: List<MediaItem>) {
        val cur = player.currentMediaItem?.mediaId
        val list = items.filter { it.mediaId != cur }
        val ids = list.map { it.mediaId }
        UserQueue.ids = ids
        if (list.isEmpty()) return
        for (i in player.mediaItemCount - 1 downTo 0) {
            if (player.getMediaItemAt(i).mediaId in ids) player.removeMediaItem(i)
        }
        player.addMediaItems(player.currentMediaItemIndex + 1, list)
        original = original + ids.filter { it !in original }
    }

    fun moveQueued(from: Int, to: Int) {
        val list = queuedItems().toMutableList()
        if (from !in list.indices || to !in list.indices) return
        list.add(to, list.removeAt(from))
        arrange(list)
    }

    fun removeQueued(id: String) {
        if (id != player.currentMediaItem?.mediaId) remove(id) else UserQueue.remove(id)
    }

    /** Играть только очередь: по порядку или вперемешку. */
    fun playQueue(shuffled: Boolean) {
        val list = queuedItems().let { if (shuffled) it.shuffled() else it }
        if (list.isEmpty()) return
        original = list.map { it.mediaId }
        player.shuffleModeEnabled = false
        player.setMediaItems(list, 0, 0L)
        player.prepare()
        player.play()
        UserQueue.ids = list.drop(1).map { it.mediaId }
    }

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
        val now = currentItems().map { it.mediaId }
        if (original.toSet() != now.toSet()) original = now
    }

    fun play(items: List<MediaItem>, start: Int) {
        if (items.isEmpty()) return
        val s = start.coerceIn(0, items.lastIndex)
        val keep = queuedItems().filter { it.mediaId != items[s].mediaId }
        original = items.map { it.mediaId }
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
        arrange(keep)
        player.prepare()
        player.play()
    }

    /** Запуск приложения: ставит трек на нужную секунду, но не включает звук. */
    fun restore(items: List<MediaItem>, start: Int, positionMs: Long) {
        if (items.isEmpty()) return
        val s = start.coerceIn(0, items.lastIndex)
        original = items.map { it.mediaId }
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
        val all = currentItems()
        val cur = player.currentMediaItemIndex
        val curItem = all[cur]
        if (cur + 1 < count) player.removeMediaItems(cur + 1, count)
        if (cur > 0) player.removeMediaItems(0, cur)
        if (on) {
            player.addMediaItems(all.filter { it.mediaId != curItem.mediaId }.shuffled())
        } else {
            val rank = original.withIndex().associate { it.value to it.index }
            val sorted = all.sortedBy { rank[it.mediaId] ?: Int.MAX_VALUE }
            val pos = sorted.indexOfFirst { it.mediaId == curItem.mediaId }
            if (pos < 0) {
                player.addMediaItems(sorted.filter { it.mediaId != curItem.mediaId })
            } else {
                if (pos > 0) player.addMediaItems(0, sorted.subList(0, pos))
                if (pos + 1 < sorted.size) player.addMediaItems(sorted.subList(pos + 1, sorted.size))
            }
        }
        arrange(queuedItems())
    }

    /** «Играть следующим»: впереди очереди, после ранее выбранных так же. */
    fun playNext(item: MediaItem) {
        if (player.mediaItemCount == 0) {
            play(listOf(item), 0)
            return
        }
        syncOriginal()
        if (player.currentMediaItem?.mediaId == item.mediaId) return
        val (first, rest) = queuedItems().filter { it.mediaId != item.mediaId }.partition { it.mediaId in UserQueue.next }
        UserQueue.next = first.mapTo(HashSet()) { it.mediaId } + item.mediaId
        arrange(first + item + rest)
    }

    /** Трек отредактировали: подменяет его в очереди, текущий продолжает с того же места. */
    fun replace(oldId: String, item: MediaItem) {
        if (item.mediaId != oldId) {
            original = original.map { if (it == oldId) item.mediaId else it }
            UserQueue.ids = UserQueue.ids.map { if (it == oldId) item.mediaId else it }
        }
        val i = (0 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).mediaId == oldId } ?: return
        if (i != player.currentMediaItemIndex || item.mediaId == oldId) {
            player.replaceMediaItem(i, item)
        } else {
            val position = player.currentPosition
            player.addMediaItem(i + 1, item)
            player.seekTo(i + 1, position)
            player.removeMediaItem(i)
        }
    }

    /** Убирает трек из очереди (при удалении файла). */
    fun remove(id: String) {
        UserQueue.remove(id)
        for (i in player.mediaItemCount - 1 downTo 0) {
            if (player.getMediaItemAt(i).mediaId == id) player.removeMediaItem(i)
        }
        original = original.filter { it != id }
    }
}
