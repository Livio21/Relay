package dev.relay.music.playback

import androidx.media3.common.Player.REPEAT_MODE_ALL
import androidx.media3.common.Player.REPEAT_MODE_OFF
import androidx.media3.common.Player.REPEAT_MODE_ONE
import dev.relay.music.playback.FailedSongs.Step
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class FailedSongsTest {
    private val songs = FailedSongs()

    /** Follows the steps from [start] when no song of [count] plays, and returns the songs tried and the stop. */
    private fun allFail(start: Int, count: Int, repeat: Int): Pair<List<Int>, Step.Stop> {
        val tried = mutableListOf(start)
        while (true) {
            when (val step = songs.after(tried.last(), count, repeat)) {
                is Step.Skip -> tried += step.to
                is Step.Stop -> return tried to step
            }
        }
    }

    @Test
    fun oneBrokenSongIsSkipped() {
        assertEquals(Step.Skip(4), songs.after(3, 10, REPEAT_MODE_OFF))
        songs.songPlays()
        assertEquals(Step.Skip(6), songs.after(5, 10, REPEAT_MODE_OFF))
    }

    @Test
    fun aQueueWhereNothingPlaysEndsWhereItBegan() {
        val (tried, stop) = allFail(1, 4, REPEAT_MODE_ALL)
        assertEquals(listOf(1, 2, 3, 0), tried)
        assertEquals(Step.Stop(first = 1, failed = 4), stop)
    }

    @Test
    fun aLongQueueIsNotRacedThrough() {
        val (tried, stop) = allFail(20, 500, REPEAT_MODE_OFF)
        assertEquals(FailedSongs.MOST_IN_A_ROW, tried.size)
        assertEquals(20, stop.first)
    }

    @Test
    fun playingAgainStartsTheCountAgain() {
        repeat(9) { assertIs<Step.Skip>(songs.after(it, 500, REPEAT_MODE_OFF)) }
        songs.songPlays()
        assertIs<Step.Skip>(songs.after(10, 500, REPEAT_MODE_OFF))
    }

    @Test
    fun theLastSongAndASongOnRepeatStop() {
        assertEquals(Step.Stop(9, 1), songs.after(9, 10, REPEAT_MODE_OFF))
        assertEquals(Step.Stop(2, 1), songs.after(2, 10, REPEAT_MODE_ONE))
        assertEquals(Step.Stop(0, 1), songs.after(0, 1, REPEAT_MODE_ALL))
        assertEquals(Step.Skip(0), songs.after(9, 10, REPEAT_MODE_ALL))
    }
}
