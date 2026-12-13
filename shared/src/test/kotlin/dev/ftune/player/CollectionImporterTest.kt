package dev.ftune.player

import org.junit.Assert.assertEquals
import org.junit.Test

class CollectionImporterTest {
    @Test
    fun csvWithHeaderKeepsTitleAndArtist() {
        val found = CollectionImporter.importText("title,artist,url\n\"One, two\",Band,https://example.com/a\n", "list.csv")
        assertEquals("One, two", found.single().title)
        assertEquals("Band", found.single().artist)
    }

    @Test
    fun m3uTakesTitleFromExtinf() {
        val found = CollectionImporter.importText("#EXTM3U\n#EXTINF:10,Song\nhttps://example.com/a\n", "list.m3u")
        assertEquals("Song", found.single().title)
        assertEquals("https://example.com/a", found.single().url)
    }

    @Test(expected = IllegalArgumentException::class)
    fun emptyFileIsRejected() {
        CollectionImporter.importText("   ")
    }
}
