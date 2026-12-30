package dev.relay.music

import androidx.compose.ui.ExperimentalComposeUiApi
import dev.relay.music.extension.ApiRange
import dev.relay.music.extension.ExtensionCatalogEntry
import dev.relay.music.extension.ExtensionKind
import dev.relay.music.extension.RepositoryDescriptor
import dev.relay.music.extension.RepositoryLookup
import dev.relay.music.model.Playlist
import dev.relay.music.model.Track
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

    @Test
    fun addingARepository() {
        val repository = RepositoryDescriptor("night-radio", "Night radio", "https://radio.example.org/index.json", "A".repeat(120))
        val sources = List(8) { n ->
            ExtensionCatalogEntry(
                "station-$n", "Station ${n + 1}", "1.0", ExtensionKind.SOURCE, ApiRange(1, 1),
                "https://radio.example.org/$n.apk", "0".repeat(64), 1_000L, emptySet(),
            )
        }
        val page = RelayDestination(EXTENSIONS_VIEW, extensionsSubmenu = ExtensionsSubmenu.REPOSITORIES)
        fun with(lookup: RepositoryLookup?) = liked.copy(repositoryLookup = lookup)
        upright("repository-add", with(null), page)
        upright("repository-found", with(RepositoryLookup("night/radio", repository = repository, extensions = sources)), page)
        upright("repository-problem", with(RepositoryLookup("night/radoi", problem = "No Relay repository was found there. Check the name or the address.")), page)
        val changed = with(RepositoryLookup("night/radio", repository = repository.copy(signingPublicKey = "B".repeat(120)), extensions = sources))
        upright("repository-key-changed", changed.copy(settings = changed.settings.copy(trustedRepositories = listOf(repository))), page)
    }
}
