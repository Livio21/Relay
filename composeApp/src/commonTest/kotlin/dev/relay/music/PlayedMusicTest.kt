package dev.relay.music

import dev.relay.music.model.AlbumChartSpec
import dev.relay.music.model.InsightsRange
import dev.relay.music.model.ListeningEvent
import dev.relay.music.model.Track
import dev.relay.music.model.epochDayOf
import dev.relay.music.model.insightsFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlayedMusicTest {
    private val tide = Track("1", "local", "", "Tide", "Harbor", "Low")
    private val music = PlayedMusic(listOf(tide), albumGroups(listOf(tide)), artistGroups(listOf(tide)))
    private val here = ListeningEvent("local", "1", 1_000, title = "Tide", artist = "Harbor", album = "Low")
    private val imported = ListeningEvent("lastfm", "x", 2_000, title = " tide", artist = "HARBOR", album = "low")

    @Test
    fun aPlayImportedByNameCountsForTheSameSong() {
        assertEquals(tide, music.song(imported))
        assertEquals(tide.albumKey(), music.album(imported)?.key)
        assertEquals("Harbor", music.artist(imported)?.name)
        val insights = insightsFor(listOf(here, imported), InsightsRange.ALL, 10_000, songOf = music::songId, albumOf = music::albumId)
        assertEquals(2, insights.topTracks.single().plays)
        assertEquals(2, insights.topAlbums.single().plays)
    }

    @Test
    fun aSongThatIsGoneKeepsItsNames() {
        val gone = ListeningEvent("local", "9", 3_000, title = "Gone", artist = "Nobody", album = "Lost")
        assertNull(music.song(gone))
        assertNull(music.album(gone))
        assertEquals("lost", music.albumId(gone))
        assertNull(music.albumId(gone.copy(album = " ")))
    }

    @Test
    fun aCollageNeverHasEmptySquares() {
        assertEquals(CollageSize(3, 3), CollageSize(3, 3).filledBy(20))
        assertEquals(CollageSize(1, 1), CollageSize(3, 3).filledBy(0))
        for (x in COLLAGE_SIDES) for (y in COLLAGE_SIDES) for (albums in 1..100) {
            val size = CollageSize(x, y).filledBy(albums)
            check(size.squares <= albums && size.across in 1..x && size.down in 1..y) { "$x by $y with $albums gave $size" }
        }
    }

    @Test
    fun savedChartsOpenAsSquares() {
        fun size(limit: Int) = AlbumChartSpec(id = "a", range = InsightsRange.ALL, limit = limit, createdAtEpochMs = 1).collageSize()
        assertEquals(listOf(2, 3, 4), listOf(4, 9, 16).map { size(it).across })
        assertEquals(listOf(2, 3, 4), listOf(4, 9, 16).map { size(it).down })
    }

    @Test
    fun numbersReadWell() {
        assertEquals("14,892", grouped(14_892))
        assertEquals("999", grouped(999))
        assertEquals("5 min", roughTime(5 * 60_000))
        assertEquals("1 h 30 min", roughTime(90 * 60_000))
        assertEquals("1,000 h", roughTime(1_000 * 3_600_000L))
        // January looks back on the year that just ended.
        assertEquals(2026, summaryYear(epochDayOf(2027, 1, 31)))
        assertEquals(2027, summaryYear(epochDayOf(2027, 2, 1)))
    }
}
