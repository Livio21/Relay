package dev.relay.music

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import dev.relay.music.model.ArtistPicture
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.BackgroundChoice
import dev.relay.music.ui.RelayBackdrop
import dev.relay.music.ui.applyAppearance
import dev.relay.music.ui.applyThemePack
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** The new flow: album colour, sideways pages, moving cover and lyrics, drawn offscreen. */
@OptIn(ExperimentalComposeUiApi::class)
class FlowScreensTest {
    @AfterTest
    fun reset() {
        applyThemePack(null)
        applyAppearance(Appearance())
    }

    private fun page(name: String, destination: RelayDestination, state: RelayAppState = sampleState(coveredTracks()), width: Int = 780, height: Int = 1688) =
        screenshot(name, width, height) { RelayAppContent(state, sampleActions(), initialDestination = destination) }

    @Test
    fun libraryInTheAlbumColour() = page("flow-library.png", RelayDestination(LIBRARY_VIEW))

    @Test
    fun playingInTheAlbumColour() = page("flow-playing.png", RelayDestination(NOW_PLAYING_VIEW))

    @Test
    fun playingWithAPaleCover() {
        val pale = sampleTracks.map { it.copy(artworkUri = sampleCover("Low Tide", pale = true).toURI().toString()) }
        page("flow-playing-pale.png", RelayDestination(NOW_PLAYING_VIEW), sampleState(pale))
    }

    @Test
    fun theArtistPictureSitsBesideTheTitleWithItsCreditOnTheArtistPage() {
        val id = "0d79fe8e-ba27-4859-bb8c-2f255f346853"
        val tracks = coveredTracks().map { it.copy(musicBrainzArtistId = id) }
        val picture = ArtistPicture(sampleCover("Artist", pale = true).toURI().toString(), "Sam Hill · CC BY-SA 4.0 · Wikimedia Commons", "https://commons.wikimedia.org/")
        val state = sampleState(tracks).copy(artistPictures = mapOf("artist/$id" to picture))
        page("artist-playing.png", RelayDestination(NOW_PLAYING_VIEW), state)
        page("artist-page.png", RelayDestination(LIBRARY_VIEW, artistKey = "harbor lights"), state)
    }

    /** Walks from the library to the lyrics and back, with a picture of every page and every change. */
    @Test
    fun coverAndNamesTravelFromTheLibraryToTheLyrics() {
        var back: (() -> Unit)? = null
        val tracks = coveredTracks()
        val state = sampleState(tracks).copy(
            lyricsText = (0..30).joinToString("\n") { "[00:${(it * 6 % 60).toString().padStart(2, '0')}.00]line $it of the song goes here" }
                .lines().mapIndexed { i, l -> "[0${i * 6 / 60}:" + l.drop(4) }.joinToString("\n"),
            lyricsTrackKey = trackKey(tracks.first()),
        )
        screenshot("walk-1-library.png", interact = {
            tap(390f, 600f); step("walk-2")
            tap(300f, 1000f); step("walk-3")
            tap(200f, 500f); step("walk-4")
            repeat(3) { back!!(); step("walk-back-$it") }
            tap(200f, 1610f); step("walk-small")
        }) {
            RelayAppContent(state, sampleActions().copy(onBackActionChanged = { back = it }), initialDestination = RelayDestination(LIBRARY_VIEW))
        }
    }

    @Test
    fun aSettingsPageKeepsTheNameBelowIt() =
        page("flow-settings-page.png", RelayDestination(SETTINGS_VIEW, settingsSubmenu = SettingsSubmenu.PLAYBACK))

    @Test
    fun theSettingsAreAPlainList() = page("flow-settings.png", RelayDestination(SETTINGS_VIEW))

    @Test
    fun aShortPhoneFitsTheWholePlayer() =
        page("flow-playing-short.png", RelayDestination(LIBRARY_VIEW, playerFrom = PlayerEntry.SMALL_PLAYER), width = 720, height = 1280)

    @Test
    fun songsWithoutLyricsOfferToFetchThem() = page("flow-no-lyrics.png", RelayDestination(NOW_PLAYING_VIEW, lyricsOpen = true))

    @Test
    fun sidewaysPagesNameTheOneBelow() =
        page("flow-side-queue.png", RelayDestination(NOW_PLAYING_VIEW, queueOpen = true), width = 1688, height = 780)

    private fun ImageComposeScene.step(name: String) {
        write(settle(192), "$name-moving.png")
        write(settle(), "$name-done.png")
    }

    @Test
    fun aStillBackgroundIsTheSameForEverySong() {
        applyThemePack(null)
        var cover by mutableStateOf(sampleCover("Low Tide").toURI().toString())
        val scene = ImageComposeScene(200, 400, Density(2f)) { RelayBackdrop(cover, { 0.45f }, Modifier.fillMaxSize()) }
        try {
            fun change(): Pair<Int, Int> {
                cover = sampleCover("Low Tide").toURI().toString()
                val before = scene.settle().middle()
                cover = sampleCover("Field Notes").toURI().toString()
                Snapshot.sendApplyNotifications()
                return before to scene.settle(2_400).middle()
            }
            change().let { (before, after) -> assertNotEquals(before, after) }
            applyAppearance(Appearance(background = BackgroundChoice.STILL))
            change().let { (before, after) -> assertEquals(before, after) }
        } finally {
            scene.close()
        }
    }

    private fun Image.middle(): Int = Bitmap.makeFromImage(this).getColor(width / 2, height / 2)
}
