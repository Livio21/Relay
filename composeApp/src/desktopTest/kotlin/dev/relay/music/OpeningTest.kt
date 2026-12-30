package dev.relay.music

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import dev.relay.music.playback.PlaybackState
import kotlin.test.Test
import kotlin.test.assertTrue

/** What is on the screen before Relay has read what it was left with. */
@OptIn(ExperimentalComposeUiApi::class)
class OpeningTest : AppScreens() {
    private fun words(page: RelayDestination, library: LibraryUiState) = shown(state(tracks = emptyList()).copy(library = library, playback = PlaybackState()), page)

    /** Whether the middle of the page, away from its title and its buttons, has anything on it. */
    private fun shown(state: RelayAppState, page: RelayDestination): Boolean {
        val scene = ImageComposeScene(780, 1688, Density(2f), SceneThread) { RelayAppContent(state, sampleActions(), initialDestination = page) }
        try {
            val image = scene.settle(640)
            val pixels = org.jetbrains.skia.Bitmap().apply { allocN32Pixels(image.width, image.height); image.readPixels(this) }
            return (500 until 1200 step 2).any { y -> (60 until 720 step 2).any { x -> (pixels.getColor(x, y) shr 8 and 0xFF) > 0x70 } }
        } finally {
            scene.close()
        }
    }

    @Test
    fun aFolderIsAskedForOnlyWhenThereIsNone() {
        val library = RelayDestination(LIBRARY_VIEW)
        assertTrue(words(library, LibraryUiState.StorageRequired), "the folder message is missing")
        assertTrue(!words(library, LibraryUiState.Loading), "something is said before the folder is known")
        assertTrue(!words(RelayDestination(NOW_PLAYING_VIEW), LibraryUiState.Loading), "an empty player is shown before the last song is known")
    }
}
