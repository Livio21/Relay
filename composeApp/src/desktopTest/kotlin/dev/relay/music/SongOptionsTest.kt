package dev.relay.music

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import dev.relay.music.model.Playlist
import dev.relay.music.model.Track
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.LibraryDensity
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The choices for a song, an album and a selection, opened and pressed the way a finger does it. */
@OptIn(ExperimentalComposeUiApi::class)
class SongOptionsTest {
    @AfterTest
    fun reset() = showPlainly(Appearance())

    private val deleted = mutableListOf<List<Track>>()
    private val added = mutableListOf<Pair<Long, List<String>>>()

    private fun library(name: String, view: Int = LIBRARY_VIEW, albumKey: String? = null, act: ImageComposeScene.() -> Unit = {}) {
        val sample = sampleState(coveredTracks())
        val state = sample.copy(
            playlists = listOf(Playlist(1, "Evening", 12), Playlist(2, "Running", 30)),
            settings = sample.settings.copy(appearance = Appearance(libraryView = LibraryDensity.THREE)),
        )
        showPlainly(state.settings.appearance)
        screenshot("songs/$name.png", 780, 1688, { act(); settle() }) {
            RelayAppContent(state, sampleActions().copy(onDeleteTracks = { deleted += it }, onAddToPlaylist = { id, songs -> added += id to songs.map(Track::id) }), initialDestination = RelayDestination(view, albumKey = albumKey))
        }
    }

    private fun ImageComposeScene.press(x: Int, y: Int, ms: Int = 64) {
        val at = Offset(x.toFloat(), y.toFloat())
        sendPointerEvent(PointerEventType.Press, at, timeMillis = sceneTimeMs, type = PointerType.Touch)
        repeat(ms / 16) { frame() }
        sendPointerEvent(PointerEventType.Release, at, timeMillis = sceneTimeMs, type = PointerType.Touch)
        settle()
    }

    /** Opens the tracks and the first song's "organize" choices. */
    private fun ImageComposeScene.organizeFirst() { press(60, 1485); press(728, 204); press(280, 324) }

    @Test
    fun deletingASongAsksFirst() {
        library("track-delete") { organizeFirst(); press(280, 899) }
        assertEquals(emptyList(), deleted, "Deleted without asking")
        library("track-kept") { organizeFirst(); press(280, 899); press(200, 486) }
        assertEquals(emptyList(), deleted, "Keep deleted it")
        library("track-deleted") { organizeFirst(); press(280, 899); press(585, 486) }
        assertEquals(listOf(listOf("3")), deleted.map { it.map(Track::id) })
    }

    @Test
    fun aSelectionIsDeletedTogether() {
        library("selection-deleted") { organizeFirst(); press(280, 420); press(300, 349); press(600, 1384); press(330, 1090); press(280, 1286); press(585, 1272) }
        assertEquals(listOf(setOf("2", "3")), deleted.map { songs -> songs.mapTo(mutableSetOf(), Track::id) })
    }

    @Test
    fun holdingAnAlbumDeletesAllOfIt() {
        library("album-delete") { press(330, 206, 700); press(330, 1163); press(280, 1474) }
        assertEquals(emptyList(), deleted, "Deleted without asking")
        library("album-held") { press(330, 206, 700) }
        library("album-deleted") { press(330, 206, 700); press(330, 1163); press(280, 1474); press(585, 1420) }
        assertEquals(listOf(setOf("1", "2")), deleted.map { songs -> songs.mapTo(mutableSetOf(), Track::id) })
    }

    @Test
    fun holdingAHeartPicksAPlaylist() {
        library("heart-held") { press(60, 1485); press(630, 204, 700) }
        library("heart-added") { press(60, 1485); press(630, 204, 700); press(300, 391) }
        assertEquals(listOf(1L to listOf("3")), added)
    }
}
