package dev.relay.music

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import dev.relay.music.model.SongFact
import dev.relay.music.model.SongInfo
import dev.relay.music.settings.Appearance
import java.io.File
import kotlin.test.Test

/** Pictures of the tab strip over dark and pale covers, and of what is known about a song. */
class StripScreensTest : AppScreens() {
    /** Enough albums to fill the page behind the strip. RELAY_COVERS names a folder with real covers to look at. */
    private fun many(pale: Boolean) = System.getenv("RELAY_COVERS").let { own ->
        val real = own?.let { File(it).listFiles { file -> file.extension == "png" }?.sorted() }.orEmpty()
        List(24) { n ->
            val album = "Album $n"
            val cover = real.getOrNull(n % maxOf(real.size, 1))?.takeIf { !pale } ?: sampleCover(album, pale)
            sampleTracks[n % 3].copy(id = "m$n", album = album, title = "Song $n", artworkUri = cover.toURI().toString())
        }
    }

    private fun library(name: String, pale: Boolean = false, still: Boolean = false, interact: ImageComposeScene.() -> Unit = {}) {
        val tracks = many(pale)
        upright("strip/$name", state(appearance = Appearance(reducedMotion = still)).copy(tracks = tracks), RelayDestination(LIBRARY_VIEW), interact = interact)
    }

    @Test
    fun overCovers() = library("covers")

    /** What scrolls goes on behind the title, on a section and on an opened page. */
    @Test
    fun behindTheTitle() {
        val up: ImageComposeScene.() -> Unit = { swipe(Offset(390f, 1200f), Offset(390f, 760f), 400) }
        library("title", interact = up)
        library("title-pale", pale = true, interact = up)
        val tracks = many(pale = false)
        val album = albumGroups(tracks.map { it.copy(album = "One album", albumArtist = "Someone") })
        val songs = album.single().tracks
        upright("strip/title-album", state(tracks = songs), RelayDestination(LIBRARY_VIEW, albumKey = album.single().key), interact = up)
        upright("strip/title-settings", state(tracks = tracks), RelayDestination(SETTINGS_VIEW, settingsSubmenu = SettingsSubmenu.PLAYBACK), interact = up)
    }

    @Test
    fun overPaleCovers() = library("pale", pale = true)

    @Test
    fun withoutMovement() = library("still", pale = true, still = true)

    @Test
    fun searching() = library("search") { tap(627f, 1478f) }

    @Test
    fun sidewaysTheControlsStayInThePage() = sideways("strip/sideways", state(tracks = many(pale = false)), RelayDestination(LIBRARY_VIEW))

    @Test
    fun aboutTheSong() {
        val song = coveredTracks().map { it.copy(releaseDate = "2019", trackNumber = 3) }
        val known = SongInfo(
            credits = listOf(SongFact("written by", "Ana Berg, Tom Field"), SongFact("producer", "Kai Holm"), SongFact("mastered by", "Lena Ost")),
            about = listOf(SongFact("genre", "Folk"), SongFact("file", "FLAC, 24 bit, 96 kHz")),
            lookedUp = true,
        )
        val sheet = playing.copy(playerSheet = PlayerSheet.SONG)
        upright("strip/song-known", state(tracks = song).copy(songInfo = mapOf("1" to known)), sheet)
        upright("strip/song-unknown", state().copy(songInfo = mapOf("1" to SongInfo())), sheet)
    }
}
