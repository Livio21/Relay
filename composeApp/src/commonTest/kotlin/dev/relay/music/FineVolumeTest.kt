package dev.relay.music

import dev.relay.music.playback.fineVolume
import kotlin.math.log10
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FineVolumeTest {
    /** How loud a level is on a phone whose volume keys go in even steps of half a decibel for each percent. */
    private fun loudness(percent: Int, max: Int) = fineVolume(percent, max).let { it.level * 50.0 / max + 20 * log10(it.trim.toDouble()) }

    @Test
    fun everyPercentIsALittleLouderOnAnyPhone() {
        for (max in listOf(1, 15, 16, 25, 30, 100, 150, 160)) {
            for (percent in 1..99) assertTrue(loudness(percent + 1, max) > loudness(percent, max), "$percent of $max")
        }
    }

    @Test
    fun aPhonesOwnLevelsAreLeftAsTheyAre() {
        for (level in 0..10) assertEquals(1f, fineVolume(level * 10, 10).trim)
        assertEquals(0, fineVolume(-3, 15).level)
        assertEquals(15 to 1f, fineVolume(130, 15).let { it.level to it.trim })
        assertTrue(fineVolume(1, 15).trim > 10.0.pow(-6 / 20.0))
    }
}
