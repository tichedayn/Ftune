package dev.ftune.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

private class FakePlayer : Player {
    val items = mutableListOf<MediaItem>()
    override var currentMediaItemIndex = 0
    override var isPlaying = false
    override val currentPosition = 0L
    override val duration = 0L
    override val mediaItemCount get() = items.size
    override val currentMediaItem get() = items.getOrNull(currentMediaItemIndex)
    override var repeatMode = Player.REPEAT_MODE_OFF
    override var shuffleModeEnabled = false
    override var volume = 100
    override fun getMediaItemAt(index: Int) = items[index]
    override fun setMediaItems(items: List<MediaItem>, startIndex: Int, startPositionMs: Long) {
        this.items.clear()
        this.items.addAll(items)
        currentMediaItemIndex = startIndex
    }
    override fun addMediaItem(index: Int, item: MediaItem) { items.add(index, item) }
    override fun addMediaItems(items: List<MediaItem>) { this.items.addAll(items) }
    override fun addMediaItems(index: Int, items: List<MediaItem>) { this.items.addAll(index, items) }
    override fun removeMediaItem(index: Int) {
        items.removeAt(index)
        if (index < currentMediaItemIndex) currentMediaItemIndex--
    }
    override fun removeMediaItems(fromIndex: Int, toIndex: Int) { items.subList(fromIndex, toIndex).clear() }
    override fun togglePlayPause() { isPlaying = !isPlaying }
    override fun prepare() {}
    override fun play() { isPlaying = true }
    override fun pause() { isPlaying = false }
    override fun seekTo(positionMs: Long) {}
    override fun seekTo(mediaItemIndex: Int, positionMs: Long) { currentMediaItemIndex = mediaItemIndex }
    override fun seekToNextMediaItem() { currentMediaItemIndex++ }
    override fun seekToPreviousMediaItem() { currentMediaItemIndex-- }
    override fun addListener(listener: Player.Listener) {}
    override fun removeListener(listener: Player.Listener) {}
    override fun release() {}
}

class QueueManagerTest {
    private val player = FakePlayer()
    private val queue = QueueManager(player)
    private fun item(id: String) = MediaItem(id, File(id), id, null)
    private fun ids() = player.items.map { it.mediaId }

    @Test
    fun playNextMovesTrackAfterCurrent() {
        queue.play(listOf(item("a"), item("b"), item("c")), 0)
        queue.playNext(item("c"))
        assertEquals(listOf("a", "c", "b"), ids())
    }

    @Test
    fun removeDropsTrackFromQueue() {
        queue.play(listOf(item("a"), item("b")), 0)
        queue.remove("b")
        assertEquals(listOf("a"), ids())
    }

    @Test
    fun startIndexIsClamped() {
        queue.play(listOf(item("a"), item("b")), 9)
        assertEquals(1, player.currentMediaItemIndex)
    }
}
