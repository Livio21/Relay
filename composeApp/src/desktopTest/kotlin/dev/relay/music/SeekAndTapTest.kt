package dev.relay.music

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import dev.relay.music.model.Track
import dev.relay.music.settings.Appearance
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What a finger on the seek bar, on the small player's line and on a moving page does. */
@OptIn(ExperimentalComposeUiApi::class)
class SeekAndTapTest {
    private val seeks = mutableListOf<Long>()
    private val chosen = mutableListOf<Track>()
    private var played = 0

    @AfterTest
    fun reset() = showPlainly(Appearance())

    private fun on(page: RelayDestination, act: ImageComposeScene.() -> Unit) {
        showPlainly(Appearance())
        val actions = sampleActions().copy(onSeekTo = { seeks += it }, onTrackSelected = { chosen += it }, onPlayTracks = { _, _ -> played++ })
        screenshot("gestures/seek-and-tap.png", 780, 1688, { act(); settle() }) { RelayAppContent(sampleState(coveredTracks()), actions, initialDestination = page) }
    }

    private fun ImageComposeScene.touch(at: Offset) {
        sendPointerEvent(PointerEventType.Press, at, timeMillis = sceneTimeMs, type = PointerType.Touch)
        frame()
        sendPointerEvent(PointerEventType.Release, at, timeMillis = sceneTimeMs, type = PointerType.Touch)
        frame()
    }

    private val playing = RelayDestination(LIBRARY_VIEW, playerFrom = PlayerEntry.SMALL_PLAYER)
    private val barY = 1210f

    @Test
    fun theSongJumpsOnceWhenTheFingerLifts() = on(playing) {
        swipe(Offset(265f, barY), Offset(390f, barY), 320, letGo = false)
        assertEquals(emptyList(), seeks)
        sendPointerEvent(PointerEventType.Release, Offset(390f, barY), timeMillis = sceneTimeMs, type = PointerType.Touch)
        frame()
        assertEquals(1, seeks.size)
        assertTrue(seeks.single() in 109_000..113_000, "went to ${seeks.single()}")
    }

    @Test
    fun aTapOnTheBarJumpsThere() = on(playing) {
        touch(Offset(390f, barY))
        settle()
        assertTrue(seeks.single() in 109_000..113_000, "went to $seeks")
    }

    @Test
    fun theSmallPlayersLineOnlyShowsTheProgress() = on(RelayDestination(PLAYLISTS_VIEW)) {
        swipe(Offset(265f, 1547f), Offset(600f, 1547f), 160)
        settle()
        touch(Offset(500f, 1547f))
        settle()
        assertEquals(emptyList(), seeks)
    }

    @Test
    fun anAlbumSlidingInDoesNotStartPlaying() {
        val play = Offset(464f, 548f)
        for (frames in listOf(12, 18)) on(RelayDestination(LIBRARY_VIEW)) {
            played = 0
            touch(Offset(390f, 357f))
            repeat(frames) { frame() }
            touch(play)
            assertEquals(0, played, "a tap $frames frames after opening the album")
            settle()
            touch(play)
            settle()
            assertEquals(1, played, "a tap once the album is there")
        }
    }

    @Test
    fun aMovingPageTakesNoTaps() = on(RelayDestination(LIBRARY_VIEW)) {
        val row = Offset(300f, 330f)
        touch(Offset(80f, 1484f))
        settle()
        touch(row)
        settle()
        assertEquals(1, chosen.size, "a page that stands still takes a tap")
        // Off to the playlists and straight back, with a tap before the library has come to rest.
        swipe(Offset(650f, 700f), Offset(150f, 700f), 160)
        settle()
        swipe(Offset(150f, 700f), Offset(650f, 700f), 160)
        repeat(5) { frame() }
        touch(row)
        settle()
        assertEquals(1, chosen.size, "a tap on the moving page")
        touch(row)
        settle()
        assertEquals(2, chosen.size, "a tap once it has settled")
    }
}
