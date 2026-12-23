package dev.relay.music

import dev.relay.music.ui.CoverAccent
import dev.relay.music.settings.LandscapeChoice
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.staticCompositionLocalOf
import dev.relay.music.player.PressPoint
import dev.relay.music.model.artistPictureKey
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import org.jetbrains.compose.resources.Font
import relay.composeapp.generated.resources.Res
import relay.composeapp.generated.resources.inter_variable
import dev.relay.music.model.metadataHealth
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import dev.relay.music.model.Track
import dev.relay.music.model.recentlyPlayedTracks
import dev.relay.music.model.MetadataHealth
import dev.relay.music.settings.activeShuffleProfile
import dev.relay.music.wallpaper.WallpaperEditorScreen
import dev.relay.music.wallpaper.WallpaperMoment
import dev.relay.music.wallpaper.formatClock
import dev.relay.music.ui.RelayFonts
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.RelayTheme
import dev.relay.music.ui.TintPlace
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.LocalPlayerParallax
import dev.relay.music.ui.pagerParallaxOffset
import dev.relay.music.ui.rememberRelayReduceMotion

sealed interface LibraryUiState {
    data object Ready : LibraryUiState
    data object StorageRequired : LibraryUiState
    data class Error(val message: String) : LibraryUiState
}

/** Relay in the space it is given. The one place that decides between the upright and the sideways arrangement. */
@Composable
internal fun RelayAppContent(
    state: RelayAppState,
    actions: RelayAppActions,
    modifier: Modifier = Modifier,
    initialView: Int = NOW_PLAYING_VIEW,
    initialDestination: RelayDestination? = null,
) = BoxWithConstraints(modifier.fillMaxSize()) {
    CompositionLocalProvider(LocalLandscape provides (maxWidth > maxHeight && maxWidth >= 600.dp)) {
        RelayPages(state, actions, initialDestination ?: RelayDestination(initialView))
    }
}

@Composable
private fun RelayPages(state: RelayAppState, actions: RelayAppActions, initialDestination: RelayDestination) {
    val thin = Font(Res.font.inter_variable, FontWeight.Thin, variationSettings = FontVariation.Settings(FontVariation.weight(100)))
    val extraLight = Font(Res.font.inter_variable, FontWeight.ExtraLight, variationSettings = FontVariation.Settings(FontVariation.weight(200)))
    val light = Font(Res.font.inter_variable, FontWeight.Light, variationSettings = FontVariation.Settings(FontVariation.weight(300)))
    val normal = Font(Res.font.inter_variable, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400)))
    val medium = Font(Res.font.inter_variable, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500)))
    val semiBold = Font(Res.font.inter_variable, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600)))
    val bold = Font(Res.font.inter_variable, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700)))
    val extraBold = Font(Res.font.inter_variable, FontWeight.ExtraBold, variationSettings = FontVariation.Settings(FontVariation.weight(800)))
    val black = Font(Res.font.inter_variable, FontWeight.Black, variationSettings = FontVariation.Settings(FontVariation.weight(900)))
    val inter = remember(thin, extraLight, light, normal, medium, semiBold, bold, extraBold, black) {
        FontFamily(thin, extraLight, light, normal, medium, semiBold, bold, extraBold, black)
    }
    SideEffect { if (RelayFonts.sans !== inter) RelayFonts.sans = inter }
    var navigation by remember {
        mutableStateOf(
            RelayNavigationState(initialDestination),
        )
    }
    val destination = navigation.destination
    val pages = navigation.pages
    val landscape = LocalLandscape.current
    // Sideways the lyrics are part of the player page below them, not a page of their own.
    fun List<RelayDestination>.onStrip() = if (landscape) {
        filterIndexed { index, page -> !(page.isLyrics && getOrNull(index - 1)?.showsPlayer == true) }
    } else {
        this
    }
    val stripPages = pages.onStrip()
    val depth = stripPages.lastIndex
    var libraryQuery by remember { mutableStateOf("") }
    var librarySort by remember { mutableStateOf(LibrarySort.TITLE) }
    var libraryBrowse by remember { mutableStateOf(LibraryBrowseMode.ALBUMS) }
    var sectionMenuOpen by remember { mutableStateOf(false) }
    // Keyed so playback position ticks and other unrelated recompositions never re-sort the library.
    val visibleTracks = remember(state.tracks, state.trackFlags) {
        libraryView(state.tracks, state.trackFlags)
    }
    val listedTracks = remember(state.tracks, state.trackFlags, libraryQuery, librarySort) {
        libraryView(state.tracks, state.trackFlags, libraryQuery, librarySort)
    }
    val likedTracks = remember(listedTracks, state.favoriteTrackKeys) {
        likedTracks(listedTracks, state.favoriteTrackKeys)
    }
    val allAlbums = remember(visibleTracks) { albumGroups(visibleTracks) }
    val allArtists = remember(visibleTracks) { artistGroups(visibleTracks) }
    val listedAlbums = remember(allAlbums, libraryQuery) { filterAlbums(allAlbums, libraryQuery) }
    val listedArtists = remember(allArtists, libraryQuery) { filterArtists(allArtists, libraryQuery) }
    val recentTracks = remember(state.listeningEvents, visibleTracks) {
        recentlyPlayedTracks(state.listeningEvents, visibleTracks)
    }
    val playingAlbumKey = remember(state.playback.currentTrack, allAlbums) {
        val playingKey = state.playback.currentTrack?.let(::trackKey) ?: return@remember null
        allAlbums.firstOrNull { album -> album.tracks.any { trackKey(it) == playingKey } }?.key
    }
    val tracksNeedingMetadata = remember(visibleTracks, state.metadataIgnoredTrackKeys) {
        visibleTracks.filter {
            it.metadataHealth() == MetadataHealth.NEEDS_REVIEW && trackKey(it) !in state.metadataIgnoredTrackKeys
        }
    }
    val pagerStartPage = PAGER_START_PAGE + pagerPageDelta(NOW_PLAYING_VIEW, navigation.root.view)
    val pagerState = rememberPagerState(initialPage = pagerStartPage) { Int.MAX_VALUE }
    val navigationScope = rememberCoroutineScope()
    val currentView = pagerState.currentPage % PAGE_TITLES.size
    var pagerTarget by remember { mutableStateOf<Int?>(null) }
    val reduceMotion = rememberRelayReduceMotion() || RelayPresentation.reducedMotion
    val flow = remember { PageFlow(depth, navigationScope) }
    val pageStates = rememberSaveableStateHolder()
    remember(landscape) { flow.jumpTo(depth) }
    fun movePagerTo(view: Int, animated: Boolean) {
        val delta = pagerPageDelta(currentView, view)
        if (delta != 0) {
            pagerTarget = view
            navigationScope.launch {
                try {
                    val page = pagerState.currentPage + delta
                    if (animated) pagerState.animateScrollToPage(page) else pagerState.scrollToPage(page)
                } finally {
                    if (pagerTarget == view) pagerTarget = null
                }
            }
        }
    }
    fun show(after: RelayNavigationState) {
        val before = navigation
        navigation = after
        flow.follow(before.pages.onStrip(), after.pages.onStrip(), still = reduceMotion)
        // Under an open page the sections change out of sight, so there is nothing to animate.
        movePagerTo(after.root.view, animated = before.backStack.isEmpty() && !reduceMotion)
    }
    fun navigateTo(next: RelayDestination) {
        sectionMenuOpen = false
        if (next != navigation.destination) show(navigation.open(next))
    }
    fun goBack() {
        navigation.back()?.let(::show)
    }
    fun playTracks(tracks: List<Track>, startIndex: Int) {
        if (tracks.isEmpty()) return
        val index = startIndex.coerceIn(0, tracks.lastIndex)
        val play = actions.onPlayTracks
        if (play != null) play(tracks, index) else tracks.getOrNull(index)?.let(actions.onTrackSelected)
    }
    // Upright there are no covers to browse, and the next turn starts from the setting again.
    LaunchedEffect(landscape) {
        if (!landscape) navigation = navigation.copy(
            destination = navigation.destination.copy(coversOpen = null),
            backStack = navigation.backStack.map { it.copy(coversOpen = null) },
        )
    }
    LaunchedEffect(pagerState.isScrollInProgress, currentView, pagerTarget) {
        if (pagerTarget == null && !pagerState.isScrollInProgress && navigation.backStack.isEmpty() && currentView != destination.view) {
            navigateTo(destination.forView(currentView))
        }
    }
    // A repository link handed to Relay from outside opens the importer, but never trusts it:
    // the descriptor and its signing key still have to be reviewed and accepted by hand.
    CoverAccent(state.playback.currentTrack?.artworkUri)
    val wantedPicture = state.playback.currentTrack?.artistPictureKey().takeIf { state.settings.appearance.artistPicture }
    LaunchedEffect(wantedPicture) { wantedPicture?.let(actions.onFindArtistPicture) }
    LaunchedEffect(state.openRepositoryImportVersion) {
        if (state.openRepositoryImportVersion > 0L) {
            navigateTo(
                RelayDestination(
                    view = EXTENSIONS_VIEW,
                    extensionsSubmenu = ExtensionsSubmenu.REPOSITORIES,
                ),
            )
        }
    }
    SideEffect {
        actions.onBackActionChanged(
            when {
                sectionMenuOpen -> ({ sectionMenuOpen = false })
                navigation.canGoBack -> ::goBack
                else -> null
            },
        )
    }

    val ambientParallax = remember(pagerState, reduceMotion) {
        { if (reduceMotion) 0f else pagerState.currentPageOffsetFraction }
    }
    // The first page's colour follows its section, every other page's follows the strip.
    val rootTint by animateFloatAsState(
        (if (currentView == NOW_PLAYING_VIEW) TintPlace.PLAYING else TintPlace.LIBRARY).strength(RelayPresentation.tintStrength),
        tween(520),
        label = "tint",
    )
    fun tintOf(index: Int): Float {
        val page = flow.shown.getOrNull(index)
        return when {
            page == null || index == 0 -> rootTint
            page.lyricsOpen -> TintPlace.LYRICS.strength(RelayPresentation.tintStrength)
            page.showsPlayer -> TintPlace.PLAYING.strength(RelayPresentation.tintStrength)
            else -> TintPlace.LIBRARY.strength(RelayPresentation.tintStrength)
        }
    }
    RelayTheme(
        backgroundArtworkUri = state.playback.currentTrack?.artworkUri,
        backgroundParallax = ambientParallax,
        backgroundStrength = { flow.blend(::tintOf) },
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        if (destination.wallpaperEditorOpen) {
            WallpaperEditorScreen(
                initial = state.settings.wallpaperPreset,
                track = state.playback.currentTrack,
                positionMs = state.playback.positionMs,
                durationMs = state.playback.durationMs,
                clock = formatClock(state.nowEpochMs + state.utcOffsetMs),
                onSave = { preset ->
                    actions.onWallpaperSettingsChange?.invoke(state.settings.copy(wallpaperPreset = preset))
                    goBack()
                },
                onCancel = ::goBack,
                modifier = Modifier.fillMaxSize(),
            )
            return@BoxWithConstraints
        }
        val density = LocalDensity.current
        val topInset = with(density) { WindowInsets.safeDrawing.getTop(this).toDp() }
        // Sideways the player fills the screen, without a heading.
        fun playerOnly(page: RelayDestination) = landscape && page.showsPlayer
        val coversFirst = state.settings.appearance.landscape == LandscapeChoice.COVER_FLOW
        fun showsCovers(page: RelayDestination) = playerOnly(page) && (page.coversOpen ?: coversFirst) && !destination.isLyrics
        fun openPlayer() = navigateTo(
            destination.copy(playerFrom = PlayerEntry.SMALL_PLAYER, queueOpen = false, lyricsOpen = false, lyricsEditorOpen = false),
        )
        fun playerFor(page: RelayDestination): PlayerFunctions {
            val track = state.playback.currentTrack
            val lyrics = state.lyricsText.takeIf { track?.let(::trackKey) == state.lyricsTrackKey }
            return PlayerFunctions(
                playback = state.playback,
                favourite = track?.let(::trackKey) in state.favoriteTrackKeys,
                lyricsOpen = page.lyricsOpen,
                optionsOpen = page.playerOptionsOpen,
                lyricsText = lyrics,
                lyricsMessage = state.lyricsMessage,
                artistPicture = track?.takeIf { state.settings.appearance.artistPicture }
                    ?.let { state.artistPictures[it.artistPictureKey()]?.uri ?: it.artworkUri },
                options = PlayerOptions(
                    shuffleProfileName = state.settings.activeShuffleProfile().name,
                    sleepTimer = state.sleepTimer,
                    onShuffleEnabledChange = actions.onShuffleEnabledChange,
                    onRepeatModeChange = actions.onRepeatModeChange,
                    onReshuffle = actions.onShuffleQueue,
                    onOpenShuffleSettings = {
                        navigateTo(RelayDestination(SETTINGS_VIEW, settingsSubmenu = SettingsSubmenu.PLAYBACK))
                    },
                    onEditLyrics = track?.let { { navigateTo(page.copy(lyricsEditorOpen = true)) } },
                    onFetchLyrics = actions.onFetchLyrics,
                    onImportLyricsFile = actions.onImportLyricsFile,
                    onExportLyricsFile = actions.onExportLyricsFile,
                    onSelectSleepTimer = actions.onSelectSleepTimer,
                ),
                presses = mapOf<PressPoint, () -> Unit>(
                    PressPoint.PLAY_PAUSE to actions.onPlayPause,
                    PressPoint.PLAY to { if (!state.playback.isPlaying) actions.onPlayPause() },
                    PressPoint.PAUSE to { if (state.playback.isPlaying) actions.onPlayPause() },
                    PressPoint.PREVIOUS to actions.onPrevious,
                    PressPoint.NEXT to actions.onNext,
                    PressPoint.SHUFFLE to { actions.onShuffleEnabledChange(!state.playback.shuffleEnabled) },
                    PressPoint.REPEAT to { actions.onRepeatModeChange(state.playback.repeatMode.next()) },
                    PressPoint.FAVOURITE to { track?.let(actions.onFavoriteToggle) },
                    PressPoint.LYRICS to { if (page.lyricsOpen) goBack() else navigateTo(page.copy(lyricsOpen = true, playerOptionsOpen = false)) },
                    PressPoint.COVERS to { navigateTo(page.copy(lyricsOpen = false, playerOptionsOpen = false, coversOpen = true)) },
                    PressPoint.QUEUE to { navigateTo(page.copy(queueOpen = true, lyricsOpen = false, playerOptionsOpen = false)) },
                    PressPoint.OPTIONS to { navigateTo(page.copy(playerOptionsOpen = !page.playerOptionsOpen)) },
                    PressPoint.BACK to ::goBack,
                ).filterKeys {
                    when (it) {
                        PressPoint.COVERS -> landscape
                        PressPoint.BACK -> page.playerFrom != null || page.isLyrics
                        else -> true
                    }
                },
                onSeekTo = actions.onSeekTo,
                onLoadLyrics = actions.onLoadLyrics,
                volume = state.volume,
                onVolumeStep = actions.onVolumeStep,
            )
        }
        val playerPage: @Composable (RelayDestination) -> Unit = { page ->
            val lyricsPage = pages.lastOrNull { it.isLyrics }.takeIf { landscape }
            if (showsCovers(page)) {
                val playingQueue = state.playback.queue
                val browseTracks = playingQueue.ifEmpty { listedTracks }
                val playing = if (playingQueue.isEmpty()) {
                    val playingKey = state.playback.currentTrack?.let(::trackKey)
                    browseTracks.indexOfFirst { trackKey(it) == playingKey }
                } else {
                    state.playback.currentIndex
                }
                val close = { navigateTo(page.copy(coversOpen = false)) }
                CoverFlow(
                    tracks = browseTracks,
                    selectedIndex = playing,
                    onPlay = { index ->
                        when {
                            index == playing -> Unit
                            playingQueue.isEmpty() -> browseTracks.getOrNull(index)?.let(actions.onTrackSelected)
                            else -> actions.onPlayQueueIndex(index)
                        }
                        close()
                    },
                    onBack = close,
                )
            } else if (lyricsPage != null) {
                LyricsPage(playerFor(lyricsPage))
            } else {
                PlayingScreen(playerFor(page))
            }
        }
        val section: @Composable (RelayDestination) -> Unit = { page ->
            when (page.view) {
                0 -> when (state.library) {
                LibraryUiState.StorageRequired -> LibraryMessage(
                    message = "Choose a Relay folder before indexing music.",
                    actionLabel = "CHOOSE FOLDER",
                    onAction = actions.onChooseStorageRoot,
                )
                is LibraryUiState.Error -> LibraryMessage(
                    message = state.library.message,
                    actionLabel = "TRY AGAIN",
                    onAction = actions.onRetry,
                )

                LibraryUiState.Ready -> if (state.tracks.isEmpty()) {
                    EmptyLibrary()
                } else {
                    if (page.reviewTrack == null) {
                        val openAlbum = page.albumKey?.let { key -> allAlbums.firstOrNull { it.key == key } }
                        val openArtist = page.artistKey?.let { key -> allArtists.firstOrNull { it.key == key } }
                        when {
                            openAlbum != null -> AlbumDetail(
                                album = openAlbum,
                                playbackState = state.playback,
                                favoriteTrackKeys = state.favoriteTrackKeys,
                                trackFlags = state.trackFlags,
                                playlists = state.playlists,
                                onPlay = { playTracks(openAlbum.tracks, 0) },
                                onOpenTrack = { index ->
                                    playTracks(openAlbum.tracks, index)
                                    navigateTo(page.copy(playerFrom = PlayerEntry.SONG))
                                },
                                onFavoriteToggle = actions.onFavoriteToggle,
                                onTrackFlagsChange = actions.onTrackFlagsChange,
                                onMetadataReview = { navigateTo(page.copy(view = LIBRARY_VIEW, reviewTrack = it)) },
                                onAddToPlaylist = actions.onAddToPlaylist,
                                onCreateAndAddToPlaylist = actions.onCreateAndAddToPlaylist,
                                onPlayNext = actions.onPlayNext,
                                onEnqueue = actions.onEnqueue,
                            )
                            openArtist != null -> ArtistDetail(
                                artist = openArtist,
                                picture = state.artistPictures[openArtist.pictureKey()].takeIf { state.settings.appearance.artistPicture },
                                onFindPicture = actions.onFindArtistPicture.takeIf { state.settings.appearance.artistPicture },
                                onOpenPicturePage = actions.onOpenExternalUrl,
                                playbackState = state.playback,
                                favoriteTrackKeys = state.favoriteTrackKeys,
                                trackFlags = state.trackFlags,
                                playlists = state.playlists,
                                onPlayIndex = { index -> playTracks(openArtist.tracks, index) },
                                onOpenAlbum = { album ->
                                    navigateTo(page.copy(view = LIBRARY_VIEW, artistKey = null, albumKey = album.key))
                                },
                                onFavoriteToggle = actions.onFavoriteToggle,
                                onTrackFlagsChange = actions.onTrackFlagsChange,
                                onMetadataReview = { navigateTo(page.copy(view = LIBRARY_VIEW, reviewTrack = it)) },
                                onAddToPlaylist = actions.onAddToPlaylist,
                                onCreateAndAddToPlaylist = actions.onCreateAndAddToPlaylist,
                                onPlayNext = actions.onPlayNext,
                                onEnqueue = actions.onEnqueue,
                            )
                            else -> Column(modifier = Modifier.fillMaxSize()) {
                                if (tracksNeedingMetadata.isNotEmpty()) {
                                    MetadataBanner(onReview = {
                                        navigateTo(page.copy(view = LIBRARY_VIEW, reviewTrack = tracksNeedingMetadata.first()))
                                    })
                                    Rule()
                                }
                                val browseModes: @Composable (Modifier) -> Unit = { modifier ->
                                    LibraryBrowseModes(
                                        selected = libraryBrowse,
                                        onSelect = { libraryBrowse = it },
                                        modifier = modifier,
                                    )
                                }
                                val toolbar: @Composable (Modifier) -> Unit = { modifier ->
                                    LibraryToolbar(
                                        query = libraryQuery,
                                        sort = librarySort,
                                        density = state.settings.appearance.libraryView,
                                        onQueryChange = { libraryQuery = it },
                                        onSortChange = { librarySort = it },
                                        onDensityChange = { actions.onAppearanceChange(state.settings.appearance.copy(libraryView = it)) },
                                        showSort = libraryBrowse == LibraryBrowseMode.TRACKS || libraryBrowse == LibraryBrowseMode.LIKED,
                                        showDensity = libraryBrowse == LibraryBrowseMode.ALBUMS,
                                        modifier = modifier,
                                    )
                                }
                                if (landscape) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        browseModes(Modifier.weight(1f))
                                        toolbar(Modifier.weight(1f))
                                    }
                                } else {
                                    browseModes(Modifier)
                                    Rule()
                                    toolbar(Modifier)
                                }
                                Rule()
                                when (libraryBrowse) {
                                    LibraryBrowseMode.TRACKS -> TrackList(
                                        tracks = listedTracks,
                                        playbackState = state.playback,
                                        favoriteTrackKeys = state.favoriteTrackKeys,
                                        trackFlags = state.trackFlags,
                                        onTrackSelected = actions.onTrackSelected,
                                        onFavoriteToggle = actions.onFavoriteToggle,
                                        onTrackFlagsChange = actions.onTrackFlagsChange,
                                        onMetadataReview = { navigateTo(page.copy(view = LIBRARY_VIEW, reviewTrack = it)) },
                                        playlists = state.playlists,
                                        onAddToPlaylist = actions.onAddToPlaylist,
                                        onCreateAndAddToPlaylist = actions.onCreateAndAddToPlaylist,
                                        onPlayNext = actions.onPlayNext,
                                        onEnqueue = actions.onEnqueue,
                                        modifier = Modifier.weight(1f),
                                    )
                                    LibraryBrowseMode.ALBUMS -> AlbumBrowser(
                                        albums = listedAlbums,
                                        emptyMessage = if (libraryQuery.isBlank()) {
                                            "No albums found."
                                        } else {
                                            "No albums match this search."
                                        },
                                        onOpen = { album ->
                                            navigateTo(page.copy(view = LIBRARY_VIEW, albumKey = album.key, artistKey = null))
                                        },
                                        density = state.settings.appearance.libraryView,
                                        currentAlbumKey = playingAlbumKey,
                                        modifier = Modifier.weight(1f),
                                    )
                                    LibraryBrowseMode.ARTISTS -> ArtistSections(
                                        artists = listedArtists,
                                        currentTrackKey = state.playback.currentTrack?.let(::trackKey),
                                        onOpenArtist = { artist ->
                                            navigateTo(page.copy(view = LIBRARY_VIEW, artistKey = artist.key, albumKey = null))
                                        },
                                        onPlayTrack = { artist, index -> playTracks(artist.tracks, index) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    LibraryBrowseMode.LIKED -> TrackList(
                                        tracks = likedTracks,
                                        playbackState = state.playback,
                                        favoriteTrackKeys = state.favoriteTrackKeys,
                                        trackFlags = state.trackFlags,
                                        onTrackSelected = actions.onTrackSelected,
                                        onFavoriteToggle = actions.onFavoriteToggle,
                                        onTrackFlagsChange = actions.onTrackFlagsChange,
                                        onMetadataReview = { navigateTo(page.copy(view = LIBRARY_VIEW, reviewTrack = it)) },
                                        playlists = state.playlists,
                                        onAddToPlaylist = actions.onAddToPlaylist,
                                        onCreateAndAddToPlaylist = actions.onCreateAndAddToPlaylist,
                                        onPlayNext = actions.onPlayNext,
                                        onEnqueue = actions.onEnqueue,
                                        emptyMessage = if (libraryQuery.isBlank()) {
                                            "No liked tracks yet."
                                        } else {
                                            "No liked tracks match this search."
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (!landscape && libraryQuery.isBlank() && recentTracks.isNotEmpty()) {
                                    RecentlyPlayedStrip(
                                        tracks = recentTracks,
                                        currentTrackKey = state.playback.currentTrack?.let(::trackKey),
                                        onPlay = { index -> playTracks(recentTracks, index) },
                                    )
                                }
                            }
                        }
                    } else {
                        val reviewTrack = page.reviewTrack
                        MetadataReview(
                            track = reviewTrack,
                            candidates = state.metadataCandidates.takeIf { trackKey(reviewTrack) == state.metadataCandidateTrackKey }.orEmpty(),
                            searchMessage = state.metadataSearchMessage.takeIf { trackKey(reviewTrack) == state.metadataCandidateTrackKey },
                            onCancel = ::goBack,
                            onSearch = actions.onSearchMetadata,
                            onIgnore = {
                                actions.onMetadataReviewIgnored(reviewTrack)
                                goBack()
                            },
                            onSave = { override ->
                                actions.onSaveMetadataOverride(reviewTrack, override)
                                goBack()
                            },
                        )
                    }
                }
                }
                NOW_PLAYING_VIEW -> playerPage(page)
                PLAYLISTS_VIEW -> {
                    val openPlaylist = state.playlists.firstOrNull { it.id == page.selectedPlaylistId }
                    if (openPlaylist == null) {
                        PlaylistScreen(
                            playlists = state.playlists,
                            onCreatePlaylist = actions.onCreatePlaylist,
                            onPlayPlaylist = { playlistId -> actions.onPlayPlaylist(playlistId, 0) },
                            onDeletePlaylist = actions.onDeletePlaylist,
                        ) { playlistId ->
                            actions.onOpenPlaylist(playlistId)
                            navigateTo(page.copy(view = PLAYLISTS_VIEW, selectedPlaylistId = playlistId))
                        }
                    } else {
                        PlaylistDetailScreen(
                            playlist = openPlaylist,
                            tracks = state.playlistTracks[openPlaylist.id],
                            playingTrackKey = state.playback.currentTrack?.let(::trackKey),
                            onPlayTrack = { index -> actions.onPlayPlaylist(openPlaylist.id, index) },
                            onRemoveEntry = { index -> actions.onRemovePlaylistEntry(openPlaylist.id, index) },
                            onMoveEntry = { index, delta -> actions.onMovePlaylistEntry(openPlaylist.id, index, delta) },
                            onRename = { name -> actions.onRenamePlaylist(openPlaylist.id, name) },
                            onDelete = {
                                actions.onDeletePlaylist(openPlaylist.id)
                                goBack()
                            },
                            onAddTracks = { navigateTo(page.forView(LIBRARY_VIEW)) },
                        )
                    }
                }
                INSIGHTS_VIEW -> InsightsScreen(
                    events = state.listeningEvents,
                    nowEpochMs = state.nowEpochMs,
                    onImportLastFmHistory = actions.onImportLastFmHistory.takeIf {
                        state.lastFmConnectionState == dev.relay.music.lastfm.LastFmConnectionState.CONNECTED
                    },
                    importMessage = state.lastFmHistoryImportMessage,
                    profile = state.localProfile,
                    onProfileNameChange = actions.onProfileNameChange,
                    onUnlinkLastFmHistory = actions.onUnlinkLastFmHistory,
                    chartSpecs = state.albumChartSpecs,
                    onCreateAlbumChart = actions.onCreateAlbumChart,
                    onRemoveAlbumChart = actions.onRemoveAlbumChart,
                    onExportAlbumChart = actions.onExportAlbumChart,
                )
                EXTENSIONS_VIEW -> ExtensionsScreen(
                    settings = state.settings,
                    repositoryCatalogs = state.repositoryCatalogs,
                    repositoryMessages = state.repositoryMessages,
                    onAddTrustedRepository = actions.onAddTrustedRepository,
                    onImportRepository = actions.onImportRepository,
                    onRemoveTrustedRepository = actions.onRemoveTrustedRepository,
                    onRefreshRepository = actions.onRefreshRepository,
                    onInstallExtension = actions.onInstallExtension,
                    onSetExtensionEnabled = actions.onSetExtensionEnabled,
                    onUninstallExtension = actions.onUninstallExtension,
                    importedRepository = state.importedRepository,
                    repositoryImportMessage = state.repositoryImportMessage,
                    repositoryImportVersion = state.repositoryImportVersion,
                    submenu = page.extensionsSubmenu,
                    selectedTab = page.extensionsTab,
                    selectedExtension = page.selectedCatalogExtension?.let { selected ->
                        // The page stores what was tapped; the catalog keeps moving. Show the same source
                        // from the latest trusted catalog, so a finished update leaves no stale page behind.
                        state.repositoryCatalogs[selected.repository.id]
                            ?.firstOrNull { it.id == selected.entry.id && it.kind == selected.entry.kind }
                            ?.let { latest -> selected.copy(entry = latest) }
                            ?: selected
                    },
                    browsedRepositoryId = page.browsedRepositoryId,
                    localTrackCount = state.tracks.size,
                    localAlbumCount = state.tracks.mapNotNull { it.album }.distinct().size,
                    onOpenLibrary = { navigateTo(page.forView(LIBRARY_VIEW)) },
                    onOpenRepository = { repository ->
                        navigateTo(page.copy(
                            view = EXTENSIONS_VIEW,
                            extensionsSubmenu = ExtensionsSubmenu.BROWSE_REPOSITORY,
                            browsedRepositoryId = repository.id,
                            selectedCatalogExtension = null,
                        ))
                    },
                    onSubmenuChange = { submenu ->
                        navigateTo(page.copy(
                            view = EXTENSIONS_VIEW,
                            extensionsSubmenu = submenu,
                            browsedRepositoryId = null,
                            selectedCatalogExtension = null,
                            browsedExtensionId = if (submenu == ExtensionsSubmenu.SOURCE_SEARCH) null else page.browsedExtensionId,
                        ))
                    },
                    onTabChange = { tab ->
                        navigateTo(page.copy(view = EXTENSIONS_VIEW, extensionsTab = tab))
                    },
                    onExtensionSelected = { extension ->
                        navigateTo(page.copy(
                            view = EXTENSIONS_VIEW,
                            extensionsSubmenu = ExtensionsSubmenu.DETAILS,
                            selectedCatalogExtension = extension,
                        ))
                    },
                    extensionSourceResults = state.extensionSourceResults,
                    extensionSourceMessage = state.extensionSourceMessage,
                    sourceSettingSchemas = state.sourceSettingSchemas,
                    sourceAccounts = state.sourceAccounts,
                    onLoadSourceSettings = actions.onLoadSourceSettings,
                    onSourceSettingsChange = actions.onSourceSettingsChange,
                    onSourceAccountAction = actions.onSourceAccountAction,
                    onSourceAccountCancel = actions.onSourceAccountCancel,
                    onSearchExtensionSources = actions.onSearchExtensionSources,
                    onTrackSelected = actions.onTrackSelected,
                    extensionDownload = state.extensionDownload,
                    remoteTrackDownload = state.remoteTrackDownload,
                    downloadedRemoteTrackKeys = state.downloadedRemoteTrackKeys,
                    onRefreshExtensions = actions.onRefreshExtensions,
                    onDownloadRemoteTrack = actions.onDownloadRemoteTrack,
                    playlists = state.playlists,
                    onAddToPlaylist = actions.onAddToPlaylist,
                    onCreateAndAddToPlaylist = actions.onCreateAndAddToPlaylist,
                    onPlayNext = actions.onPlayNext,
                    onEnqueue = actions.onEnqueue,
                    browsedExtensionId = page.browsedExtensionId,
                    onBrowseExtension = { extensionId ->
                        navigateTo(page.copy(
                            view = EXTENSIONS_VIEW,
                            extensionsSubmenu = ExtensionsSubmenu.SOURCE_SEARCH,
                            selectedCatalogExtension = null,
                            browsedExtensionId = extensionId,
                        ))
                    },
                    onOpenSupportUrl = actions.onOpenExternalUrl,
                )
                SETTINGS_VIEW -> if (page.settingsSubmenu == SettingsSubmenu.APPEARANCE) AppearanceScreen(
                    appearance = state.settings.appearance,
                    player = playerFor(RelayDestination(NOW_PLAYING_VIEW)),
                    albums = allAlbums,
                    onChange = actions.onAppearanceChange,
                    onPickPicture = actions.onPickOwnPicture,
                ) else SettingsScreen(
                    state.settings,
                    actions.onResumeQueueChange,
                    actions.onChooseStorageRoot,
                    actions.onBackupExport,
                    actions.onBackupImport,
                    onSyncExport = actions.onSyncExport,
                    onSyncImport = actions.onSyncImport,
                    syncConflicts = state.syncConflicts,
                    onDismissSyncConflict = actions.onDismissSyncConflict,
                    onUseReceivedSyncConflict = actions.onUseReceivedSyncConflict,
                    lanSync = state.lanSync,
                    pairedDevices = state.pairedDevices,
                    playTogether = state.playTogether,
                    onStartLanSyncHost = actions.onStartLanSyncHost,
                    onJoinLanSync = actions.onJoinLanSync,
                    onConfirmLanSync = actions.onConfirmLanSync,
                    onCancelLanSync = actions.onCancelLanSync,
                    onUnpairDevice = actions.onUnpairDevice,
                    onSelectMusicTransfer = actions.onSelectMusicTransfer,
                    onImportMusicTransfer = actions.onImportMusicTransfer,
                    onPrepareLanMusicTransfer = actions.onPrepareLanMusicTransfer,
                    onStartPlayTogetherHost = actions.onStartPlayTogetherHost,
                    onJoinPlayTogether = actions.onJoinPlayTogether,
                    onConfirmPlayTogether = actions.onConfirmPlayTogether,
                    onLeavePlayTogether = actions.onLeavePlayTogether,
                    onResyncPlayTogether = actions.onResyncPlayTogether,
                    onBackupScheduleChange = actions.onBackupScheduleChange,
                    onAutoBackupExpiryChange = actions.onAutoBackupExpiryChange,
                    state.lastFmConnectionState,
                    state.lastFmErrorMessage,
                    actions.onDebugScrobble,
                    actions.onLastFmAction,
                    actions.onAddTrustedRepository,
                    actions.onImportRepository,
                    actions.onRemoveTrustedRepository,
                    state.repositoryCatalogs,
                    state.repositoryMessages,
                    state.importedRepository,
                    state.repositoryImportMessage,
                    state.repositoryImportVersion,
                    actions.onRefreshRepository,
                    actions.onAudioSettingsChange,
                    supportsAudioQuality = state.supportsAudioQuality,
                    onWallpaperSettingsChange = actions.onWallpaperSettingsChange,
                    offlineDownloads = state.offlineDownloads,
                    downloadRepairProgress = state.downloadRepairProgress,
                    onRepairDownloads = actions.onRepairDownloads,
                    incompleteTrackCount = tracksNeedingMetadata.size,
                    metadataFillProgress = state.metadataFillProgress,
                    onFillMetadata = actions.onFillMetadata,
                    onDeleteDownload = actions.onDeleteDownload,
                    onDeleteAllDownloads = actions.onDeleteAllDownloads,
                    onDownloadLimitChange = actions.onDownloadLimitChange,
                    onDownloadAutoCleanupChange = actions.onDownloadAutoCleanupChange,
                    onEvictExceededDownloads = actions.onEvictExceededDownloads,
                    onImportThemePack = actions.onImportThemePack,
                    onApplyThemePack = actions.onApplyThemePack,
                    onRemoveThemePack = actions.onRemoveThemePack,
                    onImportThemeBackground = actions.onImportThemeBackground,
                    onExportDiagnostics = actions.onExportDiagnostics,
                    qrImage = state.lanPairingQr,
                    discoveredHosts = state.discoveredLanHosts,
                    discoveringMode = state.discoveringLanMode,
                    onScanNetwork = actions.onScanNetwork,
                    onJoinDiscovered = actions.onJoinDiscovered,
                    onScanPairingLink = actions.onScanPairingLink,
                    wallpaperMoment = WallpaperMoment(
                        track = state.playback.currentTrack ?: state.tracks.firstOrNull { it.artworkUri != null },
                        clock = formatClock(state.nowEpochMs + state.utcOffsetMs),
                        progress = state.playback.run { if (durationMs > 0) positionMs.toFloat() / durationMs else 0.4f },
                    ),
                    wallpaperProblem = state.wallpaperProblem,
                    onEditComposition = {
                        navigateTo(
                            page.copy(
                                view = SETTINGS_VIEW,
                                settingsSubmenu = SettingsSubmenu.WALLPAPER,
                                wallpaperEditorOpen = true,
                            ),
                        )
                    },
                    onOpenAlbumWallpaperPicker = actions.onOpenAlbumWallpaperPicker,
                    submenu = page.settingsSubmenu,
                    onOpenSubmenu = { submenu ->
                        navigateTo(page.copy(view = SETTINGS_VIEW, settingsSubmenu = submenu))
                    },
                )
            }
        }
        fun Modifier.listWidth() = if (landscape) widthIn(max = WIDEST_LIST) else this
        val openPage: @Composable (RelayDestination) -> Unit = { page ->
            val track = state.playback.currentTrack
            when {
                page.lyricsEditorOpen -> if (track != null) LyricsEditor(
                    track = track,
                    lyricsText = state.lyricsText.takeIf { trackKey(track) == state.lyricsTrackKey },
                    positionMs = state.playback.positionMs,
                    onSaveLyrics = actions.onSaveLyrics,
                    onDone = ::goBack,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                page.lyricsOpen -> LyricsPage(playerFor(page))
                page.queueOpen -> QueueScreen(
                    playbackState = state.playback,
                    shuffleProfileName = state.settings.activeShuffleProfile().name,
                    onPlayIndex = actions.onPlayQueueIndex,
                    onRemoveIndex = actions.onRemoveQueueIndex,
                    onMoveIndex = actions.onMoveQueueIndex,
                    onShuffleEnabledChange = actions.onShuffleEnabledChange,
                    onRepeatModeChange = actions.onRepeatModeChange,
                    onReshuffle = actions.onShuffleQueue,
                    onOpenShuffleSettings = {
                        navigateTo(RelayDestination(SETTINGS_VIEW, settingsSubmenu = SettingsSubmenu.PLAYBACK))
                    },
                    onClear = actions.onClearQueue,
                )
                page.playerFrom != null -> playerPage(page)
                else -> section(page)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .then(if (sectionMenuOpen) Modifier.blur(18.dp) else Modifier),
        ) {
            PageStrip(
                flow = flow,
                pages = stripPages,
                ahead = destination.copy(lyricsOpen = true).takeIf { !landscape && destination.pageOpen && destination.showsPlayer },
                swipeEnabled = !destination.playerOptionsOpen && !(landscape && destination.isLyrics) && !showsCovers(destination),
                states = pageStates,
                onBack = ::goBack,
                onAhead = { navigateTo(destination.copy(lyricsOpen = true)) },
            ) { index, page ->
                if (index > 0) {
                    OpenedPage(
                        backTo = flow.shown.getOrNull(index - 1)?.name.orEmpty(),
                        onBack = ::goBack,
                        heading = !playerOnly(page),
                        topInset = topInset,
                        smallPlayer = page.hasSmallPlayer,
                    ) { CompositionLocalProvider(LocalPlayerParallax provides { 0f }) { Box(if (page.showsPlayer || page.queueOpen || page.view == LIBRARY_VIEW) Modifier else Modifier.listWidth()) { openPage(page) } } }
                } else Column(Modifier.fillMaxSize()) {
                    if (!(landscape && currentView == NOW_PLAYING_VIEW)) {
                        MetroPageHeading(
                            title = when (currentView) {
                                NOW_PLAYING_VIEW -> "PLAYING"
                                EXTENSIONS_VIEW -> "SOURCES"
                                else -> PAGE_TITLES[currentView]
                            },
                            nextTitle = PAGE_TITLES[(currentView + 1) % PAGE_TITLES.size],
                            onOpenSections = { sectionMenuOpen = true },
                            onNext = { navigateTo(RelayDestination((currentView + 1) % PAGE_TITLES.size)) },
                            sectionIndex = currentView,
                            // On now playing the song's name is the title that travels.
                            titleMoves = currentView != NOW_PLAYING_VIEW,
                        )
                        if (currentView != NOW_PLAYING_VIEW) Rule()
                    }
                    HorizontalPager(
                        state = pagerState,
                        userScrollEnabled = navigation.backStack.isEmpty() && !destination.playerOptionsOpen && !showsCovers(destination),
                        modifier = Modifier.fillMaxSize(),
                    ) { pagerPage ->
                        val pageParallax = remember(pagerPage, pagerState) {
                            { if (reduceMotion) 0f else pagerParallaxOffset(pagerState, pagerPage) }
                        }
                        val view = pagerPage % PAGE_TITLES.size
                        val shownPage = if (view == page.view) page else RelayDestination(view)
                        CompositionLocalProvider(LocalPlayerParallax provides pageParallax) {
                            Box(Modifier.fillMaxSize().padding(bottom = if (shownPage.hasSmallPlayer) smallPlayerHeight() else 0.dp)) {
                                Box(if (view == LIBRARY_VIEW || view == NOW_PLAYING_VIEW) Modifier else Modifier.listWidth()) { section(shownPage) }
                            }
                        }
                    }
                }
            }
            val rootBar by animateFloatAsState(
                if (currentView == NOW_PLAYING_VIEW) 0f else 1f,
                tween(if (reduceMotion) 0 else 260),
                label = "smallPlayer",
            )
            MovingSmallPlayer(
                flow = flow,
                shown = { flow.blend { index -> if (index == 0) rootBar else if (flow.shown.getOrNull(index)?.hasSmallPlayer == true) 1f else 0f } },
                modifier = Modifier.align(Alignment.BottomCenter),
            ) { SmallPlayer(playerFor(destination), onOpen = ::openPlayer) }
            PageFlowOverlay(flow, croppedTitles = !landscape, topInset = with(density) { topInset.toPx() })
        }
        AnimatedVisibility(
            visible = sectionMenuOpen,
            enter = slideInVertically(initialOffsetY = { -it / 3 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it / 3 }) + fadeOut(),
        ) {
            MetroSectionMenu(
                sections = METRO_SECTIONS,
                currentIndex = currentView,
                artworkUri = state.playback.currentTrack?.artworkUri,
                signature = state.localProfile?.displayName.orEmpty(),
                onSelect = { index ->
                    sectionMenuOpen = false
                    navigateTo(RelayDestination(index))
                },
                onClose = { sectionMenuOpen = false },
            )
        }
        }
    }
}

/** Keeps the small player under every page that is not about the song playing. */
private val RelayDestination.hasSmallPlayer: Boolean
    get() = !showsPlayer && !lyricsOpen && !lyricsEditorOpen

@Composable
private fun smallPlayerHeight() = if (LocalLandscape.current) 62.dp else 78.dp

/** True while the window is wide enough for the sideways arrangement. */
internal val LocalLandscape = staticCompositionLocalOf { false }

/** Settings and lists stay easy to read across on a wide window. */
private val WIDEST_LIST = 640.dp

/** A pushed page, with the area at its top that goes back to the page it was opened from. */
@Composable
private fun OpenedPage(
    backTo: String,
    onBack: () -> Unit,
    heading: Boolean,
    topInset: Dp,
    smallPlayer: Boolean,
    content: @Composable () -> Unit,
) {
    val landscape = LocalLandscape.current
    Column(Modifier.fillMaxSize().padding(bottom = if (smallPlayer) smallPlayerHeight() else 0.dp)) {
        if (heading) Row(
            Modifier
                .fillMaxWidth()
                // Upright, the large name of the page below is drawn here by the page flow.
                .height(if (landscape) 48.dp else (BACK_AREA - topInset).coerceAtLeast(48.dp))
                .semantics(mergeDescendants = true) { contentDescription = "Back to $backTo" }
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onBack)
                .padding(start = 16.dp, top = if (landscape) 0.dp else (39.dp - topInset).coerceAtLeast(6.dp)),
            verticalAlignment = if (landscape) Alignment.CenterVertically else Alignment.Top,
        ) {
            RelayIcon(RelayIcons.Back, description = null, tint = RelayColors.Signal, size = 20.dp)
            if (landscape) {
                BasicText(backTo, style = RelayType.HeroArtist.copy(color = RelayColors.Muted, fontSize = 20.sp), maxLines = 1, modifier = Modifier.padding(start = 12.dp))
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
    }
}

/** Moves the one small player with the strip: down when a page slides in, up when a page grows out of it. */
@Composable
private fun MovingSmallPlayer(flow: PageFlow, shown: () -> Float, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val away = smallPlayerHeight() + 24.dp
    Box(
        modifier.fillMaxSize().layout { measurable, constraints ->
            val item = measurable.measure(constraints)
            layout(item.width, item.height) {
                if (shown() > 0f) item.placeWithLayer(0, 0) {
                    val hidden = 1f - shown()
                    if (flow.rising) {
                        translationY = -hidden * RISING_BAR.toPx()
                        alpha = (1f - hidden * 1.8f).coerceAtLeast(0f)
                    } else {
                        translationY = hidden * away.toPx()
                    }
                }
            }
        }.onGloballyPositioned { flow.smallPlayer.root = it },
        contentAlignment = Alignment.BottomCenter,
    ) {
        CompositionLocalProvider(LocalFlowSurface provides flow.smallPlayer, content = content)
    }
}

private val RISING_BAR = 90.dp

internal val PAGE_TITLES = listOf("LIBRARY", "NOW PLAYING", "PLAYLISTS", "INSIGHTS", "SOURCES", "SETTINGS")

internal val METRO_SECTIONS = listOf(
    MetroSection("Library", "albums · artists · songs", RelayIcons.Library),
    MetroSection("Now playing", "what's on", RelayIcons.Play),
    MetroSection("Playlists", "your lists", RelayIcons.Queue),
    MetroSection("Insights", "listening", RelayIcons.Insights),
    MetroSection("Sources", "search · browse", RelayIcons.Extension),
    MetroSection("Settings", "relay", RelayIcons.Settings),
)

/** Mid-range page that maps to NOW PLAYING, recomputed so adding a page cannot shift the start. */
private val PAGER_START_PAGE =
    (Int.MAX_VALUE / 2) - ((Int.MAX_VALUE / 2) % PAGE_TITLES.size) + NOW_PLAYING_VIEW

internal fun pagerPageDelta(current: Int, target: Int): Int {
    val forward = (target - current + PAGE_TITLES.size) % PAGE_TITLES.size
    return if (forward > PAGE_TITLES.size / 2) forward - PAGE_TITLES.size else forward
}
