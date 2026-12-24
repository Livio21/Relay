package dev.relay.music

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import dev.relay.music.model.MetadataHealth
import dev.relay.music.model.Playlist
import dev.relay.music.model.metadataHealth
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.PlayerLayoutChoice
import dev.relay.music.ui.applyAppearance
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** The submenus under the player and the menu above every section. */
@OptIn(ExperimentalComposeUiApi::class)
class PlayerSheetScreensTest : AppScreens() {
    private val many = List(5) { round -> coveredTracks().map { it.copy(id = "${it.id}-$round") } }.flatten()
    private val long = state(tracks = many).let { it.copy(playback = it.playback.copy(currentIndex = 4)) }
    private val root = RelayDestination(NOW_PLAYING_VIEW)

    @Test
    fun look() {
        upright("sheet-root", long, root)
        upright("sheet-queue", long, root.copy(playerSheet = PlayerSheet.QUEUE))
        upright("sheet-queue-page", long, playing.copy(playerSheet = PlayerSheet.QUEUE))
        upright("sheet-options", long, root.copy(playerSheet = PlayerSheet.OPTIONS))
        upright("sheet-options-page", long, playing.copy(playerSheet = PlayerSheet.OPTIONS))
        upright("sheet-short", long, playing.copy(playerSheet = PlayerSheet.QUEUE), height = 1240)
        upright("sheet-empty", state(tracks = many).let { it.copy(playback = it.playback.copy(queue = emptyList(), currentIndex = -1)) }, root)
        upright("sheet-no-covers", state(tracks = sampleTracks), root.copy(playerSheet = PlayerSheet.QUEUE))
        sideways("sheet-side-queue", long, playing.copy(playerSheet = PlayerSheet.QUEUE))
        sideways("sheet-side-options", long, root.copy(playerSheet = PlayerSheet.OPTIONS))
        listOf(PlayerLayoutChoice.WHEEL, PlayerLayoutChoice.CASSETTE, PlayerLayoutChoice.POCKET).forEach {
            val state = long.copy(settings = long.settings.copy(appearance = Appearance(playerLayout = it)))
            upright("sheet-${it.name.lowercase()}", state, playing.copy(playerSheet = PlayerSheet.OPTIONS))
            sideways("sheet-side-${it.name.lowercase()}", state, playing.copy(playerSheet = PlayerSheet.QUEUE))
        }
    }

    @Test
    fun menuAndPages() {
        // Half pulled, whole, and half way to the next section.
        upright("band-pulled", long, RelayDestination(LIBRARY_VIEW)) { drag(Offset(200f, 80f), Offset(200f, 340f), letGo = false) }
        upright("band-menu", long, RelayDestination(LIBRARY_VIEW)) { drag(Offset(200f, 80f), Offset(200f, 440f)) }
        upright("band-between", long, RelayDestination(LIBRARY_VIEW)) { drag(Offset(600f, 900f), Offset(300f, 900f), letGo = false) }
        upright("band-between-title", long, RelayDestination(PLAYLISTS_VIEW)) { drag(Offset(500f, 80f), Offset(200f, 80f), letGo = false) }
        sideways("band-side", long, RelayDestination(LIBRARY_VIEW)) { drag(Offset(900f, 500f), Offset(400f, 500f), letGo = false) }
    }

    @Test
    fun largeText() {
        fun large(name: String, page: RelayDestination) {
            applyAppearance(Appearance())
            screenshot("large-$name.png") {
                CompositionLocalProvider(LocalDensity provides Density(2f, fontScale = 1.6f)) { RelayAppContent(long, sampleActions(), initialDestination = page) }
            }
        }
        large("playing", root)
        large("queue", root.copy(playerSheet = PlayerSheet.QUEUE))
        large("options", playing.copy(playerSheet = PlayerSheet.OPTIONS))
        large("library", RelayDestination(LIBRARY_VIEW))
        large("playlists", RelayDestination(PLAYLISTS_VIEW))
    }

    /** Opens [page], does [act] and returns what the app was asked to do, with the back presses left at the end. */
    private fun does(page: RelayDestination, state: RelayAppState = long, act: ImageComposeScene.() -> Unit): List<String> {
        val done = mutableListOf<String>()
        var back: (() -> Unit)? = null
        val actions = sampleActions().copy(
            onPlayQueueIndex = { done += "song $it" },
            onRemoveQueueIndex = { done += "remove $it" },
            onPlayPause = { done += "play" },
            onSeekTo = { done += "seek ${it / 1_000}" },
            onBackActionChanged = { back = it },
        )
        applyAppearance(state.settings.appearance)
        screenshot("sheet-does.png", interact = {
            act()
            settle()
            var presses = 0
            while (back != null && presses < 9) {
                back!!()
                settle()
                presses++
            }
            done += "back $presses"
        }) { RelayAppContent(state, actions, initialDestination = page) }
        return done
    }

    private val queueOpen = root.copy(playerSheet = PlayerSheet.QUEUE)

    @Test
    fun theQueueOpensUnderThePlayerAndPlaysFromThere() {
        // The queue button, then the row below the one playing.
        assertEquals(listOf("song 5", "back 1"), does(root) { tap(124f, 1626f); settle(); tap(300f, 1295f) })
        // The buttons moved up with the player and still work.
        assertEquals(listOf("play", "back 1"), does(queueOpen) { tap(390f, 710f) })
        // The queue button closes it again.
        assertEquals(listOf("back 0"), does(queueOpen) { tap(124f, 850f) })
    }

    @Test
    fun aSubmenuIsPushedDownToCloseAndFallsBackAfterAShortPush() {
        assertEquals(listOf("back 0"), does(queueOpen) { drag(Offset(200f, 960f), Offset(200f, 1500f)) })
        assertEquals(listOf("back 1"), does(queueOpen) { drag(Offset(200f, 960f), Offset(200f, 1020f), steps = 30) })
    }

    @Test
    fun editingOpensTheQueuePageOnTopOfTheSubmenu() {
        // One press leaves the page, the next closes the submenu.
        assertEquals(listOf("back 2"), does(queueOpen) { tap(652f, 960f) })
    }

    @Test
    fun pagesDoNotTurnUnderAnOpenSubmenu() {
        assertEquals(listOf("back 1"), does(queueOpen) { drag(Offset(600f, 80f), Offset(100f, 80f)); settle(); drag(Offset(600f, 400f), Offset(100f, 400f)) })
    }

    @Test
    fun theMenuFollowsAPullAndAShortPullFallsBack() {
        val library = RelayDestination(LIBRARY_VIEW)
        assertEquals(listOf("back 1"), does(library) { drag(Offset(200f, 60f), Offset(200f, 440f)) })
        assertEquals(listOf("back 0"), does(library) { drag(Offset(200f, 60f), Offset(200f, 140f), steps = 30) })
        // Pushed back up again.
        assertEquals(listOf("back 0"), does(library) { tap(200f, 80f); settle(); drag(Offset(300f, 1300f), Offset(300f, 500f)) })
    }

    @Test
    fun theMetadataOfAnySongCanBeEdited() {
        // Nothing is missing here, so Relay itself doesn't ask for a look at it.
        val complete = state(tracks = many.map { it.copy(albumArtist = it.artist) })
        assertEquals(MetadataHealth.COMPLETE, complete.tracks.first().metadataHealth())
        val album = RelayDestination(LIBRARY_VIEW, albumKey = albumGroups(complete.tracks).first().key)
        assertEquals(listOf("back 1"), does(album, complete) {})
        // The song's options are open: the first press closes them, the second leaves the album.
        assertEquals(listOf("back 2"), does(album, complete) { tap(732f, 850f) })
        // Opening the editor closes them, so now it is the editor and the album.
        assertEquals(listOf("back 2"), does(album, complete) { tap(732f, 850f); settle(); tap(572f, 967f); settle(); tap(300f, 1062f) })
        upright("metadata-editor", complete, album) { tap(732f, 850f); settle(); tap(572f, 967f); settle(); tap(300f, 1062f) }
    }

    @Test
    fun aSongsOptionsStayOpenWhileTheSongPlaysOn() {
        var state by mutableStateOf(state(tracks = many))
        var back: (() -> Unit)? = null
        val album = RelayDestination(LIBRARY_VIEW, albumKey = albumGroups(many).first().key)
        applyAppearance(state.settings.appearance)
        screenshot("sheet-does.png", interact = {
            tap(732f, 850f)
            settle()
            val closeOptions = back
            state = state.copy(playback = state.playback.copy(positionMs = state.playback.positionMs + 1_000))
            settle()
            closeOptions!!()
            settle()
            // The album is still there to leave.
            assertNotEquals(null, back)
            back!!()
            settle()
            assertEquals(null, back)
        }) { RelayAppContent(state, sampleActions().copy(onBackActionChanged = { back = it }), initialDestination = album) }
    }

    @Test
    fun playlistsSayHowManySongsTheyHoldBeforeTheyAreOpened() {
        fun picture(count: Int): List<Byte> {
            upright("playlist-count", long.copy(playlists = listOf(Playlist(1, "Late drives", trackCount = count))), RelayDestination(PLAYLISTS_VIEW))
            return File("build/screenshots/playlist-count.png").readBytes().toList()
        }
        assertEquals(picture(0), picture(0))
        assertNotEquals(picture(0), picture(24))
    }

    @Test
    fun theLyricsPageFollowsTheSong() {
        val lyrics = (0..40).joinToString("\n") { "[0${it / 6}:${it % 6}0.00] line $it" }
        fun lineInView(positionMs: Long): Long {
            val state = long.copy(
                playback = long.playback.copy(positionMs = positionMs, durationMs = 420_000),
                lyricsTrackKey = trackKey(many[4]),
                lyricsText = lyrics,
            )
            return does(playing.copy(lyricsOpen = true), state) { tap(200f, 600f) }.first().removePrefix("seek ").toLong()
        }
        // The line at the same place on the screen is as much further on as the song is.
        assertEquals(240L, lineInView(300_000) - lineInView(60_000))
    }
}

/** Moves a finger from one place to another in small steps, and lifts it unless told not to. */
@OptIn(ExperimentalComposeUiApi::class)
internal fun ImageComposeScene.drag(from: Offset, to: Offset, letGo: Boolean = true, steps: Int = 12) {
    fun send(type: PointerEventType, at: Offset) {
        sendPointerEvent(type, at, timeMillis = sceneTimeMs, type = PointerType.Touch)
        settle(32)
    }
    send(PointerEventType.Press, from)
    for (step in 1..steps) send(PointerEventType.Move, from + (to - from) * (step / steps.toFloat()))
    if (letGo) send(PointerEventType.Release, to)
}
