package dev.relay.music

import dev.relay.music.playback.SoundMemory
import dev.relay.music.playback.TapeWind
import dev.relay.music.playback.windVolume
import dev.relay.music.player.HoldPoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TapeWindTest {
    private val hz = 22_050

    /** A minute with a low tone in it. */
    private fun song() = SoundMemory().apply {
        add(0, hz * 59, 1, hz) { frame, _ -> (sin(2 * PI * 110 * frame / hz) * 12_000).toInt() }
    }

    private fun tape(from: Long = 30_000_000, rest: Float = 1f) = TapeWind(song(), from, 0, 58_000_000, rest)

    /** Plays [ms] in pieces of 10 ms and gives the speed after each, with all the sound. */
    private fun TapeWind.play(ms: Int, sound: MutableList<Short> = mutableListOf()): List<Float> = List(ms / 10) {
        ShortArray(hz / 100 * 2).also { fill(it, hz); sound += it.asList() }
        speed
    }

    @Test
    fun theSpeedNeverJumpsEitherWay() {
        for (direction in HoldPoint.entries) for (heldMs in listOf(60, 400, 1_500)) {
            val tape = tape()
            val sound = mutableListOf<Short>()
            tape.hold(direction)
            val speeds = listOf(1f) + tape.play(heldMs, sound) + run { tape.letGo(); tape.play(1_200, sound) }
            assertTrue(speeds.zipWithNext().all { (a, b) -> abs(b - a) < 0.6f }, "$direction after $heldMs ms: the speed jumps")
            assertTrue(tape.settled && tape.speed == 1f, "$direction after $heldMs ms: it doesn't settle")
            // A tone wound eight times as fast still climbs slowly from sample to sample; a click doesn't.
            val left = sound.filterIndexed { at, _ -> at % 2 == 0 }
            val steepest = left.zipWithNext().maxOf { (a, b) -> abs(b - a) }
            assertTrue(steepest < 5_000, "$direction after $heldMs ms: a click of $steepest")
        }
    }

    @Test
    fun itStartsAndEndsGently() {
        val tape = tape()
        tape.hold(HoldPoint.WIND_FORWARD)
        val start = tape.play(1_800)
        assertTrue(start[4] < 1.3f && start.last() > 7f, "$start")
        val before = tape.placeUs
        tape.letGo()
        val end = tape.play(750)
        assertTrue(end[2] > 5f && end.last() == 1f, "$end")
        assertTrue(tape.placeUs - before < 2_600_000, "It runs on too far")
        assertTrue(windVolume(8f) < windVolume(2f) && windVolume(-8f) == windVolume(8f))
    }

    @Test
    fun windingBackPassesStandstillAndStopsAtTheStart() {
        val tape = tape(from = 3_000_000)
        tape.hold(HoldPoint.WIND_BACK)
        val speeds = tape.play(3_000)
        assertTrue(speeds.any { abs(it) < 0.4f } && speeds.min() < -4f)
        assertTrue(tape.placeUs < 60_000 && abs(tape.speed) < 0.4f)
        tape.letGo()
        assertEquals(1f, tape.play(900).last())
    }

    @Test
    fun windingForwardStopsBeforeTheEndAndWaitsForSoundNotReadYet() {
        val end = tape(from = 55_000_000)
        end.hold(HoldPoint.WIND_FORWARD)
        end.play(3_000)
        assertTrue(end.placeUs in 57_800_000..58_000_000)
        val unread = TapeWind(song(), 57_000_000, 0, 200_000_000, 1f)
        unread.hold(HoldPoint.WIND_FORWARD)
        unread.play(3_000)
        assertTrue(unread.placeUs <= 59_000_000)
    }

    @Test
    fun atItsOwnSpeedItSoundsLikeTheSongAlsoFromItsOwnCopy() {
        val song = song()
        val tape = TapeWind(song, 10_000_000, 0, 58_000_000, 1f)
        tape.keepOwnSound(3_000_000)
        song.clear()
        val sound = mutableListOf<Short>()
        tape.play(1_000, sound)
        val left = sound.filterIndexed { at, _ -> at % 2 == 0 }.drop(hz / 10)
        assertTrue(left.max() > 11_500 && left.min() < -11_500)
        val turns = left.zipWithNext().count { (a, b) -> a < 0 && b >= 0 }
        assertTrue(turns in 97..101, "A 110 Hz tone comes out with $turns turns in 0.9 s")
    }

    @Test
    fun aPausedSongComesToRestAgain() {
        val tape = tape(rest = 0f)
        tape.hold(HoldPoint.WIND_FORWARD)
        tape.play(500)
        tape.letGo()
        assertEquals(0f, tape.play(900).last())
        val place = tape.placeUs
        tape.play(200)
        assertEquals(place, tape.placeUs)
    }
}
