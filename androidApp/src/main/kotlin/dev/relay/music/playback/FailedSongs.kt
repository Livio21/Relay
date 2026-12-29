package dev.relay.music.playback

import androidx.media3.common.Player

/** Moves on when a song can't be played, and gives up when nothing in a row plays, such as without a connection. */
internal class FailedSongs {
    private var inARow = 0
    private var first = 0

    fun songPlays() {
        inARow = 0
    }

    fun after(index: Int, count: Int, repeatMode: Int): Step {
        if (inARow++ == 0) first = index
        val next = when {
            repeatMode == Player.REPEAT_MODE_ONE -> null
            index + 1 < count -> index + 1
            repeatMode == Player.REPEAT_MODE_ALL && count > 1 -> 0
            else -> null
        }
        if (next != null && inARow < minOf(count, MOST_IN_A_ROW)) return Step.Skip(next)
        return Step.Stop(first, inARow).also { inARow = 0 }
    }

    sealed interface Step {
        data class Skip(val to: Int) : Step

        /** Waits at the [first] song that failed, so the place in the queue is kept. */
        data class Stop(val first: Int, val failed: Int) : Step
    }

    companion object {
        const val MOST_IN_A_ROW = 10
    }
}

internal fun couldNotPlay(title: String?) = "Could not play ${title?.takeIf { it.isNotBlank() } ?: "this song"}."

internal fun couldNotPlayAny(songs: Int) = "$songs songs in a row could not be played. Check your connection, or whether the files are still there."
