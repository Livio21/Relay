package dev.relay.music.lyrics

import dev.relay.music.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray

class LyricsApiTest {
    private val song = Track(id = "1", sourceId = "local", playbackUri = "", title = "Night Train", artist = "The Lamps", durationMs = 200_000)

    private fun answer(times: String? = null, plain: String? = null, seconds: Double? = 200.0, title: String = "Night Train", artist: String = "The Lamps") =
        LrclibSong(title, artist, seconds, plain, times)

    @Test
    fun theVersionOfTheSameLengthWins() {
        val answers = listOf(answer("[00:09.00]live", seconds = 260.0), answer("[00:02.00]near", seconds = 202.0), answer("[00:01.00]studio", seconds = 200.4))
        assertEquals("[00:01.00]studio", bestLyrics(answers, song))
    }

    @Test
    fun timesFromAnotherVersionAreNotUsed() {
        val answers = listOf(answer("[00:09.00]live", "live words", seconds = 260.0), answer(plain = "studio words"))
        assertEquals("studio words", bestLyrics(answers, song))
        assertEquals("[00:09.00]live", bestLyrics(answers, song.copy(durationMs = null)))
    }

    @Test
    fun aDifferentSongIsLeftOut() {
        assertNull(bestLyrics(listOf(answer("[00:01.00]a", artist = "Somebody"), answer("[00:01.00]b", title = "Train")), song.copy(title = "Night Bus")))
        assertNull(bestLyrics(listOf(answer("[00:01.00]a", title = "Tonight Trainers")), song))
        assertEquals("[00:01.00]a", bestLyrics(listOf(answer("[00:01.00]a", title = "Night Train (Remastered)", artist = "THE LAMPS")), song))
    }

    @Test
    fun timesThatCannotBeReadAreNotCalledTimes() {
        assertEquals("words", bestLyrics(listOf(answer("no times here", "words")), song))
        assertNull(bestLyrics(listOf(answer("", " ")), song))
    }

    @Test
    fun readsAnAnswerAsTheServiceWritesIt() {
        val raw = """[{"id":3,"name":"Night Train","trackName":"Night Train","artistName":"The Lamps","albumName":"Rails","duration":200.0,
            "instrumental":false,"plainLyrics":"one\ntwo","syncedLyrics":"[00:01.50] one\n[00:03.00] two"},
            {"id":4,"trackName":"Night Train","artistName":"The Lamps","albumName":null,"duration":199,"instrumental":true,"plainLyrics":null,"syncedLyrics":null}]"""
        val found = bestLyrics(lrclibSongs(Json.parseToJsonElement(raw).jsonArray), song)
        assertEquals("[00:01.50] one\n[00:03.00] two", found)
        assertEquals(true, FoundLyrics(found!!, "LRCLIB").timed)
    }
}
