package dev.relay.music

import dev.relay.music.ui.LocalDepthFinder
import dev.relay.music.settings.DepthSource
import dev.relay.music.settings.FontChoice
import org.jetbrains.compose.resources.FontResource
import dev.relay.music.ui.RelayChrome
import relay.composeapp.generated.resources.space_grotesk_variable
import relay.composeapp.generated.resources.atkinson_hyperlegible_next_variable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.relay.music.player.PlayerPart
import dev.relay.music.model.InsightsRange
import dev.relay.music.model.DetailChoice
import dev.relay.music.model.MetadataFind
import dev.relay.music.model.MetadataHealth
import dev.relay.music.model.Track
import dev.relay.music.model.artistPictureKey
import dev.relay.music.model.metadataHealth
import dev.relay.music.playback.PLAY_ALL
import dev.relay.music.player.PressPoint
import dev.relay.music.settings.equalizerName
import dev.relay.music.playback.isFixed
import dev.relay.music.playback.offeredShuffles
import dev.relay.music.settings.withActiveShuffleProfileId
import dev.relay.music.settings.withNextEqualizer
import dev.relay.music.settings.LandscapeChoice
import dev.relay.music.settings.PlayerLayoutChoice
import dev.relay.music.settings.activeShuffleProfile
import dev.relay.music.ui.CoverBrightness
import dev.relay.music.ui.CoverAccent
import dev.relay.music.ui.LocalPlayerParallax
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayFonts
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.depthIsDrawn
import dev.relay.music.ui.RelayTheme
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.TintPlace
import dev.relay.music.ui.blurIsDrawn
import dev.relay.music.ui.blend
import dev.relay.music.ui.offPlace
import dev.relay.music.ui.pagerParallaxOffset
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.clipToBounds
import dev.relay.music.ui.prepareShaders
import dev.relay.music.ui.rememberRelayReduceMotion
import dev.relay.music.ui.tapsWhenStill
import dev.relay.music.wallpaper.WallpaperEditorScreen
import dev.relay.music.wallpaper.WallpaperMoment
import dev.relay.music.wallpaper.formatClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.Font
import relay.composeapp.generated.resources.Res
import relay.composeapp.generated.resources.inter_variable

sealed interface LibraryUiState {
    /** Relay hasn't read yet whether there is a folder. Nothing is said about the library until then. */
    data object Loading : LibraryUiState
    data object Ready : LibraryUiState
    data object StorageRequired : LibraryUiState
    data class Error(val message: String) : LibraryUiState
}

/** Step between the weights a travelling title passes through; each one loads only when it is first drawn. */
internal const val FONT_WEIGHT_STEP = 25
private val FONT_WEIGHTS = (100..900 step FONT_WEIGHT_STEP).toList()

/** Relay in the space it is given. The one place that decides between the upright and the sideways arrangement. */
@Composable
internal fun RelayAppContent(
    state: RelayAppState,
    actions: RelayAppActions,
    modifier: Modifier = Modifier,
    initialView: Int = NOW_PLAYING_VIEW,
    initialDestination: RelayDestination? = null,
) = BoxWithConstraints(modifier.fillMaxSize()) {
    val wide = maxWidth > maxHeight && maxWidth >= 600.dp
    val desktop = state.window != null && (state.window.small || (wide && maxWidth >= 900.dp && maxHeight >= 560.dp))
    CompositionLocalProvider(LocalLandscape provides (wide || desktop)) {
        RelayPages(state, actions, desktop, initialDestination ?: RelayDestination(if (desktop) LIBRARY_VIEW else initialView))
    }
}

@Composable
private fun RelayPages(state: RelayAppState, hostActions: RelayAppActions, desktop: Boolean, initialDestination: RelayDestination) {
    LoadFonts()
    LaunchedEffect(Unit) { withContext(Dispatchers.Default) { prepareShaders() } }
    val messages = state.messages ?: remember { RelayMessages() }
    val latestState by rememberUpdatedState(state)
    // Whatever can be put back says so and offers it, wherever it was done.
    val actions = remember(hostActions, messages) { hostActions.withUndo({ latestState }, messages) }
    var navigation by remember {
        mutableStateOf(
            RelayNavigationState(initialDestination),
        )
    }
    val destination = navigation.destination
    CoverBrightness(shown = destination.showsPlayer || destination.settingsSubmenu == SettingsSubmenu.COVER || destination.settingsSubmenu == SettingsSubmenu.LIGHT)
    val pages = navigation.pages
    val landscape = LocalLandscape.current
    // Sideways the lyrics are part of the player page below them, not a page of their own.
    val sideways by rememberUpdatedState(landscape)
    // In a wide window on a computer nothing slides: the columns stay and the player grows over them.
    val columns by rememberUpdatedState(desktop)
    val panels = remember { DesktopPanels() }
    val columnPlaces = remember { ColumnPlaces() }
    fun List<RelayDestination>.onStrip() = if (sideways) {
        filterIndexed { index, page -> !(page.isLyrics && getOrNull(index - 1)?.showsPlayer == true) }
    } else {
        this
    }
    val stripPages = pages.onStrip()
    val depth = stripPages.lastIndex
    var libraryQuery by remember { mutableStateOf("") }
    var librarySort by remember { mutableStateOf(LibrarySort.TITLE) }
    var insightsRange by remember { mutableStateOf(InsightsRange.WEEK) }
    var libraryBrowse by remember { mutableStateOf(LibraryBrowseMode.ALBUMS) }
    val sectionMenu = rememberPull()
    // Keyed so playback position ticks and other unrelated recompositions never re-sort the library.
    val visibleTracks = remember(state.tracks, state.trackFlags) {
        libraryView(state.tracks, state.trackFlags)
    }
    val songsByKey = remember(state.tracks) { state.tracks.associateBy(::trackKey) }
    val listedTracks = remember(state.tracks, state.trackFlags, libraryQuery, librarySort) {
        libraryView(state.tracks, state.trackFlags, libraryQuery, librarySort)
    }
    val likedTracks = remember(visibleTracks, state.favoriteTrackKeys) {
        likedTracks(visibleTracks, state.favoriteTrackKeys)
    }
    val autoLists = AutoList.entries.associateWith { list ->
        when (list) {
            AutoList.LIKED -> likedTracks
            AutoList.ADDED -> remember(visibleTracks) { recentlyAdded(visibleTracks) }
            AutoList.PLAYED -> remember(visibleTracks, state.listeningEvents) { recentlyPlayed(visibleTracks, state.listeningEvents) }
        }
    }
    val allAlbums = remember(visibleTracks) { albumGroups(visibleTracks) }
    val allArtists = remember(visibleTracks) { artistGroups(visibleTracks) }
    val listedAlbums = remember(allAlbums, libraryQuery) { filterAlbums(allAlbums, libraryQuery) }
    val listedArtists = remember(allArtists, libraryQuery) { filterArtists(allArtists, libraryQuery) }
    val playingAlbumKey = remember(state.playback.currentTrack, allAlbums) {
        val playingKey = state.playback.currentTrack?.let(::trackKey) ?: return@remember null
        allAlbums.firstOrNull { album -> album.tracks.any { trackKey(it) == playingKey } }?.key
    }
    /** Also known for a song that isn't in the library. */
    val albumOfSong = playingAlbumKey ?: state.playback.currentTrack?.albumKey()
    val playingArtistKey = remember(state.playback.currentTrack, allArtists) {
        val playingKey = state.playback.currentTrack?.let(::trackKey)
        allArtists.firstOrNull { artist -> artist.tracks.any { trackKey(it) == playingKey } }?.key
    }
    val incompleteTracks = remember(visibleTracks, state.metadataIgnoredTrackKeys) {
        visibleTracks.filter {
            it.metadataHealth() == MetadataHealth.NEEDS_REVIEW && trackKey(it) !in state.metadataIgnoredTrackKeys
        }
    }
    val pagerStartPage = PAGER_START_PAGE + pagerPageDelta(NOW_PLAYING_VIEW, navigation.root.view)
    val pagerState = rememberPagerState(initialPage = pagerStartPage) { Int.MAX_VALUE }
    val navigationScope = rememberCoroutineScope()
    val layers = remember { OpenLayers() }
    var pagerTarget by remember { mutableStateOf<Int?>(null) }
    val reduceMotion = rememberRelayReduceMotion() || RelayPresentation.reducedMotion
    val still by rememberUpdatedState(reduceMotion)
    val flow = remember { PageFlow(depth, navigationScope) }
    val pageStates = rememberSaveableStateHolder()
    remember(landscape, desktop) { flow.jumpTo(depth) }
    var ambientHeld by remember { mutableFloatStateOf(0f) }
    // Read when a page changes, not when the caller was made: a gesture or Android's back can hold on to
    // an older copy of these functions, and one that remembers another section turns to the wrong one.
    fun movePagerTo(view: Int, animated: Boolean) {
        val delta = pagerPageDelta(pagerState.currentPage % PAGE_TITLES.size, view)
        if (delta != 0) {
            pagerTarget = view
            navigationScope.launch {
                try {
                    val page = pagerState.currentPage + delta
                    if (animated) pagerState.animateScrollToPage(page) else {
                        pagerState.scrollToPage(page)
                        // Changed out of sight, so the background in view must not move for it.
                        ambientHeld -= delta
                    }
                } finally {
                    if (pagerTarget == view) pagerTarget = null
                }
            }
        }
    }
    fun show(after: RelayNavigationState) {
        val before = navigation
        navigation = after
        if (columns) return flow.jumpTo(after.pages.onStrip().lastIndex)
        flow.follow(before.pages.onStrip(), after.pages.onStrip(), still = still)
        // Under an open page the sections change out of sight, so there is nothing to animate.
        movePagerTo(after.root.view, animated = before.backStack.isEmpty() && !still)
    }
    fun navigateTo(next: RelayDestination) {
        sectionMenu.settle(false)
        if (next != navigation.destination) show(navigation.open(next))
    }
    /** Looking details up starts here, on the listener's own press, and nowhere by itself. */
    fun openDetails(from: RelayDestination, songs: List<Track>, byHand: Boolean) {
        if (!byHand) actions.onFindDetails(songs)
        navigateTo(from.copy(detailsOf = songs, detailsByHand = byHand))
    }
    fun goBack() {
        navigation.back()?.let { show(it) }
    }
    /** Android's own back. A swipe that already went back can arrive here a second time. */
    fun systemBack() {
        if (!flow.spendsBack()) goBack()
    }
    fun playTracks(tracks: List<Track>, startIndex: Int) {
        if (tracks.isEmpty()) return
        val play = actions.onPlayTracks
        if (play != null) play(tracks, startIndex) else actions.onTrackSelected(tracks[maxOf(startIndex, 0)])
    }
    val findingDetails = pages.any { it.detailsOf.isNotEmpty() }
    LaunchedEffect(findingDetails) { if (!findingDetails) actions.onStopFindingDetails() }
    // Upright there are no covers to browse, and the next turn starts from the setting again.
    LaunchedEffect(landscape) {
        if (!landscape) navigation = navigation.copy(
            destination = navigation.destination.copy(coversOpen = null),
            backStack = navigation.backStack.map { it.copy(coversOpen = null) },
        )
    }
    LaunchedEffect(desktop) {
        if (state.window == null) return@LaunchedEffect
        if (!desktop) {
            columnPlaces.menu = null
            panels.sheet = null
            return@LaunchedEffect movePagerTo(navigation.root.view, animated = false)
        }
        // The lyrics are a panel here and the player lies over a page, so what was open keeps its place.
        val last = navigation.destination
        if (last.isLyrics) panels.openLyrics()
        if (last.playerSheet == PlayerSheet.QUEUE) panels.openQueue()
        val playing = last.showsPlayer || last.isLyrics
        val under = navigation.pages.lastOrNull { !it.showsPlayer && !it.isLyrics } ?: RelayDestination(LIBRARY_VIEW)
        val settled = RelayNavigationState(under, navigation.backStack.takeWhile { it != under && !it.showsPlayer && !it.isLyrics })
        show(if (playing) settled.open(under.copy(playerFrom = PlayerEntry.SMALL_PLAYER)) else settled)
    }
    // Watched from outside the screen, so nothing is worked out again while a section is still sliding.
    val turnedTo by rememberUpdatedState { view: Int -> navigateTo(navigation.destination.forView(view)) }
    LaunchedEffect(pagerState) {
        snapshotFlow {
            val sliding = columns || pagerTarget != null || pagerState.isScrollInProgress || navigation.backStack.isNotEmpty()
            if (sliding) null else pagerState.currentPage % PAGE_TITLES.size
        }.collectLatest { view ->
            // Letting go rests the pager for an instant before it glides on; the page changes once it is really there.
            delay(TURN_RESTS_MS)
            if (view != null && view != navigation.destination.view) turnedTo(view)
        }
    }
    // A repository link handed to Relay from outside opens the importer, but never trusts it:
    // the descriptor and its signing key still have to be reviewed and accepted by hand.
    val shownVisualizer = state.settings.appearance.let {
        rememberShownVisualizer(it.visualizer, it.visualizerChange, state.playback.currentTrack?.id, state.playback.isPlaying)
    }
    CoverAccent(state.playback.currentTrack?.artworkUri, shownVisualizer)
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
    LaunchedEffect(state.openPlayerVersion) {
        if (state.openPlayerVersion > 0L && !destination.showsPlayer) navigateTo(destination.copy(playerFrom = PlayerEntry.SMALL_PLAYER))
    }
    val editsDetails = HostFeature.EDIT_DETAILS in state.features
    val findsDetails = HostFeature.FIND_DETAILS in state.features
    val hasEffects = HostFeature.SOUND_EFFECTS in state.features
    val swipesBack = destination.playerSheet == null && destination.coversOpen != true && !(landscape && destination.isLyrics)
    Apart {
        val closeNewest = layers.closeNewest
        val menuOpen = sectionMenu.open
        val alreadyBack = flow.swipedBack || flow.spent
        val canGoBack = navigation.canGoBack || alreadyBack
        val pullsBack = closeNewest == null && !menuOpen && swipesBack && depth > 0 && !reduceMotion && !destination.fillsScreen && !state.setupOpen
        SideEffect {
            actions.onBackActionChanged(
                when {
                    closeNewest != null -> closeNewest
                    menuOpen -> ({ sectionMenu.settle(false) })
                    canGoBack -> ({ systemBack() })
                    else -> null
                },
            )
            actions.onBackPullChanged(
                if (!pullsBack && !alreadyBack) null else ({ part -> if (part == null) flow.pullCancelled(depth) else flow.pullBack(part, depth) }),
            )
        }
    }

    // Everything behind the sections follows the finger from one to the next, never the section counted as current.
    val ambientParallax = remember(pagerState, reduceMotion) {
        {
            if (reduceMotion) 0f
            else pagerState.currentPage - PAGER_START_PAGE + pagerState.currentPageOffsetFraction + ambientHeld + flow.position * STRIP_AMBIENT
        }
    }
    fun rootTint() = pagerState.blend {
        (if (it % PAGE_TITLES.size == NOW_PLAYING_VIEW) TintPlace.PLAYING else TintPlace.LIBRARY).strength(RelayPresentation.tintStrength)
    }
    fun tintOf(index: Int): Float {
        val page = flow.shown.getOrNull(index)
        return when {
            page == null || index == 0 -> rootTint()
            page.lyricsOpen -> TintPlace.LYRICS.strength(RelayPresentation.tintStrength)
            page.showsPlayer -> TintPlace.PLAYING.strength(RelayPresentation.tintStrength)
            else -> TintPlace.LIBRARY.strength(RelayPresentation.tintStrength)
        }
    }
    RelayTheme(
        backgroundArtworkUri = state.playback.currentTrack?.artworkUri,
        backgroundParallax = ambientParallax,
        backgroundStrength = { if (desktop) TintPlace.PLAYING.strength(RelayPresentation.tintStrength) else flow.blend(::tintOf) },
    ) {
        CompositionLocalProvider(
            LocalOpenLayers provides layers,
            LocalSound provides Sound(state.playback.isPlaying, actions.soundFrame),
            LocalDepthFinder provides actions.depthFinder.takeIf {
                state.depthAddOn?.installed == true && state.settings.appearance.depthSource == DepthSource.DEPTH_ANYTHING
            },
        ) {
            BeatEffects(state.settings.appearance, shown = destination.showsPlayer && !destination.fillsScreen && !state.setupOpen)
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        if (state.setupOpen) {
            SetupScreen(state, actions)
            MessageLine(messages, Modifier.align(Alignment.BottomCenter).padding(bottom = SETUP_BAR + 12.dp))
            MessageQuestion(messages)
            return@BoxWithConstraints
        }
        if (destination.wallpaperEditorOpen) {
            WallpaperEditorScreen(
                initial = state.settings.wallpaperPreset,
                track = state.playback.currentTrack,
                positionMs = { state.songPositionMs },
                durationMs = state.playback.durationMs,
                clock = formatClock(state.nowEpochMs + state.utcOffsetMs),
                onSave = { preset ->
                    actions.onWallpaperSettingsChange?.invoke(state.settings.copy(wallpaperPreset = preset))
                    goBack()
                },
                onCancel = { goBack() },
                modifier = Modifier.fillMaxSize(),
            )
            return@BoxWithConstraints
        }
        if (destination.visualizerOpen) {
            VisualizerPage(
                appearance = state.settings.appearance,
                shown = shownVisualizer,
                song = state.playback.currentTrack?.title.orEmpty(),
                artist = state.playback.currentTrack?.artist.orEmpty(),
                packs = VisualizerPacks(
                    offered = offeredPacks(state.settings.trustedRepositories, state.repositoryCatalogs),
                    onGet = { actions.onInstallExtension(it.repository, it.entry) },
                    busy = state.extensionDownload != null,
                    onAddFile = actions.onImportVisualizerPack,
                ),
                onChange = actions.onAppearanceChange,
                onBack = { goBack() },
            )
            MessageLine(messages, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
            MessageQuestion(messages)
            return@BoxWithConstraints
        }
        val density = LocalDensity.current
        val topInset = with(density) { WindowInsets.safeDrawing.getTop(this).toDp() } + (state.window?.buttonsHeight ?: 0.dp)
        // Pages start at the very top, so what moves up behind a title is blurred there too.
        val rootHeading = topInset + titleBandHeight()
        val openHeading = if (landscape) topInset + 48.dp else maxOf(BACK_AREA, topInset + 48.dp)
        // Sideways the player fills the screen, without a heading.
        fun playerOnly(page: RelayDestination) = landscape && page.showsPlayer
        val coversFirst = state.settings.appearance.landscape == LandscapeChoice.COVER_FLOW
        fun showsCovers(page: RelayDestination) = playerOnly(page) && (page.coversOpen ?: coversFirst) && !destination.isLyrics
        fun openPlayer(sheet: PlayerSheet? = null) = navigateTo(
            destination.copy(
                playerFrom = PlayerEntry.SMALL_PLAYER,
                playerSheet = sheet,
                queueOpen = false,
                lyricsOpen = false,
                lyricsEditorOpen = false,
            ),
        )
        val openShuffleSettings = { navigateTo(RelayDestination(SETTINGS_VIEW, settingsSubmenu = SettingsSubmenu.PLAYBACK)) }
        fun songActionsOn(page: RelayDestination) = SongActions(
            playlists = state.playlists,
            favourites = state.favoriteTrackKeys,
            flags = state.trackFlags,
            onPlayNext = actions.onPlayNext,
            onEnqueue = actions.onEnqueue,
            onAddToPlaylist = actions.onAddToPlaylist,
            onCreateAndAddToPlaylist = actions.onCreateAndAddToPlaylist,
            onLike = actions.onLikedChange,
            onFlagsChange = actions.onTrackFlagsChange,
            albumOf = { track ->
                allAlbums.firstOrNull { it.tracks.any { song -> trackKey(song) == trackKey(track) } }?.key?.takeIf { it != page.albumKey }
                    ?.let { { navigateTo(page.copy(view = LIBRARY_VIEW, albumKey = it, artistKey = null)) } }
            },
            artistOf = { track ->
                allArtists.firstOrNull { it.tracks.any { song -> trackKey(song) == trackKey(track) } }?.key?.takeIf { it != page.artistKey }
                    ?.let { { navigateTo(page.copy(view = LIBRARY_VIEW, artistKey = it, albumKey = null)) } }
            },
            onEditDetails = { songs: List<Track>, byHand: Boolean -> openDetails(page, songs, byHand) }.takeIf { editsDetails },
            findsDetails = findsDetails,
            onDelete = actions.onDeleteTracks,
            toTrash = state.window != null,
        )
        fun playerFor(page: RelayDestination): PlayerFunctions {
            val track = state.playback.currentTrack
            val lyrics = state.lyricsText.takeIf { track?.let(::trackKey) == state.lyricsTrackKey }
            val settings = state.settings
            /** On a computer the lyrics and the queue stand beside the player, and the rest is a card over it. */
            fun openPanel(sheet: PlayerSheet?) {
                if (sheet == PlayerSheet.QUEUE) panels.openQueue() else panels.sheet = sheet
            }
            val onePanel = desktop && page.showsPlayer && this@BoxWithConstraints.maxWidth < 1200.dp
            // From the lyrics this goes back to the player, and from the small player to the player over the page.
            fun openSheet(sheet: PlayerSheet?) = when {
                desktop -> openPanel(sheet)
                page.showsPlayer || page.isLyrics -> navigateTo(page.copy(lyricsOpen = false, playerSheet = sheet))
                sheet != null -> openPlayer(sheet)
                else -> Unit
            }
            fun toggle(sheet: PlayerSheet) = openSheet(sheet.takeIf { it != page.playerSheet })
            return PlayerFunctions(
                playback = state.playback,
                favourite = track?.let(::trackKey) in state.favoriteTrackKeys,
                lyricsOpen = if (desktop) panels.lyricsShown(onePanel) else page.lyricsOpen,
                sheet = if (desktop) PlayerSheet.QUEUE.takeIf { panels.queueShown(onePanel) } else page.playerSheet,
                lyricsText = lyrics,
                lyricsMessage = state.lyricsMessage,
                artistPicture = track?.takeIf { state.settings.appearance.artistPicture }
                    ?.let { state.artistPictures[it.artistPictureKey()]?.uri ?: it.artworkUri },
                options = PlayerOptions(
                    shuffleProfileName = state.settings.activeShuffleProfile().name,
                    sleepTimer = state.sleepTimer,
                    sleepLeftMs = state.sleepLeftMs,
                    onShuffleEnabledChange = actions.onShuffleEnabledChange,
                    onRepeatModeChange = actions.onRepeatModeChange,
                    onReshuffle = actions.onShuffleQueue.takeUnless { state.settings.activeShuffleProfile().isFixed },
                    onOpenShuffleSettings = openShuffleSettings,
                    onEditLyrics = track?.let { { navigateTo(page.copy(lyricsEditorOpen = true)) } },
                    onFetchLyrics = actions.onFetchLyrics.takeIf { HostFeature.FIND_LYRICS in state.features },
                    onImportLyricsFile = actions.onImportLyricsFile,
                    onExportLyricsFile = actions.onExportLyricsFile,
                    onSelectSleepTimer = actions.onSelectSleepTimer,
                ),
                held = HeldOptions(
                    shuffleProfiles = offeredShuffles(settings.shuffleProfiles),
                    shuffleProfileId = settings.activeShuffleProfile().id,
                    onShuffleProfile = {
                        actions.onAudioSettingsChange?.invoke(settings.withActiveShuffleProfileId(it))
                        // Choosing how to shuffle is asking for it.
                        if (!state.playback.shuffleEnabled) actions.onShuffleEnabledChange(true)
                    },
                    onShuffleFromPicture = actions.onPickShuffleSeed?.let { pick -> { pick(null) } },
                    playlists = state.playlists,
                    onAddToPlaylist = actions.onAddToPlaylist,
                    onCreateAndAddToPlaylist = actions.onCreateAndAddToPlaylist,
                    onSaveQueue = actions.onSaveQueue,
                    onClearQueue = actions.onClearQueue,
                    onRemoveFromQueue = actions.onRemoveQueueIndex,
                    songs = songActionsOn(page),
                    visualizer = shownVisualizer,
                    onOpenVisualizer = { navigateTo(destination.copy(playerSheet = null, visualizerOpen = true)) },
                    onVisualizer = { actions.onAppearanceChange(settings.appearance.copy(visualizer = it)) },
                    visualizerFills = settings.appearance.visualizerFills,
                    onVisualizerFills = { actions.onAppearanceChange(settings.appearance.copy(visualizerFills = it)) },
                    albumMaterial = settings.appearance.materialOf(albumOfSong),
                    albumDepth = settings.appearance.depthOf(albumOfSong),
                    onAlbumDepth = albumOfSong?.takeIf { depthIsDrawn }?.let { key -> { actions.onAppearanceChange(settings.appearance.withDepth(key, it)) } },
                    onAlbumMaterial = albumOfSong?.let { key -> { actions.onAppearanceChange(settings.appearance.withMaterial(key, it)) } },
                    speed = settings.playbackSpeed,
                    onSpeed = actions.onAudioSettingsChange?.let { change -> { change(settings.copy(playbackSpeed = it)) } },
                    equalizer = settings.equalizerName,
                    onNextEqualizer = actions.onAudioSettingsChange?.takeIf { hasEffects }?.let { change -> { change(settings.withNextEqualizer()) } },
                    onOpenSound = { navigateTo(RelayDestination(SETTINGS_VIEW, settingsSubmenu = SettingsSubmenu.AUDIO)) }.takeIf { hasEffects },
                    onOpenAlbum = playingAlbumKey?.let { { navigateTo(RelayDestination(LIBRARY_VIEW, albumKey = it)) } },
                    onOpenArtist = playingArtistKey?.let { { navigateTo(RelayDestination(LIBRARY_VIEW, artistKey = it)) } },
                    songInfo = track?.let { state.songInfo[it.id] },
                    onFindSongInfo = { track?.let(actions.onFindSongInfo) },
                    onEditDetails = track?.takeIf { editsDetails }?.let { { openDetails(RelayDestination(LIBRARY_VIEW), listOf(it), !findsDetails) } },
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
                    PressPoint.LYRICS to { if (desktop) panels.toggleLyrics(onePanel) else if (page.lyricsOpen) goBack() else navigateTo(page.copy(lyricsOpen = true, playerSheet = null)) },
                    PressPoint.COVERS to { navigateTo(page.copy(lyricsOpen = false, playerSheet = null, coversOpen = true)) },
                    PressPoint.QUEUE to { if (desktop) panels.toggleQueue(onePanel) else toggle(PlayerSheet.QUEUE) },
                    PressPoint.OPTIONS to { toggle(PlayerSheet.OPTIONS) },
                    PressPoint.BACK to { goBack() },
                ).filterKeys {
                    when (it) {
                        PressPoint.COVERS -> landscape && !desktop
                        PressPoint.BACK -> page.playerFrom != null || page.isLyrics
                        else -> true
                    }
                },
                onSeekTo = actions.onSeekTo,
                onPlayQueueIndex = actions.onPlayQueueIndex,
                onEditQueue = {
                    if (desktop) {
                        panels.openQueue()
                        panels.editing = true
                    } else navigateTo(page.copy(queueOpen = true, lyricsOpen = false))
                },
                onLoadLyrics = actions.onLoadLyrics,
                volume = state.volume,
                onVolumeStep = actions.onVolumeStep,
                onWind = actions.onWind,
                onSheet = { openSheet(it) },
                livePositionMs = state.livePositionMs,
                pocket = PocketLibrary(
                    tracks = visibleTracks,
                    albums = allAlbums,
                    artists = allArtists,
                    autoLists = autoLists,
                    playlists = state.playlists,
                    playlistTracks = state.playlistTracks,
                    onOpenPlaylist = actions.onOpenPlaylist,
                    onPlay = ::playTracks,
                    onPlayPlaylist = actions.onPlayPlaylist,
                    onShuffleAll = {
                        actions.onShuffleEnabledChange(true)
                        playTracks(visibleTracks, PLAY_ALL)
                    },
                    onOpenSettings = { navigateTo(RelayDestination(SETTINGS_VIEW)) },
                    onOpenLibrary = { navigateTo(RelayDestination(LIBRARY_VIEW)) },
                    onLeave = { actions.onAppearanceChange(settings.appearance.copy(playerLayout = PlayerLayoutChoice.STANDARD)) },
                ),
            )
        }
        val playerPage: @Composable (RelayDestination, Dp) -> Unit = { page, titleHeight ->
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
                    modifier = Modifier.pullsDown(sectionMenu).padding(top = titleHeight),
                )
            } else if (lyricsPage != null) {
                LyricsPage(playerFor(lyricsPage), Modifier.padding(top = titleHeight))
            } else if (state.library == LibraryUiState.Loading && state.playback.currentTrack == null) {
                StillReading()
            } else {
                PlayingScreen(playerFor(page), titleHeight = titleHeight, sectionMenu = sectionMenu, onOpenLibrary = { navigateTo(RelayDestination(LIBRARY_VIEW)) })
            }
        }
        // Every list of songs has the same rows; a page only says which songs and what a tap does.
        fun songListOn(page: RelayDestination): SongList = { tracks, onSelected, emptyMessage, modifier ->
            TrackList(
                tracks = tracks,
                playbackState = state.playback,
                progress = { playbackProgress(state.songPositionMs, state.playback.durationMs) },
                songs = songActionsOn(page),
                onTrackSelected = onSelected,
                onFavoriteToggle = actions.onFavoriteToggle,
                emptyMessage = emptyMessage,
                modifier = modifier,
            )
        }
        val section: @Composable (RelayDestination) -> Unit = { page ->
            when (page.view) {
                0 -> when (state.library) {
                LibraryUiState.Loading -> StillReading()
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
                    if (HostFeature.MUSIC_FOLDER in state.features) LibraryMessage("No music found in the Relay music folder.", "LOOK AGAIN", actions.onRetry)
                    else LibraryMessage("No songs yet. Add them here, or put them in Relay's folder in the Files app.", "ADD SONGS", actions.onChooseStorageRoot)
                } else {
                    val openAlbum = page.albumKey?.let { key -> allAlbums.firstOrNull { it.key == key } }
                    val openArtist = page.artistKey?.let { key -> allArtists.firstOrNull { it.key == key } }
                    when {
                        openAlbum != null -> AlbumDetail(
                            album = openAlbum,
                            onPlay = { playTracks(openAlbum.tracks, PLAY_ALL) },
                            onOpenTrack = { index ->
                                playTracks(openAlbum.tracks, index)
                                navigateTo(page.copy(playerFrom = PlayerEntry.SONG))
                            },
                            songList = songListOn(page),
                            songs = songActionsOn(page),
                        )
                        openArtist != null -> ArtistDetail(
                            artist = openArtist,
                            picture = state.artistPictures[openArtist.pictureKey()].takeIf { state.settings.appearance.artistPicture },
                            onFindPicture = actions.onFindArtistPicture.takeIf { state.settings.appearance.artistPicture },
                            onOpenPicturePage = actions.onOpenExternalUrl,
                            onPlayIndex = { index -> playTracks(openArtist.tracks, index) },
                            onOpenAlbum = { album ->
                                navigateTo(page.copy(view = LIBRARY_VIEW, artistKey = null, albumKey = album.key))
                            },
                            songList = songListOn(page),
                            songs = songActionsOn(page),
                        )
                        else -> WithSongOptions(songActionsOn(page), Modifier.fillMaxSize()) { StripPage(
                            tabs = StripTabs(LibraryBrowseMode.entries.map { it.label.lowercase() }, libraryBrowse.ordinal) {
                                libraryBrowse = LibraryBrowseMode.entries[it]
                            },
                            search = StripSearch("search library", libraryQuery) { libraryQuery = it },
                            inset = 16.dp,
                            buttons = {
                                LibraryButton(
                                    mode = libraryBrowse,
                                    sort = librarySort,
                                    density = state.settings.appearance.libraryView,
                                    onSortChange = { librarySort = it },
                                    onDensityChange = { actions.onAppearanceChange(state.settings.appearance.copy(libraryView = it)) },
                                )
                            },
                        ) { controls -> Column(modifier = Modifier.fillMaxSize()) {
                            if (landscape) {
                                controls()
                                Rule()
                            }
                            Below(landscape) { when (libraryBrowse) {
                                LibraryBrowseMode.TRACKS -> songListOn(page)(
                                    listedTracks,
                                    actions.onTrackSelected,
                                    "No tracks match this search.",
                                    Modifier.weight(1f),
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
                                    songs = songActionsOn(page),
                                    modifier = Modifier.weight(1f),
                                )
                                LibraryBrowseMode.ARTISTS -> ArtistSections(
                                    artists = listedArtists,
                                    currentTrackKey = state.playback.currentTrack?.let(::trackKey),
                                    onOpenArtist = { artist ->
                                        navigateTo(page.copy(view = LIBRARY_VIEW, artistKey = artist.key, albumKey = null))
                                    },
                                    onPlayTrack = { artist, index -> playTracks(artist.tracks, index) },
                                    songs = songActionsOn(page),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            }
                        } } }
                    }
                }
                }
                NOW_PLAYING_VIEW -> playerPage(page, if (landscape) topInset else rootHeading)
                PLAYLISTS_VIEW -> {
                    val playlistActions = PlaylistActions(
                        onPlay = { actions.onPlayPlaylist(it.id, PLAY_ALL) },
                        onRename = { list, name -> actions.onRenamePlaylist(list.id, name) },
                        onDelete = { list ->
                            actions.onDeletePlaylist(list.id)
                            if (page.selectedPlaylistId == list.id) goBack()
                        },
                        songsOf = { state.playlistTracks[it.id] },
                        onLoad = { actions.onOpenPlaylist(it.id) },
                        onPlayNext = actions.onPlayNext,
                        onEnqueue = actions.onEnqueue,
                    )
                    val openPlaylist = state.playlists.firstOrNull { it.id == page.selectedPlaylistId }
                    val autoList = page.autoList
                    if (autoList != null) {
                        val songs = autoLists.getValue(autoList)
                        AutoListScreen(
                            list = autoList,
                            tracks = songs,
                            onPlayIndex = { index -> playTracks(songs, index) },
                            songList = songListOn(page),
                        )
                    } else if (openPlaylist == null) {
                        PlaylistScreen(
                            playlists = state.playlists,
                            autoLists = autoLists,
                            onOpenAuto = { navigateTo(page.copy(view = PLAYLISTS_VIEW, autoList = it)) },
                            onCreatePlaylist = actions.onCreatePlaylist,
                            actions = playlistActions,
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
                            onMoveEntry = { from, to -> actions.onMovePlaylistEntry(openPlaylist.id, from, to) },
                            onAddTracks = { navigateTo(page.forView(LIBRARY_VIEW)) },
                            actions = playlistActions,
                            onPlaySorted = ::playTracks,
                            songs = songActionsOn(page),
                            onFavoriteToggle = actions.onFavoriteToggle,
                        )
                    }
                }
                INSIGHTS_VIEW -> {
                    val music = remember(state.tracks, allAlbums, allArtists) { PlayedMusic(state.tracks, allAlbums, allArtists) }
                    val played = remember(state.listeningEvents, music, state.nowEpochMs) { PlayedLibrary(state.listeningEvents, music, state.nowEpochMs) }
                    val share = PictureShare(
                        if (HostFeature.SHARE_MENU in state.features) "share" else "save picture",
                        actions.onSharePicture,
                    ) { messages.say("The picture couldn't be made.") }
                    when (page.insightsPage) {
                        null -> InsightsScreen(
                            played,
                            insightsRange,
                            { insightsRange = it },
                            InsightsLinks(
                                onPage = { navigateTo(page.copy(insightsPage = it)) },
                                onAlbum = { navigateTo(RelayDestination(LIBRARY_VIEW, albumKey = it.key)) },
                                onArtist = { navigateTo(RelayDestination(LIBRARY_VIEW, artistKey = it.key)) },
                                onPlay = ::playTracks,
                            ),
                        )
                        InsightsPage.COLLAGE -> CollagePage(
                            played,
                            insightsRange,
                            { insightsRange = it },
                            share,
                            saved = state.albumChartSpecs,
                            onRemoveSaved = actions.onRemoveAlbumChart,
                        )
                        InsightsPage.YEAR -> YearPage(played, share)
                        InsightsPage.PROFILE -> InsightsProfilePage(
                            played,
                            profile = state.localProfile,
                            onProfileNameChange = actions.onProfileNameChange,
                            onUnlinkLastFmHistory = actions.onUnlinkLastFmHistory,
                            onImportLastFmHistory = actions.onImportLastFmHistory.takeIf {
                                state.lastFmConnectionState == dev.relay.music.lastfm.LastFmConnectionState.CONNECTED
                            },
                            importMessage = state.lastFmHistoryImportMessage,
                        )
                    }
                }
                EXTENSIONS_VIEW -> if (HostFeature.SOURCES !in state.features) BasicText(
                    "Sources can't be added on this device yet. Relay plays the music in your folder.",
                    style = RelayType.Metadata,
                    modifier = Modifier.padding(16.dp),
                ) else ExtensionsScreen(
                    settings = state.settings,
                    repositoryCatalogs = state.repositoryCatalogs,
                    repositoryMessages = state.repositoryMessages,
                    onAddTrustedRepository = actions.onAddTrustedRepository,
                    onLookUpRepository = actions.onLookUpRepository,
                    onRemoveTrustedRepository = actions.onRemoveTrustedRepository,
                    onRefreshRepository = actions.onRefreshRepository,
                    onInstallExtension = actions.onInstallExtension,
                    onSetExtensionEnabled = actions.onSetExtensionEnabled,
                    onUninstallExtension = actions.onUninstallExtension,
                    repositoryLookup = state.repositoryLookup,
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
                    sourceAnswers = state.sourceAnswers,
                    sourceSettingSchemas = state.sourceSettingSchemas,
                    sourceAccounts = state.sourceAccounts,
                    onLoadSourceSettings = actions.onLoadSourceSettings,
                    onSourceSettingsChange = actions.onSourceSettingsChange,
                    onSourceAccountAction = actions.onSourceAccountAction,
                    onSourceAccountCancel = actions.onSourceAccountCancel,
                    onSearchExtensionSources = actions.onSearchExtensionSources,
                    onTrackSelected = actions.onTrackSelected,
                    extensionDownload = state.extensionDownload,
                    remoteTrackDownloads = state.remoteTrackDownloads,
                    downloadedRemoteTrackKeys = state.downloadedRemoteTrackKeys,
                    onRefreshExtensions = actions.onRefreshExtensions,
                    onDownloadRemoteTrack = actions.onDownloadRemoteTrack,
                    onCancelRemoteDownload = actions.onCancelRemoteDownload,
                    songs = SongActions(
                        playlists = state.playlists,
                        onPlayNext = actions.onPlayNext,
                        onEnqueue = actions.onEnqueue,
                        onAddToPlaylist = actions.onAddToPlaylist,
                        onCreateAndAddToPlaylist = actions.onCreateAndAddToPlaylist,
                    ),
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
                SETTINGS_VIEW -> if (page.settingsSubmenu == SettingsSubmenu.COVER) CoverScreen(
                    appearance = state.settings.appearance,
                    cover = state.playback.currentTrack?.artworkUri,
                    albums = allAlbums,
                    onChange = actions.onAppearanceChange,
                    addOn = state.depthAddOn,
                    onGetAddOn = actions.onGetDepthAddOn,
                    onRemoveAddOn = actions.onRemoveDepthAddOn,
                ) else if (page.settingsSubmenu == SettingsSubmenu.APPEARANCE || page.settingsSubmenu in APPEARANCE_PAGES) AppearanceScreen(
                    page = page.settingsSubmenu ?: SettingsSubmenu.APPEARANCE,
                    appearance = state.settings.appearance,
                    player = playerFor(RelayDestination(NOW_PLAYING_VIEW)),
                    albums = allAlbums,
                    onChange = actions.onAppearanceChange,
                    onPickPicture = actions.onPickOwnPicture,
                    onOpen = { navigateTo(page.copy(settingsSubmenu = it)) },
                    hasWidget = HostFeature.WIDGET in state.features,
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
                    party = state.party,
                    onStartParty = actions.onStartParty,
                    onEndParty = actions.onEndParty,
                    onPartyRulesChange = actions.onPartyRulesChange,
                    onBackupScheduleChange = actions.onBackupScheduleChange,
                    onAutoBackupExpiryChange = actions.onAutoBackupExpiryChange,
                    state.lastFmConnectionState,
                    state.lastFmErrorMessage,
                    actions.onDebugScrobble,
                    actions.onLastFmAction,
                    state.listenBrainz,
                    actions.onConnectListenBrainz,
                    actions.onDisconnectListenBrainz,
                    actions.onAudioSettingsChange,
                    supportsAudioQuality = state.supportsAudioQuality,
                    onWallpaperSettingsChange = actions.onWallpaperSettingsChange,
                    offlineDownloads = state.offlineDownloads,
                    songsToFixCount = state.songsToFix.size,
                    songFixProgress = state.songFixProgress,
                    onFixSongDetails = {
                        val songs = state.songsToFix.take(REVIEW_AT_ONCE)
                        actions.onFindSongFixes(songs)
                        navigateTo(page.copy(detailsOf = songs, detailsInFile = true))
                    },
                    incompleteTrackCount = incompleteTracks.size,
                    onReviewIncomplete = { openDetails(page, incompleteTracks.take(REVIEW_AT_ONCE), false) },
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
                        progress = { if (state.playback.durationMs > 0) playbackProgress(state.songPositionMs, state.playback.durationMs) else 0.4f },
                    ),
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
                    folders = MusicFolders(state.mainFolderName, state.extraFolders, actions.onAddMusicFolder, actions.onRemoveMusicFolder),
                    onRunSetup = actions.onRunSetup,
                    submenu = page.settingsSubmenu,
                    onOpenSubmenu = { submenu ->
                        navigateTo(page.copy(view = SETTINGS_VIEW, settingsSubmenu = submenu))
                    },
                    features = state.features,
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
                    positionMs = { state.songPositionMs },
                    onSaveLyrics = actions.onSaveLyrics,
                    onDone = { goBack() },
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
                    onReshuffle = actions.onShuffleQueue.takeUnless { state.settings.activeShuffleProfile().isFixed },
                    onOpenShuffleSettings = openShuffleSettings,
                    onClear = actions.onClearQueue,
                    songs = songActionsOn(page),
                    onOpenLibrary = { navigateTo(RelayDestination(LIBRARY_VIEW)) },
                )
                page.playerFrom != null -> playerPage(page, if (landscape) topInset else openHeading)
                page.detailsOf.isNotEmpty() -> {
                    // The page keeps which songs; what they are called may have changed since.
                    val songs = page.detailsOf.map { song -> songsByKey[trackKey(song)]?.takeUnless { page.detailsInFile } ?: song }
                    val song = songs.first()
                    val apply: (List<DetailChoice>) -> Unit = { if (page.detailsInFile) actions.onFixSongs(it) else actions.onApplyDetails(it); goBack() }
                    when {
                        page.detailsByHand -> EditDetails(
                            track = song,
                            onFind = { openDetails(page, songs, false) }.takeIf { findsDetails },
                            onSave = { actions.onSaveMetadataOverride(song, it); goBack() },
                            onReset = { actions.onResetDetails(song); goBack() },
                            onIgnore = { actions.onMetadataReviewIgnored(song); goBack() },
                        )
                        songs.size > 1 -> SongsDetails(
                            tracks = songs,
                            finds = songs.map { state.metadataFinds[trackKey(it)] ?: MetadataFind() },
                            // Already looked up, so its page opens with the matches.
                            onOpen = { navigateTo(page.copy(detailsOf = listOf(it))) },
                            onApply = apply,
                            inFile = page.detailsInFile,
                        )
                        else -> SongDetails(
                            track = song,
                            find = state.metadataFinds[trackKey(song)] ?: MetadataFind(),
                            onSearch = { title, artist -> actions.onSearchMetadata(song, title, artist) },
                            onApply = { apply(listOf(it)) },
                            onEditByHand = { openDetails(page, songs, true) },
                            inFile = page.detailsInFile,
                        )
                    }
                }
                else -> section(page)
            }
        }
        val messageLine: @Composable (Modifier) -> Unit = { place ->
            state.detailsUndo?.let { UndoBar(it, actions.onUndoDetails, place) } ?: MessageLine(messages, place)
        }
        // What the menu and the keys of a computer ask for, the same in a wide and in a narrow window.
        fun like(songs: List<Track>) {
            val liked = songs.all { trackKey(it) in state.favoriteTrackKeys }
            songs.filter { (trackKey(it) in state.favoriteTrackKeys) == liked }.forEach(actions.onFavoriteToggle)
        }
        fun editDetails(songs: List<Track>) {
            if (songs.isNotEmpty() && songActionsOn(destination).editsDetailsOf(songs)) openDetails(RelayDestination(LIBRARY_VIEW), songs, songs.size == 1)
        }
        fun goTo(command: DesktopCommand) {
            val view = when (command) {
                DesktopCommand.PLAYLISTS -> PLAYLISTS_VIEW
                DesktopCommand.INSIGHTS -> INSIGHTS_VIEW
                DesktopCommand.SETTINGS -> SETTINGS_VIEW
                DesktopCommand.LIBRARY, DesktopCommand.FIND -> LIBRARY_VIEW
                DesktopCommand.LIKE -> return like(listOfNotNull(state.playback.currentTrack))
                DesktopCommand.LYRICS -> return playerFor(destination).press(PressPoint.LYRICS)
                DesktopCommand.QUEUE -> return playerFor(destination).press(PressPoint.QUEUE)
                DesktopCommand.FULL_PLAYER -> return if (destination.showsPlayer) goBack() else openPlayer()
                DesktopCommand.SELECT_ALL, DesktopCommand.PLAY_SELECTED, DesktopCommand.ENQUEUE, DesktopCommand.DELETE -> return
                DesktopCommand.EDIT_DETAILS -> return editDetails(listOfNotNull(state.playback.currentTrack))
            }
            if (destination.view != view || pages.size > 1 || destination.showsPlayer) show(RelayNavigationState(RelayDestination(view)))
        }
        if (state.window != null && desktop) {
            val page = pages.lastOrNull { !it.showsPlayer && !it.isLyrics } ?: RelayDestination(LIBRARY_VIEW)
            val library = RelayNavigationState(RelayDestination(LIBRARY_VIEW))
            val artist = page.artistKey?.let { key -> allArtists.firstOrNull { it.key == key } }
                ?: pages.lastOrNull { it.artistKey != null && it != page }?.takeIf { page.albumKey != null }?.let { from -> allArtists.firstOrNull { it.key == from.artistKey } }
            val album = page.albumKey?.let { key -> allAlbums.firstOrNull { it.key == key } }
            val showsColumns = page.view == LIBRARY_VIEW && page.detailsOf.isEmpty() && !page.queueOpen && !page.lyricsEditorOpen &&
                state.library == LibraryUiState.Ready && visibleTracks.isNotEmpty()
            val plays = remember(state.listeningEvents) { state.listeningEvents.groupingBy { it.sourceId to it.trackId }.eachCount() }
            val music = ColumnMusic(
                artists = listedArtists,
                albums = artist?.albums ?: listedAlbums,
                tracks = album?.tracks ?: artist?.tracks ?: listedTracks,
                artist = artist,
                album = album,
                searching = libraryQuery.isNotBlank(),
                plays = plays,
                sort = librarySort,
            )
            fun openAt(next: RelayNavigationState) = show(next)
            SideEffect {
                state.window.onCommand = { command ->
                    val chosen = music.tracks.filter(columnPlaces.selection::has).takeIf { showsColumns && !destination.showsPlayer }.orEmpty()
                    when (command) {
                        DesktopCommand.FIND -> {
                            if (destination.showsPlayer) goBack()
                            panels.findAsked = true
                        }
                        DesktopCommand.SELECT_ALL -> if (showsColumns) columnPlaces.selection.set(music.tracks)
                        DesktopCommand.PLAY_SELECTED -> when (chosen.size) {
                            0 -> Unit
                            1 -> playTracks(music.tracks, music.tracks.indexOf(chosen.single()))
                            else -> playTracks(chosen, 0)
                        }
                        DesktopCommand.ENQUEUE -> if (chosen.isNotEmpty()) actions.onEnqueue(chosen)
                        DesktopCommand.EDIT_DETAILS -> editDetails(chosen.ifEmpty { listOfNotNull(state.playback.currentTrack) })
                        DesktopCommand.DELETE -> actions.onDeleteTracks?.let { delete ->
                            if (chosen.isNotEmpty()) messages.ask(deleteQuestion(chosen, songsNamed(chosen), toTrash = true) { delete(chosen) })
                        }
                        DesktopCommand.LIKE -> like(chosen.ifEmpty { listOfNotNull(state.playback.currentTrack) })
                        else -> goTo(command)
                    }
                }
            }
            if (state.window.small) {
                DesktopSmallPlayer(state.window, playerFor(destination))
                return@BoxWithConstraints
            }
            DesktopView(
                window = state.window,
                player = playerFor(destination),
                panels = panels,
                places = columnPlaces,
                songs = songActionsOn(page),
                open = destination.showsPlayer,
                page = page,
                query = libraryQuery,
                onQuery = {
                    libraryQuery = it
                    if (!showsColumns || page.pageOpen) openAt(library)
                },
                onSection = { openAt(RelayNavigationState(RelayDestination(it))) },
                onPlayer = { openPlayer() },
                onBack = { goBack() },
                onRemoveFromQueue = actions.onRemoveQueueIndex,
                onMoveInQueue = actions.onMoveQueueIndex,
                hasSources = HostFeature.SOURCES in state.features,
                ask = messages::ask,
                behindPlayer = { shown ->
                    val ownWindow = RelayPresentation.layout.portrait.parts.any { it.part == PlayerPart.LAGOON }
                    if (state.settings.appearance.visualizerFills && !ownWindow && state.playback.currentTrack != null) PictureBehindPlayer(shownVisualizer, shown)
                },
            ) { toRoot ->
                if (showsColumns) LibraryColumns(
                    music = music,
                    places = columnPlaces,
                    player = playerFor(destination),
                    liked = state.favoriteTrackKeys,
                    onArtist = { openAt(if (it == null) library else library.open(RelayDestination(LIBRARY_VIEW, artistKey = it.key))) },
                    onAlbum = { picked ->
                        val from = artist?.let { library.open(RelayDestination(LIBRARY_VIEW, artistKey = it.key)) } ?: library
                        openAt(if (picked == null) from else from.open(RelayDestination(LIBRARY_VIEW, albumKey = picked.key)))
                    },
                    onSort = { librarySort = it },
                    onPlay = ::playTracks,
                    onLike = actions.onFavoriteToggle,
                    onInsert = actions.onInsertInQueue,
                    onDragStart = { panels.openQueue() },
                    toRoot = toRoot,
                ) else Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
                    if (page.pageOpen) DesktopBackRow(page.name) { goBack() }
                    Box(Modifier.weight(1f).widthIn(max = 860.dp)) {
                        pageStates.SaveableStateProvider("desktop ${page.pageIdentity()}") { openPage(page) }
                    }
                }
            }
            messageLine(Modifier.align(Alignment.BottomCenter).padding(bottom = if (destination.showsPlayer) 24.dp else BAR_HEIGHT + 12.dp))
            MessageQuestion(messages)
            return@BoxWithConstraints
        }
        state.window?.let { SideEffect { it.onCommand = ::goTo } }
        // A layout without a cover has nowhere else to show the picture of the music.
        val layoutParts = RelayPresentation.layout.let { if (landscape) it.landscape else it.portrait }.parts
        val layoutHasCover = layoutParts.any { it.part == PlayerPart.COVER }
        // Lagoon has a window for the picture and covers the rest of the page.
        if (state.playback.currentTrack != null && layoutParts.none { it.part == PlayerPart.LAGOON } && (state.settings.appearance.visualizerFills || !layoutHasCover)) {
            PictureBehindPlayer(shownVisualizer) {
                flow.blend { index ->
                    if (index == 0) pagerState.blend { if (it % PAGE_TITLES.size == NOW_PLAYING_VIEW) 1f else 0f }
                    else if (flow.shown.getOrNull(index)?.showsPlayer == true) 1f else 0f
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .graphicsLayer {
                    val radius = sectionMenu.progress * MENU_BLUR.toPx()
                    renderEffect = if (blurIsDrawn && radius > 0f) BlurEffect(radius, radius, TileMode.Clamp) else null
                }
                // Around the small player too, so a swipe back works from anywhere on the page.
                .pageSwipe(
                    flow = flow,
                    top = stripPages.lastIndex,
                    ahead = destination.copy(lyricsOpen = true).takeIf { !landscape && destination.pageOpen && destination.showsPlayer },
                    enabled = swipesBack && !showsCovers(destination),
                    onBack = { goBack() },
                    onAhead = { navigateTo(destination.copy(lyricsOpen = true)) },
                ),
        ) {
            PageStrip(
                flow = flow,
                pages = stripPages,
                states = pageStates,
                modifier = Modifier.tapsWhenStill { offPlace(flow.position) || offPlace(pagerState.currentPageOffsetFraction) },
            ) { index, page ->
                if (index > 0) {
                    OpenedPage(
                        backTo = flow.shown.getOrNull(index - 1)?.name.orEmpty(),
                        onBack = { goBack() },
                        height = openHeading.takeIf { !playerOnly(page) },
                        topInset = topInset,
                        // The player goes on behind its title, to be blurred there.
                        behind = page.showsPlayer && !page.lyricsOpen && !page.queueOpen && !page.lyricsEditorOpen,
                        smallPlayer = page.hasSmallPlayer,
                    ) { CompositionLocalProvider(LocalPlayerParallax provides { 0f }, LocalPageInFront provides (page == destination)) { Box(if (page.showsPlayer || page.queueOpen || page.view == LIBRARY_VIEW) Modifier else Modifier.listWidth()) { openPage(page) } } }
                } else Box(Modifier.fillMaxSize()) {
                    // Still until the strip rests, so a swipe back can never turn the section as well.
                    val turnable = !flow.moving && navigation.backStack.isEmpty() && destination.playerSheet == null && !showsCovers(destination)
                    HorizontalPager(
                        state = pagerState,
                        userScrollEnabled = turnable,
                        modifier = Modifier.fillMaxSize(),
                    ) { pagerPage ->
                        val pageParallax = remember(pagerPage, pagerState) {
                            { if (reduceMotion) 0f else pagerParallaxOffset(pagerState, pagerPage) }
                        }
                        val view = pagerPage % PAGE_TITLES.size
                        val shownPage = if (view == page.view) page else RelayDestination(view)
                        CompositionLocalProvider(LocalPlayerParallax provides pageParallax) {
                            // The player places itself under the title, because it moves up behind it.
                            // Its cover drifts within the page, and never over the section beside it.
                            if (view == NOW_PLAYING_VIEW) Box(Modifier.fillMaxSize().clipToBounds()) { section(shownPage) }
                            else BehindTitle(rootHeading, Modifier.padding(bottom = smallPlayerHeight())) {
                                Box(if (view == LIBRARY_VIEW) Modifier else Modifier.listWidth()) {
                                    CompositionLocalProvider(LocalPageInFront provides (shownPage == destination)) { section(shownPage) }
                                }
                            }
                        }
                    }
                    SectionTitleBand(
                        pager = pagerState,
                        titles = HEADINGS,
                        menu = sectionMenu,
                        dragEnabled = turnable,
                        onSelect = { navigateTo(RelayDestination(it)) },
                        modifier = Modifier.padding(top = topInset),
                        hiddenAt = NOW_PLAYING_VIEW.takeIf { landscape },
                        // On now playing the song's name is the title that travels.
                        titleMoves = { it != NOW_PLAYING_VIEW },
                        sound = state.settings.appearance.titleVisualizer && !reduceMotion,
                    )
                }
            }
            fun rootBar() = pagerState.blend { if (it % PAGE_TITLES.size == NOW_PLAYING_VIEW) 0f else 1f }
            MovingSmallPlayer(
                flow = flow,
                shown = { flow.blend { index -> if (index == 0) rootBar() else if (flow.shown.getOrNull(index)?.hasSmallPlayer == true) 1f else 0f } },
                modifier = Modifier.align(Alignment.BottomCenter),
            ) { if (!keyboardOpen()) SmallPlayer(playerFor(destination), onOpen = { openPlayer() }) }
            messageLine(Modifier.align(Alignment.BottomCenter).padding(bottom = if (destination.hasSmallPlayer) smallPlayerHeight() else 0.dp))
            PageFlowOverlay(flow, croppedTitles = !landscape, topInset = topInset)
        }
        MessageQuestion(messages)
        Apart { if (sectionMenu.shown) MetroSectionMenu(
            pull = sectionMenu,
            sections = METRO_SECTIONS,
            currentIndex = navigation.root.view,
            artworkUri = state.playback.currentTrack?.artworkUri,
            signature = state.localProfile?.displayName.orEmpty(),
            onSelect = { navigateTo(RelayDestination(it)) },
        ) }
        } }
    }
}

/** The typeface in every weight. Apart from the pages, so it is put together once and not with each of them. */
@Composable
private fun LoadFonts() {
    val inter = everyWeight(Res.font.inter_variable)
    val extra = when (RelayChrome.fontChoice) {
        FontChoice.GROTESK -> everyWeight(Res.font.space_grotesk_variable)
        FontChoice.READABLE -> everyWeight(Res.font.atkinson_hyperlegible_next_variable)
        else -> null
    }
    SideEffect {
        if (RelayFonts.sans !== inter) RelayFonts.sans = inter
        RelayFonts.extra = extra
    }
}

@Composable
private fun everyWeight(font: FontResource): FontFamily {
    val weights = FONT_WEIGHTS.map { Font(font, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) }
    return remember(weights) { FontFamily(weights) }
}

/** What [content] reads changes only itself: a menu opening leaves the rest of the screen as it is. */
@Composable
private fun Apart(content: @Composable () -> Unit) = content()

/** Keeps the small player under every page that is not about the song playing. */
private val RelayDestination.hasSmallPlayer: Boolean
    get() = !showsPlayer && !lyricsOpen && !lyricsEditorOpen

/** While something is being typed the keyboard needs the room, so the small player steps aside. */
@Composable
private fun smallPlayerHeight() = if (keyboardOpen()) 0.dp else if (LocalLandscape.current) 62.dp else 78.dp

@Composable
private fun keyboardOpen(): Boolean {
    val keyboard = WindowInsets.ime
    val density = LocalDensity.current
    return remember(keyboard, density) { derivedStateOf { keyboard.getBottom(density) > 0 } }.value
}

/** True while the window is wide enough for the sideways arrangement. */
internal val LocalLandscape = staticCompositionLocalOf { false }

private const val TURN_RESTS_MS = 40L

/** One search takes about a second, so a large library is looked through in parts. */
internal const val REVIEW_AT_ONCE = 50

/** Settings and lists stay easy to read across on a wide window. */
private val WIDEST_LIST = 640.dp

/** A pushed page, with the area at its top that goes back to the page it was opened from. */
@Composable
private fun OpenedPage(
    backTo: String,
    onBack: () -> Unit,
    /** Null for a page without a heading. */
    height: Dp?,
    topInset: Dp,
    /** The page goes on behind the heading and keeps clear of it by itself. */
    behind: Boolean,
    smallPlayer: Boolean,
    content: @Composable () -> Unit,
) {
    val landscape = LocalLandscape.current
    Box(Modifier.fillMaxSize().padding(bottom = if (smallPlayer) smallPlayerHeight() else 0.dp)) {
        if (behind) Box(Modifier.fillMaxSize()) { content() } else BehindTitle(height ?: topInset, content = content)
        if (height != null) Row(
            Modifier
                .fillMaxWidth()
                // Upright, the large name of the page below is drawn here by the page flow.
                .height(height)
                .semantics(mergeDescendants = true) { contentDescription = "Back to $backTo" }
                .clickable(role = Role.Button, onClick = onBack)
                .padding(start = 16.dp, top = if (landscape) topInset else maxOf(39.dp, topInset + 6.dp)),
            verticalAlignment = if (landscape) Alignment.CenterVertically else Alignment.Top,
        ) {
            RelayIcon(RelayIcons.Back, description = null, tint = RelayColors.Signal, size = 20.dp)
            if (landscape) {
                BasicText(backTo, style = RelayType.HeroArtist.copy(color = RelayColors.Muted, fontSize = 20.sp), maxLines = 1, modifier = Modifier.padding(start = 12.dp))
            }
        }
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

/** The sections as the title band names them, short enough for one line. */
private val HEADINGS = PAGE_TITLES.toMutableList().apply { this[NOW_PLAYING_VIEW] = "PLAYING" }

private val MENU_BLUR = 14.dp

internal val METRO_SECTIONS = listOf(
    MetroSection("Library", "albums · artists · songs", RelayIcons.Library),
    MetroSection("Now playing", "what's on", RelayIcons.Play),
    MetroSection("Playlists", "your lists", RelayIcons.Queue),
    MetroSection("Insights", "listening", RelayIcons.Insights),
    MetroSection("Sources", "search · browse", RelayIcons.Extension),
    MetroSection("Settings", "relay", RelayIcons.Settings),
)

/** Mid-range page that maps to NOW PLAYING, recomputed so adding a page cannot shift the start. */
/** An opened page passes the background by half as fast as another section does. */
private const val STRIP_AMBIENT = 0.5f
private val PAGER_START_PAGE =
    (Int.MAX_VALUE / 2) - ((Int.MAX_VALUE / 2) % PAGE_TITLES.size) + NOW_PLAYING_VIEW

internal fun pagerPageDelta(current: Int, target: Int): Int {
    val forward = (target - current + PAGE_TITLES.size) % PAGE_TITLES.size
    return if (forward > PAGE_TITLES.size / 2) forward - PAGE_TITLES.size else forward
}
