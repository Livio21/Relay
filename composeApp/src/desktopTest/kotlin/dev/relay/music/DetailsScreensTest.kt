package dev.relay.music

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import dev.relay.music.model.DetailChoice
import dev.relay.music.model.DetailField
import dev.relay.music.model.MetadataCandidate
import dev.relay.music.model.MetadataFind
import dev.relay.music.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Looking details up: comparing, ticking, applying, changing the words and typing them by hand. */
@OptIn(ExperimentalComposeUiApi::class)
class DetailsScreensTest {
    private val songs = coveredTracks().map { it.copy(title = "03 - ${it.title} (Official Video)", album = null) }
    private val song = songs.first()
    private fun match(track: Track, album: String = "Low Tide", id: String = "a") = MetadataCandidate(
        recordingId = "recording-$id-${track.id}",
        title = track.title.removePrefix("03 - ").removeSuffix(" (Official Video)"),
        artist = track.artist,
        album = album,
        albumArtist = track.artist,
        trackNumber = 3,
        durationMs = track.durationMs,
        artworkUri = songs.last().artworkUri,
        releaseDate = "2019-04-05",
    )

    private val searched = mutableListOf<String>()
    private val applied = mutableListOf<DetailChoice>()
    private val written = mutableListOf<DetailChoice>()
    private var stopped = 0
    private var undone = 0

    private fun page(
        name: String,
        finds: Map<String, MetadataFind>,
        of: List<Track> = listOf(song),
        byHand: Boolean = false,
        fontScale: Float = 1f,
        undo: String? = null,
        inFile: Boolean = false,
        act: ImageComposeScene.() -> Unit = {},
    ) = screenshot("details/$name.png", 780, 1688, { act(); settle() }) {
        CompositionLocalProvider(LocalDensity provides Density(2f, fontScale)) {
        RelayAppContent(
            sampleState(songs).copy(metadataFinds = finds, detailsUndo = undo),
            sampleActions().copy(
                onFindDetails = { found -> searched += found.map(Track::id).toString() },
                onSearchMetadata = { track, title, artist -> searched += "${track.id}: $title / $artist" },
                onApplyDetails = { applied += it },
                onFixSongs = { written += it },
                onStopFindingDetails = { stopped++ },
                onUndoDetails = { undone++ },
            ),
            initialDestination = RelayDestination(LIBRARY_VIEW, detailsOf = of, detailsByHand = byHand, detailsInFile = inFile),
        )
        }
    }

    private fun found(track: Track, sure: Boolean = true, edited: Set<DetailField> = emptySet()) =
        MetadataFind(matches = listOf(match(track), match(track, "Harbor Lights Live", "b")), sure = sure, edited = edited)

    @Test
    fun pictures() {
        page("one", mapOf(trackKey(song) to found(song, edited = setOf(DetailField.TITLE))))
        page("one-large-text", mapOf(trackKey(song) to found(song)), fontScale = 1.6f)
        page("nothing", mapOf(trackKey(song) to MetadataFind()))
        page("problem", mapOf(trackKey(song) to MetadataFind(problem = "MusicBrainz is busy right now. Try again in a moment.")))
        page("searching", mapOf(trackKey(song) to MetadataFind(searching = true)))
        page("by-hand", emptyMap(), byHand = true)
        page("several", mapOf(trackKey(songs[0]) to found(songs[0]), trackKey(songs[1]) to found(songs[1], sure = false), trackKey(songs[2]) to MetadataFind()), of = songs)
        page("undo", emptyMap(), of = emptyList(), undo = "Changed the details of ${song.title}")
        assertTrue(searched.isEmpty(), "Searched without being asked: $searched")
    }

    private fun ImageComposeScene.press(x: Int, y: Int) {
        val at = Offset(x.toFloat(), y.toFloat())
        sendPointerEvent(PointerEventType.Press, at, timeMillis = sceneTimeMs, type = PointerType.Touch)
        repeat(4) { frame() }
        sendPointerEvent(PointerEventType.Release, at, timeMillis = sceneTimeMs, type = PointerType.Touch)
        settle()
    }

    @Test
    fun onlyTickedDetailsAreApplied() {
        val finds = mapOf(trackKey(song) to found(song, edited = setOf(DetailField.TITLE)))
        page("one-applied", finds) { press(390, 1451) }
        // The cover it has and the title typed by hand stay unless they are ticked.
        assertEquals(setOf(DetailField.ALBUM, DetailField.ALBUM_ARTIST, DetailField.TRACK_NUMBER), applied.single().fields)
        applied.clear()
        page("one-title-ticked", finds) { press(700, 1018); press(700, 1141); press(390, 1451) }
        assertEquals(setOf(DetailField.TITLE, DetailField.ALBUM_ARTIST, DetailField.TRACK_NUMBER), applied.single().fields)
        assertTrue(stopped > 0, "The search goes on after its page closed")
    }

    @Test
    fun anAlbumIsAppliedTogetherAndOnlyWhereItIsSure() {
        val finds = mapOf(trackKey(songs[0]) to found(songs[0]), trackKey(songs[1]) to found(songs[1], sure = false), trackKey(songs[2]) to MetadataFind())
        page("several-applied", finds, of = songs) { press(390, 1451) }
        assertEquals(listOf("1"), applied.map { it.track.id })
        applied.clear()
        page("several-both", finds, of = songs) { press(56, 631); press(390, 1451) }
        assertEquals(listOf("1", "2"), applied.map { it.track.id })
        page("several-opened", finds, of = songs) { press(400, 519) }
        assertTrue(searched.isEmpty(), "Opening a song of the list searched again")
    }

    @Test
    fun nothingFoundCanBeSearchedAgainRightThere() {
        page("searched-again", mapOf(trackKey(song) to MetadataFind())) { press(390, 777) }
        page("tried-again", mapOf(trackKey(song) to MetadataFind(problem = "Busy"))) { press(390, 481) }
        assertEquals(List(2) { "1: ${song.title} / ${song.artist}" }, searched)
    }

    @Test
    fun aChangeCanBeTakenBack() {
        page("undone", emptyMap(), of = emptyList(), undo = "Changed the details of 3 songs") { press(700, 1484) }
        assertEquals(1, undone)
    }

    @Test
    fun songFilesAreOnlyWrittenOnceTheirPageIsConfirmed() {
        // The library shows Relay's own details; the page has to show what the file holds.
        val files = songs.map { it.copy(title = "${it.id}-0123456789ab.mp3", artist = "", artworkUri = null) }
        val finds = mapOf(trackKey(files[0]) to found(songs[0]), trackKey(files[1]) to found(songs[1], sure = false), trackKey(files[2]) to MetadataFind())
        page("in-file-one", finds, of = listOf(files[0]), inFile = true)
        page("in-file-several", finds, of = files, inFile = true)
        assertTrue(written.isEmpty())
        page("in-file-written", finds, of = files, inFile = true) { press(390, 1451) }
        assertEquals(listOf(files[0]), written.map { it.track })
        assertTrue(DetailField.COVER in written.single().fields && DetailField.TITLE in written.single().fields)
        assertTrue(applied.isEmpty())
    }
}
