package dev.relay.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import dev.relay.music.extension.ExtensionSourceResults
import dev.relay.music.extension.SourceAnswer
import dev.relay.music.extension.SourceBrowseRequest
import dev.relay.music.extension.SourceListing
import dev.relay.music.extension.SourceState
import dev.relay.music.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals

/** One search over all sources: how it looks, and how often it asks them. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class SourceSearchScreenTest : AppScreens() {
    private val asked = mutableListOf<SourceBrowseRequest>()

    private val results = listOf(
        ExtensionSourceResults("radio", "Night radio", List(9) { song("radio", it, if (it == 0) "Slow lights" else "Slow lights, part ${it + 1}") }, hasNextPage = true),
        ExtensionSourceResults("archive", "Open archive", listOf(song("archive", 0, "Slow Lights"), song("archive", 1, "Other lights")), listings = listOf(SourceListing("new", "New"), SourceListing("top", "Most played"))),
    )
    private val answers = listOf(
        SourceAnswer("radio", "Night radio", SourceState.DONE),
        SourceAnswer("archive", "Open archive", SourceState.DONE),
        SourceAnswer("slow", "Slow station", SourceState.SEARCHING),
        SourceAnswer("club", "Club", SourceState.SIGN_IN, "Sign in to Club to search it."),
    )

    private fun song(source: String, n: Int, title: String) =
        Track(id = "$n", title = title, artist = "Night Signal", album = "Slow Lights", durationMs = 180_000L + n * 20_000, sourceId = "extension:$source:main", playbackUri = "")

    /** Opens the page and does [act]; the sources give [found] once they are asked. */
    private fun page(
        name: String,
        found: List<ExtensionSourceResults> = results,
        said: List<SourceAnswer> = answers,
        width: Int = 780,
        height: Int = 1688,
        act: ImageComposeScene.() -> Unit,
    ) {
        var shown by mutableStateOf(state())
        val actions = sampleActions().copy(onSearchExtensionSources = {
            asked += it
            shown = shown.copy(extensionSourceResults = found, sourceAnswers = said)
        })
        val page = RelayDestination(EXTENSIONS_VIEW, extensionsSubmenu = ExtensionsSubmenu.SOURCE_SEARCH)
        screenshot("$name.png", width, height, act) { RelayAppContent(shown, actions, initialDestination = page) }
    }

    private fun ImageComposeScene.press(x: Float, y: Float) {
        tap(x, y)
        settle(400)
    }

    private fun ImageComposeScene.write(words: String) {
        press(200f, FIELD_Y)
        for (letter in words) {
            // Text comes to a field as what the window system says was typed.
            val typed = java.awt.event.KeyEvent(java.awt.Container(), java.awt.event.KeyEvent.KEY_TYPED, 0, 0, 0, letter)
            sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, letter.code, nativeEvent = typed))
            settle(64)
        }
    }

    private fun ImageComposeScene.key(key: Key) {
        sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
        sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
        settle(64)
    }

    @Test
    fun onlyASearchAsksTheSources() = page("source-search") {
        write("slow lights")
        settle(600)
        assertEquals(emptyList(), asked, "opening and typing ask nobody")
        key(Key.Enter)
        settle(400)
        assertEquals(listOf("slow lights"), asked.map { it.query })
        press(ARTIST_X, CHIPS_Y)
        assertEquals(listOf("ALL", "ARTIST"), asked.map { it.field.name })
        press(EVERYTHING_X, CHIPS_Y)
        assertEquals(3, asked.size)
        write(" live")
        settle(600)
        assertEquals(3, asked.size, "typing on asks nobody")
    }

    @Test
    fun aSourcesTabAsksNobody() = page("source-search-one", said = answers.map { it.copy(state = SourceState.DONE, message = null) }) {
        write("slow")
        press(BUTTON_X, FIELD_Y)
        press(500f, TABS_Y)
        assertEquals(1, asked.size)
    }

    @Test
    fun browsing() = page("source-search-browse") {
        press(160f, 650f)
        assertEquals(listOf(""), asked.map { it.query })
    }

    @Test
    fun start() = page("source-search-start") {}

    @Test
    fun failed() = page("source-search-failed", emptyList(), listOf(SourceAnswer("slow", "Slow station", SourceState.FAILED, "Slow station got too many requests. Relay can ask it again in 2 minutes."))) {
        write("slow")
        press(BUTTON_X, FIELD_Y)
    }

    @Test
    fun sideways() = page("source-search-sideways", width = 1600, height = 720) {
        press(160f, 570f)
    }

    private companion object {
        const val FIELD_Y = 1476f
        const val BUTTON_X = 660f
        const val TABS_Y = 1390f
        const val CHIPS_Y = 469f
        const val EVERYTHING_X = 126f
        const val ARTIST_X = 414f
    }
}
