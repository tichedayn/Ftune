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
    init {
        player.addListener(object : Player.Listener {
            // доигравшие до своей очереди треки из списка очереди уходят
            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                item?.let { UserQueue.remove(it.mediaId) }
            }
        })
    }

    /** Исходный (не перемешанный) порядок очереди. */
    private var original: List<MediaItem> = emptyList()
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
        original = original + list.filter { new -> original.none { it.mediaId == new.mediaId } }
        list.asReversed().forEach { player.markUpNext(it.mediaId) }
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
        original = list
        player.shuffleModeEnabled = false
        player.setMediaItems(list, 0, 0L)
        player.prepare()
        player.play()
        if (shuffle) {
            player.shuffleModeEnabled = true
            list.drop(1).asReversed().forEach { player.markUpNext(it.mediaId) }
        }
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
        val now = currentItems()
        if (original.map { it.mediaId }.toSet() != now.map { it.mediaId }.toSet()) original = now
    }

    fun play(items: List<MediaItem>, start: Int) {
        if (items.isEmpty()) return
        val s = start.coerceIn(0, items.lastIndex)
        val keep = queuedItems().filter { it.mediaId != items[s].mediaId }
        original = items
        // Порядок очереди не трогаем: случайный выбор следующего трека делает сам плеер.
        player.shuffleModeEnabled = shuffle
        player.setMediaItems(items, s, 0L)
        arrange(keep)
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

    /** Трек отредактировали: подменяет его в очереди без перезапуска. */
    fun replace(oldId: String, item: MediaItem) {
        original = original.map { if (it.mediaId == oldId) item else it }
        UserQueue.ids = UserQueue.ids.map { if (it == oldId) item.mediaId else it }
        player.replaceItem(oldId, item)
    }

    /** Убирает трек из очереди (при удалении файла). */
    fun remove(id: String) {
        UserQueue.remove(id)
        for (i in player.mediaItemCount - 1 downTo 0) {
            if (player.getMediaItemAt(i).mediaId == id) player.removeMediaItem(i)
        }
        original = original.filter { it.mediaId != id }
    }
}
