package dev.ftune.player

import org.junit.Assert.assertEquals
import org.junit.Test

class YouTubeMusicDirectTest {
    @Test
    fun readsRowsFromAnyContainerAndTakesIdFromTitleLink() {
        val json = """
            {"contents":{"otherShelfRenderer":{"contents":[{"musicResponsiveListItemRenderer":{"flexColumns":[
              {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[
                {"text":"Track","navigationEndpoint":{"watchEndpoint":{"videoId":"abc"}}}]}}},
              {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[
                {"text":"Artist"},{"text":" • "},{"text":"Album"},{"text":" • "},{"text":"3:21"}]}}}
            ]}}]}}}
        """
        val found = parseMusicSearch(json).items.single()
        assertEquals("Track", found.title)
        assertEquals("Artist", found.artist)
        assertEquals("https://music.youtube.com/watch?v=abc", found.url)
        assertEquals(201L, found.durationSec)
    }

    @Test
    fun skipsRowsWithoutVideoId() {
        assertEquals(0, parseMusicSearch("""{"a":[{"musicResponsiveListItemRenderer":{}}]}""").items.size)
    }
}
