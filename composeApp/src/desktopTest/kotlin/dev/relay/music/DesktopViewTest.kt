package dev.relay.music

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.unit.dp
import dev.relay.music.playback.PlaybackState
import dev.relay.music.model.Track
import dev.relay.music.settings.PlayerLayoutChoice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The columns and the full player of a computer's window. Places are in dp of a 1440 by 900 window. */
@OptIn(ExperimentalComposeUiApi::class)
class DesktopViewTest {
    private val albums = listOf(
        "Paper Lanterns" to "Blue Hour Radio", "North Window" to "Blue Hour Radio", "Slow Weather" to "Ida Marsh",
        "Low Tide" to "Low Tide Club", "Harbour Lights" to "Low Tide Club", "Copper Rooms" to "Mira Sol", "Field Notes" to "Oslo Trio",
    )
    private val names = listOf("Opening", "Halogen", "Second Floor", "Kites", "Dust", "Night Bus", "Aerial", "Homeward")
    private val songs = albums.flatMapIndexed { a, (album, artist) ->
        names.mapIndexed { i, name ->
            Track("$a-$i", "local", "file:///$a-$i.wav", "$name ${a + 1}", artist, album, durationMs = 150_000L + 11_000 * i, artworkUri = sampleCover(album).toURI().toString(), trackNumber = i + 1)
        }
    }
    private val window = DesktopWindow(buttonsWidth = 92.dp, buttonsHeight = 28.dp)
    private var played: Track? = null
    private var inserted: Pair<List<Track>, Int>? = null
    private var back: (() -> Unit)? = null
    private val lyrics = names.indices.joinToString("\n") { "[00:${(it * 9 + 40).toString().padStart(2, '0')}.00]A line of words number ${it + 1} to sing" }

    private val state = sampleState(songs).copy(
        window = window,
        playback = PlaybackState(queue = songs.take(6), currentIndex = 1, isPlaying = true, positionMs = 72_000, durationMs = 222_000),
        lyricsText = lyrics,
        lyricsTrackKey = trackKey(songs[1]),
        volume = 60,
        favoriteTrackKeys = setOf(trackKey(songs[2])),
        features = emptySet(),
    )
    private val actions = sampleActions().copy(
        onPlayTracks = { tracks, index -> played = tracks[index] },
        onInsertInQueue = { tracks, at -> inserted = tracks to at },
        onBackActionChanged = { back = it },
    )

    private fun shot(name: String, width: Int = 1440, height: Int = 900, interact: ImageComposeScene.() -> Unit = {}) =
        screenshot("desktop/$name.png", width * 2, height * 2, interact) { RelayAppContent(state, actions) }

    private fun at(x: Int, y: Int) = Offset(x * 2f, y * 2f)
    private fun ImageComposeScene.click(x: Int, y: Int, keys: PointerKeyboardModifiers = PointerKeyboardModifiers(), secondary: Boolean = false) {
        settle(500)
        sendPointerEvent(PointerEventType.Move, at(x, y), timeMillis = sceneTimeMs)
        sendPointerEvent(
            PointerEventType.Press, at(x, y), timeMillis = sceneTimeMs, keyboardModifiers = keys,
            buttons = PointerButtons(isPrimaryPressed = !secondary, isSecondaryPressed = secondary),
            button = if (secondary) PointerButton.Secondary else PointerButton.Primary,
        )
        sendPointerEvent(
            PointerEventType.Release, at(x, y), timeMillis = sceneTimeMs + 10, keyboardModifiers = keys,
            buttons = PointerButtons(), button = if (secondary) PointerButton.Secondary else PointerButton.Primary,
        )
        settle(500)
    }

    @Test fun columns() = shot("columns") {
        window.send(DesktopCommand.LYRICS)
        window.send(DesktopCommand.QUEUE)
    }
    @Test fun artistAndAlbum() {
        shot("columns-artist") { click(100, 261) }
        assertTrue(back != null)
    }
    @Test fun fullPlayer() = shot("full-cover-only") { click(50, 857) }
    @Test fun fullPlayerWithBoth() = shot("full-both") {
        window.send(DesktopCommand.LYRICS); window.send(DesktopCommand.QUEUE); window.send(DesktopCommand.FULL_PLAYER)
    }
    @Test fun fullPlayerLyrics() = shot("full-lyrics") { window.send(DesktopCommand.LYRICS); window.send(DesktopCommand.FULL_PLAYER) }
    @Test fun coverOnItsWay() {
        for (ms in listOf(60, 260)) shot("way-$ms") {
            settle(800)
            window.send(DesktopCommand.LYRICS)
            settle(800)
            window.send(DesktopCommand.FULL_PLAYER)
            settle(ms.toLong())
            write(render(sceneTimeMs * 1_000_000), "desktop/on-the-way-$ms.png")
        }
    }
    @Test fun medium() = shot("medium", 960, 720)
    @Test fun mediumFull() = shot("medium-full", 960, 720) {
        window.send(DesktopCommand.LYRICS); window.send(DesktopCommand.QUEUE); window.send(DesktopCommand.LYRICS); window.send(DesktopCommand.FULL_PLAYER)
    }
    @Test fun otherLayouts() {
        for (layout in listOf(PlayerLayoutChoice.WHEEL, PlayerLayoutChoice.CASSETTE, PlayerLayoutChoice.POCKET, PlayerLayoutChoice.LAGOON)) {
            val other = state.copy(settings = state.settings.copy(appearance = state.settings.appearance.copy(playerLayout = layout)))
            screenshot("desktop/layout-${layout.name.lowercase()}.png", 2880, 1800, {
                settle(500)
                window.send(DesktopCommand.QUEUE)
                window.send(DesktopCommand.FULL_PLAYER)
                settle(1_500)
            }) { RelayApp(other, actions) }
            window.send(DesktopCommand.QUEUE)
        }
    }
    @Test fun narrow() = shot("narrow", 480, 800)
    @Test fun small() {
        window.small = true
        shot("small", 320, 320) { sendPointerEvent(PointerEventType.Move, at(160, 160)) }
    }
    @Test fun settings() = shot("settings") { window.send(DesktopCommand.SETTINGS) }

    @Test fun twoClicksPlay() {
        shot("played") {
            settle(500)
            repeat(2) { i ->
                sendPointerEvent(PointerEventType.Press, at(700, 221), timeMillis = 5_000L + i * 100)
                sendPointerEvent(PointerEventType.Release, at(700, 221), timeMillis = 5_040L + i * 100)
            }
        }
        assertTrue(played != null)
    }

    @Test fun rightClickOnTwoSongs() = shot("menu") {
        click(700, 211)
        click(700, 275, PointerKeyboardModifiers(isShiftPressed = true))
        click(700, 243, secondary = true)
    }

    /** Every choice for songs is under the mouse: with the arrow keys, and with a question before a file goes. */
    @Test fun theMenuWalksWithTheKeysAndAsksBeforeTheTrash() {
        var asked: List<Track>? = null
        var gone: List<Track>? = null
        val messages = RelayMessages()
        val able = state.copy(features = setOf(HostFeature.EDIT_DETAILS))
        val doing = actions.copy(onPlayNext = { asked = it }, onDeleteTracks = { gone = it })
        screenshot("desktop/menu-all.png", 2_880, 1_800, { click(700, 211, secondary = true) }) { RelayAppContent(able, doing) }
        screenshot("desktop/menu-keys.png", 2_880, 1_800, {
            click(700, 211, secondary = true)
            key(Key.DirectionDown)
            key(Key.Enter)
        }) { RelayAppContent(able, doing) }
        assertEquals(1, asked?.size)
        screenshot("desktop/menu-trash.png", 2_880, 1_800, {
            click(700, 211, secondary = true)
            key(Key.DirectionUp)
            key(Key.Enter)
        }) { RelayAppContent(able.copy(messages = messages), doing) }
        val question = messages.questions.single()
        assertEquals(null, gone)
        question.onYes(emptySet())
        assertEquals(1, gone?.size)
    }

    @OptIn(InternalComposeUiApi::class)
    private fun ImageComposeScene.key(key: Key) {
        sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
        sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
        settle(300)
    }

    @Test fun menuAboveThePlayer() = shot("menu-low") { click(700, 780, secondary = true) }

    @Test fun songsDropIntoTheQueue() {
        shot("dragged") {
            window.send(DesktopCommand.QUEUE)
            click(600, 211)
            click(600, 275, PointerKeyboardModifiers(isShiftPressed = true))
            sendPointerEvent(PointerEventType.Press, at(600, 243), timeMillis = 9_000)
            sendPointerEvent(PointerEventType.Move, at(800, 251), timeMillis = 9_050, buttons = PointerButtons(isPrimaryPressed = true))
            settle(200)
            sendPointerEvent(PointerEventType.Move, at(1250, 201), timeMillis = 9_100, buttons = PointerButtons(isPrimaryPressed = true))
            settle(300)
            write(render(sceneTimeMs * 1_000_000), "desktop/dragging.png")
            sendPointerEvent(PointerEventType.Release, at(1250, 201), timeMillis = 9_200)
        }
        assertEquals(3, inserted?.first?.size)
        assertTrue(inserted!!.second in 1..3)
    }
}
