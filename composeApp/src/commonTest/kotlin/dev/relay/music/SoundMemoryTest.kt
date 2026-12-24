package dev.relay.music

import dev.relay.music.playback.SoundMemory
import dev.relay.music.playback.TapeRewind
import dev.relay.music.playback.windSpeed
import dev.relay.music.playback.windVolume
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SoundMemoryTest {
    private fun SoundMemory.fill(fromMs: Long, ms: Int, rate: Int = 44_100, value: (Double) -> Int) {
        val chunk = 1_024
        var frame = 0
        while (frame < rate.toLong() * ms / 1_000) {
            val start = frame
            add(fromMs * 1_000 + start * 1_000_000L / rate, chunk, 2, rate) { at, _ -> value((start + at) / rate.toDouble()) }
            frame += chunk
        }
    }

    @Test
    fun keepsWhatWasPlayedAtItsTime() {
        val memory = SoundMemory(seconds = 4)
        memory.fill(0, 10_000) { (it * 1_000).toInt() }
        assertEquals(9_000.0, memory.at(9_000_000, 0).toDouble(), 3.0)
        assertFalse(memory.holds(5_000_000), "Only the last four seconds are kept")
    }

    @Test
    fun aJumpBackReplacesWhatFollowedAndAJumpAwayStartsAfresh() {
        val memory = SoundMemory()
        memory.fill(0, 5_000) { 100 }
        memory.fill(3_000, 1_000) { 200 }
        assertEquals(100, memory.at(2_900_000, 0))
        assertEquals(200, memory.at(3_500_000, 0))
        assertFalse(memory.holds(4_500_000))
        memory.fill(60_000, 1_000) { 300 }
        assertFalse(memory.holds(3_500_000))
        assertEquals(300, memory.at(60_500_000, 1))
    }

    @Test
    fun aToneLightsItsOwnBand() {
        val memory = SoundMemory()
        memory.fill(0, 1_000) { (sin(it * 2 * PI * 440) * 20_000).toInt() }
        val low = memory.frameAt(500_000)
        memory.fill(5_000, 1_000) { (sin(it * 2 * PI * 5_000) * 20_000).toInt() }
        val high = memory.frameAt(5_500_000)
        fun loudest(bands: FloatArray) = bands.indices.maxBy { bands[it] }
        assertTrue(low.bands.max() > 0.5f && low.wave.any { abs(it) > 0.3f })
        assertTrue(loudest(low.bands) in 6..13 && loudest(high.bands) > loudest(low.bands) + 4)
        assertTrue(memory.frameAt(90_000_000).bands.all { it == 0f })
    }

    @Test
    fun windingGathersSpeedAndGetsQuieter() {
        val speeds = (0L..4_000L step 100).map(::windSpeed)
        assertEquals(speeds.sorted(), speeds)
        assertTrue(speeds.zipWithNext().all { (a, b) -> b - a < 0.5f }, "The speed jumps")
        assertEquals(8f, speeds.last())
        assertTrue(windVolume(8f) < windVolume(2f))
    }

    @Test
    fun rewindingPlaysBackwardsAndStopsAtTheStart() {
        val memory = SoundMemory()
        memory.fill(0, 5_000) { (it * 4_000).toInt() }
        val tape = TapeRewind(memory, fromUs = 4_000_000, furthestUs = 4_000_000)
        val out = ShortArray(22_050)
        tape.fill(out, memory.rate)
        // Half a second at a little under twice the speed, so the ramp in the samples runs downwards.
        assertTrue(tape.woundBackUs in 700_000..1_300_000)
        assertTrue(out[4_000] > out[20_000] && out[4_000] > 10_000)
        repeat(20) { tape.fill(out, memory.rate) }
        assertTrue(tape.atStart)
        assertEquals(4_000_000, tape.woundBackUs)
        assertEquals(0, out.last().toInt())
    }
}
