package dev.ftune.player
import org.junit.Assert.*
import org.junit.Test
class TrackNamesTest {
    @Test fun youtube() {
        assertEquals(ParsedName("Звезда", "Кино"), cleanTrackName("Кино - Звезда (Official Video)", "Kino VEVO"))
        assertEquals(ParsedName("Song", "Artist"), cleanTrackName("Artist – Song [Official Audio] | Lyrics", null))
        assertEquals(ParsedName("Song (Remix)", "A"), cleanTrackName("A - Song (Remix) (Official Video)", null))
        assertEquals(ParsedName("Song (Live)", "A"), cleanTrackName("A - Song (Live) [HD]", null))
        assertEquals(ParsedName("ярче звезд", "полматери"), cleanTrackName("ярче звезд", "полматери - Topic"))
        assertEquals(ParsedName("Song", "A"), cleanTrackName("A - Song - Official Video #shorts", null))
        assertEquals(ParsedName("Song", ""), cleanTrackName("Song (Official Music Video)", null))
        assertEquals(ParsedName("Hello", "Adele"), cleanTrackName("Adele - Hello (Official Music Video)", "AdeleVEVO"))
    }
    @Test fun playlistsDontLoseTitles() {
        assertEquals("Part - 1", cleanTrackName("Part - 1", knownArtist = "Someone").title)
        assertEquals("Title", cleanTrackName("Band - Title", knownArtist = "Band").title)
        assertEquals("Title", cleanTrackName("Title (Lyrics)", knownArtist = "Band").title)
    }
    @Test fun topicAndSwapped() {
        assertEquals(ParsedName("Song - Part 2", "A"), cleanTrackName("Song - Part 2", "A - Topic"))
        assertEquals(ParsedName("Song", "Band"), cleanTrackName("Song - Band", "Band"))
    }

    @Test fun clipCuts() {
        val cuts = listOf(0L to 10_000L, 60_000L to 70_000L)
        assertEquals(0L, songTime(5_000, cuts))
        assertEquals(20_000L, songTime(30_000, cuts))
        assertEquals(50_000L, songTime(65_000, cuts))
        assertEquals(30_000L, clipTime(20_000, cuts))
        assertEquals(80_000L, clipTime(60_000, cuts))
    }

    @Test fun files() {
        assertEquals(ParsedName("Title", "Band"), cleanTrackName("01. Band - Title", fromFile = true))
        assertEquals(ParsedName("Some Song", ""), cleanImportName("x", "Some_Song", null))
        assertEquals("Some Song", cleanTrackName("Some_Song_[site.com]", fromFile = true).title)
        assertEquals("21 Guns", cleanTrackName("21 Guns", fromFile = true).title)
        assertEquals(ParsedName("Song", "Band"), cleanImportName("Track 01", "Track 01", "Band").let { ParsedName("Song", it.artist) })
        assertEquals("Real", cleanImportName("file", "Real", "Band").title)
        assertEquals("Band - Name".let { "Name" }, cleanImportName("Band - Name", null, "Band").title)
    }
    @Test fun lyrics() {
        val v = lyricsQueryVariants("Artist1, Artist2", "Artist1 - Song (feat. X) [Official Video]")
        assertEquals("Artist1, Artist2" to "Artist1 - Song (feat. X) [Official Video]", v[0])
        assertTrue(v.any { it.second == "Song" && it.first == "Artist1" })
        assertTrue(v.size in 2..5)
        assertEquals(1, lyricsQueryVariants("A", "B").count { it == "A" to "B" })
    }

    @Test fun freeBase() {
        val d = java.nio.file.Files.createTempDirectory("fb").toFile()
        val ext = listOf("m4a")
        assertEquals("Song", freeTrackBase(d, "Song", "A - Song", "u1", ext))
        java.io.File(d, "Song.m4a").writeText("x")
        java.io.File(d, "Song.info").writeText("""{"url":"u1"}""")
        assertEquals("Song", freeTrackBase(d, "Song", "A - Song", "u1", ext)) // тот же ролик
        assertEquals("A - Song", freeTrackBase(d, "Song", "A - Song", "u2", ext))
        java.io.File(d, "A - Song.m4a").writeText("x")
        assertEquals("Song (2)", freeTrackBase(d, "Song", "A - Song", "u2", ext))
    }
}
