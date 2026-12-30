package dev.relay.music

import dev.relay.music.model.Track
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.PlayerLayoutChoice
import dev.relay.music.settings.VisualizerChoice
import kotlin.test.Test
import kotlin.test.assertEquals

class LagoonPlayerTest {
    @Test
    fun theArrowsGoRoundEveryPicture() {
        val seen = generateSequence(VisualizerChoice.OFF) { it.next(1) }.take(VisualizerChoice.entries.size + 1).toList()
        assertEquals(VisualizerChoice.entries + VisualizerChoice.OFF, seen)
        assertEquals(VisualizerChoice.entries.last(), VisualizerChoice.OFF.next(-1))
    }

    @Test
    fun itOpensWithAPictureButKeepsTheListenersOwn() {
        val opened = Appearance().withLayout(PlayerLayoutChoice.LAGOON)
        assertEquals(VisualizerChoice.FLOW, opened.visualizer)
        assertEquals(VisualizerChoice.BARS, Appearance(visualizer = VisualizerChoice.BARS).withLayout(PlayerLayoutChoice.LAGOON).visualizer)
        val withCover = opened.copy(visualizer = VisualizerChoice.OFF)
        assertEquals(withCover, withCover.withLayout(PlayerLayoutChoice.LAGOON), "Choosing it again changes nothing")
        assertEquals(VisualizerChoice.OFF, Appearance().withLayout(PlayerLayoutChoice.WHEEL).visualizer)
    }

    @Test
    fun theQueueSaysItsLengthOnlyWhenItIsKnown() {
        val song = Track(id = "a", sourceId = "local", playbackUri = "file:///a.flac", title = "A", artist = "B")
        assertEquals("0 songs", queueTotal(emptyList()))
        assertEquals("1 song, 01:05", queueTotal(listOf(song.copy(durationMs = 65_000))))
        assertEquals("2 songs", queueTotal(listOf(song.copy(durationMs = 65_000), song.copy(durationMs = null))))
    }
}
