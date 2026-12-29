package dev.relay.music

import androidx.compose.ui.ExperimentalComposeUiApi
import dev.relay.music.model.Playlist
import kotlin.test.Test

/** Hearts and options in the rows of songs, and the playlists they lead to. */
@OptIn(ExperimentalComposeUiApi::class)
class SongListScreensTest : AppScreens() {
    private val liked = state(tracks = List(4) { round -> coveredTracks().map { it.copy(id = "${it.id}-$round") } }.flatten()).let { base ->
        base.copy(
            favoriteTrackKeys = base.tracks.take(5).map(::trackKey).toSet(),
            playlists = listOf(Playlist(1, "Late drives", trackCount = 24), Playlist(2, "Kitchen", trackCount = 1)),
        )
    }

    @Test
    fun look() {
        upright("songs-options", liked, RelayDestination(LIBRARY_VIEW, albumKey = albumGroups(liked.tracks).first().key)) { tap(740f, 850f) }
        upright("songs-library", liked, RelayDestination(LIBRARY_VIEW)) { tap(660f, 180f) }
        upright("playlists", liked, RelayDestination(PLAYLISTS_VIEW))
        upright("playlists-new", liked, RelayDestination(PLAYLISTS_VIEW)) { tap(300f, 600f) }
        upright("playlists-liked", liked, RelayDestination(PLAYLISTS_VIEW, autoList = AutoList.LIKED))
        sideways("playlists-liked-sideways", liked, RelayDestination(PLAYLISTS_VIEW, autoList = AutoList.LIKED))
    }

    @Test
    fun sources() {
        upright("sources", liked, RelayDestination(EXTENSIONS_VIEW))
        upright("sources-repositories", liked, RelayDestination(EXTENSIONS_VIEW)) { tap(500f, 180f) }
    }
}
