package dev.ftune.player

import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsMatchTest {
    @Test fun albumAndVersionChangeScore() {
        assertTrue(lyricsScore(1.0, true, 0, true, false) > lyricsScore(1.0, true, 0, false, false))
        assertTrue(versionClash(TrackMeta("Song", "A"), "Song (Remix)"))
        assertTrue(lyricsScore(1.0, true, 0, null, true) < GOOD_MATCH + 1)
    }
}
