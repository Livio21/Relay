package dev.relay.music

import dev.relay.music.model.Track

internal const val LIBRARY_VIEW = 0
internal const val NOW_PLAYING_VIEW = 1
internal const val PLAYLISTS_VIEW = 2
internal const val INSIGHTS_VIEW = 3
internal const val EXTENSIONS_VIEW = 4
internal const val SETTINGS_VIEW = 5

/** What opened a playing page: the small player it grows out of, or a song on the page below. */
internal enum class PlayerEntry { SMALL_PLAYER, SONG }

/** The submenus that push the player up. All but the first two open by holding their control. */
internal enum class PlayerSheet(val title: String) {
    QUEUE("QUEUE"),
    OPTIONS("PLAYER OPTIONS"),
    COVER("COVER OPTIONS"),
    SONG("ABOUT THIS SONG"),
    COVER_MATERIAL("MATERIAL FOR THIS ALBUM"),
    SHUFFLE("SHUFFLE OPTIONS"),
    REPEAT("REPEAT OPTIONS"),
    PLAYLISTS("ADD TO PLAYLIST"),
    QUEUE_OPTIONS("QUEUE OPTIONS"),
    SLEEP("SLEEP TIMER"),
}

internal data class RelayDestination(
    val view: Int,
    /** Songs whose details are being looked up, or edited by hand when [detailsByHand]. */
    val detailsOf: List<Track> = emptyList(),
    val detailsByHand: Boolean = false,
    /** What is chosen gets written into the song files, and [detailsOf] shows what they hold now. */
    val detailsInFile: Boolean = false,
    val selectedPlaylistId: Long? = null,
    /** A playlist that fills itself, such as the liked songs. */
    val autoList: AutoList? = null,
    val insightsPage: InsightsPage? = null,
    val albumKey: String? = null,
    val artistKey: String? = null,
    val settingsSubmenu: SettingsSubmenu? = null,
    val extensionsSubmenu: ExtensionsSubmenu? = null,
    val extensionsTab: ExtensionsTab = ExtensionsTab.SOURCES,
    val browsedRepositoryId: String? = null,
    val selectedCatalogExtension: CatalogExtension? = null,
    val browsedExtensionId: String? = null,
    /** The page for changing the queue. Looking at the queue is a submenu of the player. */
    val queueOpen: Boolean = false,
    /** Now playing opened over another page. Null on the now playing section itself. */
    val playerFrom: PlayerEntry? = null,
    val playerSheet: PlayerSheet? = null,
    val lyricsOpen: Boolean = false,
    val lyricsEditorOpen: Boolean = false,
    val wallpaperEditorOpen: Boolean = false,
    /** The visualizer on the whole screen. */
    val visualizerOpen: Boolean = false,
    /** Sideways, the player can show the covers instead. Null leaves it to the setting. */
    val coversOpen: Boolean? = null,
) {
    /** A pushed page: it lies on the strip to the right of the page it was opened from. */
    val pageOpen: Boolean
        get() = detailsOf.isNotEmpty() ||
            (view == LIBRARY_VIEW && (albumKey != null || artistKey != null)) ||
            (view == PLAYLISTS_VIEW && (selectedPlaylistId != null || autoList != null)) ||
            (view == INSIGHTS_VIEW && insightsPage != null) ||
            settingsSubmenu != null || extensionsSubmenu != null || queueOpen || playerFrom != null ||
            lyricsOpen || lyricsEditorOpen || wallpaperEditorOpen || visualizerOpen

    /** Covers the whole screen, without the strip and its titles. */
    val fillsScreen: Boolean get() = wallpaperEditorOpen || visualizerOpen

    /** Shows the now playing layout, as its own section or over another page. */
    val showsPlayer: Boolean
        get() = !lyricsOpen && !lyricsEditorOpen && !queueOpen &&
            (playerFrom != null || (view == NOW_PLAYING_VIEW && !pageOpen))

    /** Sideways, the lyrics take the place of the names on the player instead of a page of their own. */
    val isLyrics: Boolean get() = lyricsOpen && !lyricsEditorOpen

    /** Fallback name for a page whose own title is not on screen. */
    val name: String
        get() = when {
            visualizerOpen -> "visualiser"
            lyricsEditorOpen -> "edit lyrics"
            lyricsOpen -> "lyrics"
            queueOpen -> "queue"
            showsPlayer -> "playing"
            detailsOf.isNotEmpty() -> if (detailsByHand) "edit details" else if (detailsInFile) "fix song details" else "find details"
            insightsPage != null -> insightsPage.title
            settingsSubmenu != null -> settingsSubmenu.title
            selectedCatalogExtension != null -> selectedCatalogExtension.entry.name
            extensionsSubmenu != null -> extensionsSubmenu.title
            else -> PAGE_TITLES[view].lowercase()
        }

    fun forView(view: Int) = RelayDestination(view)
}

/**
 * Fields that make a destination a page of its own. Tabs, the player's submenus and the covers
 * change state in place and never create a back entry.
 */
internal fun RelayDestination.pageIdentity(): List<Any?> = listOf(
    view,
    detailsOf.map(::trackKey),
    detailsByHand,
    selectedPlaylistId,
    autoList,
    insightsPage,
    albumKey,
    artistKey,
    settingsSubmenu,
    extensionsSubmenu,
    browsedRepositoryId,
    selectedCatalogExtension?.let { it.repository.id to it.entry.id },
    browsedExtensionId,
    queueOpen,
    playerFrom != null,
    lyricsOpen,
    lyricsEditorOpen,
    wallpaperEditorOpen,
    visualizerOpen,
)

private const val MAX_RELAY_BACK_STACK = 64

/** The pages that are open, from the section root to the one in view. */
internal data class RelayNavigationState(
    val destination: RelayDestination = RelayDestination(NOW_PLAYING_VIEW),
    val backStack: List<RelayDestination> = if (destination.pageOpen) listOf(RelayDestination(destination.view)) else emptyList(),
) {
    val pages: List<RelayDestination> get() = backStack + destination
    val root: RelayDestination get() = backStack.firstOrNull() ?: destination

    val canGoBack: Boolean
        get() = backStack.isNotEmpty() || destination.playerSheet != null || destination.coversOpen == true

    /**
     * Opens [next]: a page that is already open is returned to, a new page goes on top, another
     * section starts again from its root, and everything else changes the page in place.
     */
    fun open(next: RelayDestination): RelayNavigationState {
        val same = pages.indexOfLast { it.pageIdentity() == next.pageIdentity() || (it.showsPlayer && next.showsPlayer) }
        return when {
            same == pages.lastIndex -> copy(destination = next.copy(playerFrom = destination.playerFrom))
            same >= 0 -> RelayNavigationState(
                if (next.showsPlayer) pages[same].copy(coversOpen = next.coversOpen, playerSheet = next.playerSheet) else pages[same],
                pages.take(same),
            )
            next.pageOpen -> RelayNavigationState(
                destination = next.copy(playerSheet = null),
                // Editing the queue goes back to the submenu it was opened from.
                // Keeps the root: every other page can be opened again from it.
                backStack = (backStack + if (next.queueOpen) destination else destination.copy(playerSheet = null)).let {
                    if (it.size > MAX_RELAY_BACK_STACK) listOf(it.first()) + it.takeLast(MAX_RELAY_BACK_STACK - 1) else it
                },
            )
            else -> RelayNavigationState(next)
        }
    }

    /** One back press: closes the submenu or the covers, or leaves the page on top. */
    fun back(): RelayNavigationState? = when {
        destination.playerSheet != null -> copy(destination = destination.copy(playerSheet = null))
        destination.coversOpen == true -> copy(destination = destination.copy(coversOpen = false))
        backStack.isNotEmpty() -> RelayNavigationState(backStack.last(), backStack.dropLast(1))
        else -> null
    }
}
