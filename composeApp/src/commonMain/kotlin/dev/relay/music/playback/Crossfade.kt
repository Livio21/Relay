package dev.relay.music.playback

const val MAX_CROSSFADE_MS = 4_000
private const val CROSSFADE_PRELOAD_LEAD_MS = 1_000L

enum class CrossfadeStage { NONE, PRELOAD, OVERLAP }

/** Caps an overlap so even short tracks retain an audible non-overlapped portion. */
fun effectiveCrossfadeMs(trackDurationMs: Long?, configuredMs: Int): Int {
    val duration = trackDurationMs ?: return 0
    return configuredMs.coerceIn(0, MAX_CROSSFADE_MS).coerceAtMost((duration / 2).toInt().coerceAtLeast(0))
}

fun crossfadeStage(remainingMs: Long?, crossfadeMs: Int): CrossfadeStage {
    val remaining = remainingMs ?: return CrossfadeStage.NONE
    if (crossfadeMs <= 0 || remaining < 0) return CrossfadeStage.NONE
    return when {
        remaining <= crossfadeMs -> CrossfadeStage.OVERLAP
        remaining <= crossfadeMs + CROSSFADE_PRELOAD_LEAD_MS -> CrossfadeStage.PRELOAD
        else -> CrossfadeStage.NONE
    }
}

/**
 * Two players play the same song at the end of a crossfade: the one that faded it in, and the main
 * one, which has only just begun it. The first keeps sounding until the main one has caught up, so
 * nobody hears the main one load. Then they swap within [SWAP_MS].
 */
class CrossfadeHandover(private val startedAtMs: Long) {
    sealed interface Step {
        /** The faded in song goes on alone. */
        data object Wait : Step

        /** The main player goes to [toMs], where the other one will be by the time it plays. */
        data class Seek(val toMs: Long) : Step

        /** How loud the main player is, from 0 to 1. The other one gets the rest. */
        data class Swap(val main: Float) : Step

        data object Done : Step
    }

    private var leadMs = FIRST_LEAD_MS
    private var seeks = 0
    private var swapFromMs: Long? = null

    /** [mainPlays] is false while the main player loads. [aheadMs] is where the faded in song is, or null when it stopped. */
    fun next(nowMs: Long, mainPlays: Boolean, mainMs: Long, aheadMs: Long?): Step {
        if (aheadMs == null || nowMs - startedAtMs > LONGEST_WAIT_MS) return Step.Done
        swapFromMs?.let { from ->
            val main = (nowMs - from).toFloat() / SWAP_MS
            return if (main >= 1f) Step.Done else Step.Swap(main)
        }
        if (seeks == 0) return seek(aheadMs)
        if (!mainPlays) return Step.Wait
        val late = aheadMs - mainMs
        if (late in -CLOSE_ENOUGH_MS..CLOSE_ENOUGH_MS || seeks >= MOST_SEEKS) {
            swapFromMs = nowMs
            return Step.Swap(0f)
        }
        // What it was late by is how much longer this phone needs than expected.
        leadMs = (leadMs + late).coerceIn(0, LONGEST_LEAD_MS)
        return seek(aheadMs)
    }

    private fun seek(aheadMs: Long): Step {
        seeks++
        return Step.Seek(aheadMs + leadMs)
    }

    private companion object {
        const val FIRST_LEAD_MS = 120L
        const val LONGEST_LEAD_MS = 2_000L
        const val CLOSE_ENOUGH_MS = 25L
        const val MOST_SEEKS = 3
        const val SWAP_MS = 80L
        const val LONGEST_WAIT_MS = 10_000L
    }
}
