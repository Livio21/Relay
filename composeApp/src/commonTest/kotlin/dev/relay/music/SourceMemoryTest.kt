package dev.relay.music

import dev.relay.music.extension.SourceBrowseRequest
import dev.relay.music.extension.SourceMemory
import dev.relay.music.extension.SourceQuestion
import dev.relay.music.extension.askedToWaitMs
import dev.relay.music.extension.pauseMessage
import dev.relay.music.settings.AudioQuality
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SourceMemoryTest {
    private var time = 0L
    private val memory = SourceMemory<String> { time }

    private fun question(query: String, source: String = "a", pages: Map<String, Int> = emptyMap()) =
        SourceQuestion(source, "1.0", SourceBrowseRequest(query), pages, emptyMap(), AudioQuality.HIGH)

    @Test
    fun keepsAnAnswerForTenMinutes() {
        memory.keep(question("vale"), "songs")
        time = 9 * 60_000L
        assertEquals("songs", memory.answerTo(question("vale")))
        assertNull(memory.answerTo(question("vale", source = "b")))
        assertNull(memory.answerTo(question("vale", pages = mapOf("a:main" to 1))))
        time = 10 * 60_000L
        assertNull(memory.answerTo(question("vale")))
    }

    @Test
    fun forgetsOneSourceAndTheOldestAnswers() {
        memory.keep(question("vale"), "a")
        memory.keep(question("vale", source = "b"), "b")
        memory.forget("a")
        assertNull(memory.answerTo(question("vale")))
        assertEquals("b", memory.answerTo(question("vale", source = "b")))
        repeat(100) { memory.keep(question("song $it"), "$it") }
        assertNull(memory.answerTo(question("vale", source = "b")))
        assertEquals("0", memory.answerTo(question("song 0")))
    }

    @Test
    fun leavesASourceAloneUntilItsWaitIsOver() {
        memory.pause("a", 60_000L)
        time = 30_000L
        assertEquals(30_000L, memory.pauseLeft("a"))
        assertNull(memory.pauseLeft("b"))
        time = 60_000L
        assertNull(memory.pauseLeft("a"))
    }

    /** The words that the sources in relay-extensions use today. */
    @Test
    fun readsTheWaitFromWhatASourceSays() {
        assertEquals(60_000L, askedToWaitMs("Audius returned HTTP 429"))
        assertEquals(60_000L, askedToWaitMs("Tidal rate-limited the request. Try again shortly."))
        assertEquals(45_000L, askedToWaitMs("Tidal rate-limited the request (HTTP 429). Try again in 45 seconds."))
        assertEquals(2 * 3_600_000L, askedToWaitMs("Tidal blocked the request for suspected abuse (HTTP 403). Wait 2 hours before trying again."))
        assertNull(askedToWaitMs("Audius returned HTTP 503"))
        assertNull(askedToWaitMs("The source took longer than 10 seconds."))
        assertNull(askedToWaitMs(null))
    }

    @Test
    fun saysHowLongIsLeft() {
        assertEquals("Audius got too many requests. Relay can ask it again in 1 second.", pauseMessage("Audius", 400L))
        assertEquals("Audius got too many requests. Relay can ask it again in 1 minute.", pauseMessage("Audius", 60_000L))
        assertEquals("Audius got too many requests. Relay can ask it again in 2 minutes.", pauseMessage("Audius", 61_000L))
    }
}
