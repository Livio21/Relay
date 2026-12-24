package dev.relay.music

import androidx.compose.ui.geometry.Offset
import dev.relay.music.player.TurnCounter
import dev.relay.music.settings.WheelStep
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals

class TurnCounterTest {
    private val STEP = WheelStep.ONE.degrees

    private fun at(degrees: Float, radius: Float = 100f): Offset {
        val angle = degrees * PI.toFloat() / 180f
        return Offset(sin(angle) * radius, -cos(angle) * radius)
    }

    /** Steps for a turn between two angles at an even speed, 10 ms a move. */
    private fun TurnCounter.turn(from: Float, to: Float, degreesPerSecond: Float, radius: Float = 100f): List<Int> {
        begin(at(from, radius), 0, 20f)
        val moves = (kotlin.math.abs(to - from) / degreesPerSecond * 100).toInt().coerceAtLeast(1)
        return (1..moves).map { moveTo(at(from + (to - from) * it / moves, radius), it * 10L) }
    }

    @Test
    fun theSameAngleIsAlwaysTheSameNumberOfSteps() {
        val almost = 0.5f
        for (size in WheelStep.entries) for (radius in listOf(40f, 100f, 160f)) for (from in listOf(0f, 95f, 170f, 350f)) {
            assertEquals(10, TurnCounter(size.degrees).turn(from, from + 10 * size.degrees + almost, 90f, radius).sum(), "$size from $from at $radius")
            assertEquals(-10, TurnCounter(size.degrees).turn(from, from - 10 * size.degrees - almost, 90f, radius).sum(), "$size back from $from at $radius")
        }
    }

    @Test
    fun nothingJumpsWhereTheCircleStarts() {
        for (seam in listOf(0f, 90f, 180f, 270f)) {
            val steps = TurnCounter(STEP).turn(seam - 60f, seam + 60.5f, 120f)
            assertEquals(1, steps.max(), "across $seam")
            assertEquals(0, steps.min(), "across $seam")
        }
    }

    @Test
    fun aFingerAcrossTheCentreTurnsNothing() {
        val counter = TurnCounter(STEP)
        counter.begin(Offset(-100f, 0f), 0, 20f)
        val steps = (1..40).map { counter.moveTo(Offset(-100f + it * 5f, 1f), it * 10L) }
        assertEquals(0, steps.sum())
        // On the other side it goes on evenly.
        assertEquals(1, counter.moveTo(at(90f + STEP * 2.2f), 500))
    }

    @Test
    fun onlyFastTurnsGoFurther() {
        fun pace(speed: Float) = TurnCounter(STEP).apply { turn(0f, 300f, speed) }.pace
        assertEquals(listOf(1, 1, 2, 4), listOf(60f, 300f, 600f, 1_200f).map(::pace))
    }
}
