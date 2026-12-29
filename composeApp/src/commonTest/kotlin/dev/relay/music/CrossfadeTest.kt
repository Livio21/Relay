package dev.relay.music

import dev.relay.music.playback.CrossfadeStage
import dev.relay.music.playback.CrossfadeHandover
import dev.relay.music.playback.CrossfadeHandover.Step
import dev.relay.music.playback.crossfadeStage
import dev.relay.music.playback.effectiveCrossfadeMs
import kotlin.test.Test
import kotlin.test.assertEquals

class CrossfadeTest {
    @Test
    fun capsShortTracksAndSeparatesPreloadFromOverlap() {
        assertEquals(0, effectiveCrossfadeMs(null, 2_000))
        assertEquals(1_500, effectiveCrossfadeMs(3_000, 2_000))
        assertEquals(CrossfadeStage.NONE, crossfadeStage(3_001, 2_000))
        assertEquals(CrossfadeStage.PRELOAD, crossfadeStage(3_000, 2_000))
        assertEquals(CrossfadeStage.OVERLAP, crossfadeStage(2_000, 2_000))
    }

    @Test
    fun theMainPlayerCatchesUpBeforeTheTwoSwap() {
        val handover = CrossfadeHandover(startedAtMs = 0)
        assertEquals(Step.Seek(2_120), handover.next(0, mainPlays = true, mainMs = 0, aheadMs = 2_000))
        assertEquals(Step.Wait, handover.next(100, mainPlays = false, mainMs = 2_120, aheadMs = 2_100))
        // It needed 300 ms, so the next try aims that much further ahead.
        assertEquals(Step.Seek(2_600), handover.next(300, mainPlays = true, mainMs = 2_120, aheadMs = 2_300))
        assertEquals(Step.Swap(0f), handover.next(600, mainPlays = true, mainMs = 2_605, aheadMs = 2_600))
        assertEquals(Step.Swap(0.5f), handover.next(640, mainPlays = true, mainMs = 2_645, aheadMs = 2_640))
        assertEquals(Step.Done, handover.next(680, mainPlays = true, mainMs = 2_685, aheadMs = 2_680))
    }

    @Test
    fun theHandoverEndsWhenTheOtherPlayerStopsOrTheMainOneNeverLoads() {
        assertEquals(Step.Done, CrossfadeHandover(0).next(10, mainPlays = true, mainMs = 0, aheadMs = null))
        val waiting = CrossfadeHandover(0).also { it.next(0, true, 0, 1_000) }
        assertEquals(Step.Wait, waiting.next(9_000, mainPlays = false, mainMs = 1_120, aheadMs = 10_000))
        assertEquals(Step.Done, waiting.next(10_001, mainPlays = false, mainMs = 1_120, aheadMs = 11_001))
    }
}
