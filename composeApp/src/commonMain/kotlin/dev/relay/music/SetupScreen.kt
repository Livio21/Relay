package dev.relay.music

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.relay.music.model.Track
import dev.relay.music.model.resolveEffectiveMetadata
import dev.relay.music.settings.AccentChoice
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.FontChoice
import dev.relay.music.settings.PlayerLayoutChoice
import dev.relay.music.ui.ActionKind
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.asThemedTitle
import dev.relay.music.ui.readableOn
import dev.relay.music.ui.relayBorder
import dev.relay.music.ui.rememberRelayReduceMotion
import dev.relay.music.wallpaper.SampleAudioFrame
import kotlin.math.absoluteValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Room for the buttons at the bottom of the setup. */
internal val SETUP_BAR = 72.dp
private val COLUMN = 560.dp

private enum class SetupStep { WELCOME, MUSIC, LOOK, SOURCES, GESTURES }

/**
 * What someone sees the first time Relay opens: four steps that can each be skipped. Every choice
 * is saved the moment it is made, so leaving halfway loses nothing.
 */
@Composable
internal fun SetupScreen(state: RelayAppState, actions: RelayAppActions) {
    val steps = SetupStep.entries
    val scope = rememberCoroutineScope()
    val still = rememberRelayReduceMotion()
    val pager = rememberPagerState { steps.size }
    var practised by rememberSaveable { mutableIntStateOf(0) }
    val step = steps[pager.currentPage]
    fun go(to: Int) {
        scope.launch { if (still) pager.scrollToPage(to) else pager.animateScrollToPage(to) }
    }
    if (pager.currentPage > 0) CloseOnBack { go(pager.currentPage - 1) }
    else if (state.settings.setupSeen) CloseOnBack(actions.onFinishSetup)

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
        HorizontalPager(
            pager,
            Modifier.weight(1f).fillMaxWidth(),
            // The gestures are tried on the page itself, so there a slide belongs to them.
            userScrollEnabled = step != SetupStep.GESTURES,
            verticalAlignment = Alignment.Top,
        ) { page ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                when (steps[page]) {
                    SetupStep.WELCOME -> Welcome(still) { pager.currentPage + pager.currentPageOffsetFraction }
                    SetupStep.MUSIC -> SetupPage("music") { MusicStep(state, actions, still) }
                    SetupStep.LOOK -> SetupPage("look") { LookStep(state, actions.onAppearanceChange) }
                    SetupStep.SOURCES -> SetupPage("sources") {
                        Lead("Do you want music from other places too?")
                        Note("Sources are add-ons that find music online. They come in repositories that other people keep. Relay doesn't provide or endorse any, so only add one you trust.")
                        Spacer(Modifier.height(16.dp))
                        state.settings.trustedRepositories.forEach { Note("${it.name} is added.") }
                        AddRepositoryForm(state.settings.trustedRepositories, state.repositoryLookup, actions.onLookUpRepository, actions.onAddTrustedRepository, {})
                    }
                    SetupStep.GESTURES -> Column(Modifier.widthIn(max = COLUMN).fillMaxSize().padding(horizontal = 16.dp)) {
                        StepTitle("gestures")
                        GestureStep(state, still, practised, { practised = it }, Modifier.weight(1f))
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().height(SETUP_BAR).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (step == SetupStep.WELCOME) TransportAction("SKIP SETUP", "Skip the setup and open Relay", true, actions.onFinishSetup, kind = ActionKind.QUIET)
            else TransportAction("BACK", "Go back one step", true, { go(pager.currentPage - 1) }, kind = ActionKind.QUIET)
            StepMarks(pager)
            val done = when (step) {
                SetupStep.WELCOME -> "START"
                SetupStep.MUSIC -> if (state.mainFolderName == null) "SKIP" else "NEXT"
                SetupStep.LOOK -> "NEXT"
                SetupStep.SOURCES -> if (state.settings.trustedRepositories.isEmpty()) "SKIP" else "NEXT"
                SetupStep.GESTURES -> if (practised < PRACTICE.size) "SKIP" else "OPEN LIBRARY"
            }
            TransportAction(
                done,
                if (step == SetupStep.GESTURES) "Finish the setup and open Relay" else "Go to the next step",
                true,
                { if (step == steps.last()) actions.onFinishSetup() else go(pager.currentPage + 1) },
                kind = if (done == "SKIP") ActionKind.NORMAL else ActionKind.MAIN,
            )
        }
    }
}

@Composable
private fun StepMarks(pager: PagerState) = Row(
    Modifier.clearAndSetSemantics { if (pager.currentPage > 0) contentDescription = "Step ${pager.currentPage} of ${pager.pageCount - 1}" },
    horizontalArrangement = Arrangement.spacedBy(4.dp),
) {
    val filled = RelayColors.Signal
    val empty = RelayColors.Line
    repeat(pager.pageCount - 1) { index ->
        Box(
            Modifier.size(20.dp, 3.dp).drawBehind {
                drawRect(empty)
                val part = (pager.currentPage + pager.currentPageOffsetFraction - index).coerceIn(0f, 1f)
                drawRect(filled, size = Size(size.width * part, size.height))
            },
        )
    }
}

@Composable
private fun SetupPage(title: String, content: @Composable () -> Unit) =
    Column(Modifier.widthIn(max = COLUMN).fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        StepTitle(title)
        content()
    }

@Composable
private fun StepTitle(title: String) =
    BasicText(title.asThemedTitle(), Modifier.padding(top = 8.dp, bottom = 12.dp).semantics { heading() }, RelayType.HeroTitle, maxLines = 1)

@Composable
private fun Lead(text: String, modifier: Modifier = Modifier) =
    BasicText(text, modifier.padding(bottom = 6.dp), RelayType.Track.copy(fontSize = 20.sp, lineHeight = 25.sp))

@Composable
private fun Note(text: String, modifier: Modifier = Modifier) =
    BasicText(text, modifier, RelayType.Metadata.copy(fontSize = 14.sp, lineHeight = 20.sp))

/** Squares like covers that drift upwards, the near ones faster. They also move apart when the page turns. */
@Composable
private fun Welcome(still: Boolean, position: () -> Float) = Box(Modifier.fillMaxSize().clipToBounds()) {
    val drift = if (still) remember { mutableStateOf(0.35f) } else rememberInfiniteTransition(label = "welcome").animateFloat(
        0f, 1f, infiniteRepeatable(tween(48_000, easing = LinearEasing), RepeatMode.Restart), label = "drift",
    )
    val colour = RelayColors.Signal
    Box(
        Modifier.fillMaxSize().drawBehind {
            WELCOME_TILES.forEach { (x, y, near) ->
                val side = size.width * (0.12f + 0.2f * near)
                // Whole turns per loop, so that it starts over without a jump.
                val turns = if (near > 0.6f) 2 else 1
                val travel = size.height + side
                val top = ((y - drift.value * turns) % 1f + 1f) % 1f * travel - side
                val left = x * size.width - side / 2 - position() * size.width * near * 0.6f
                drawRect(colour, Offset(left, top), Size(side, side), alpha = 0.06f + 0.22f * near)
            }
        },
    )
    Column(Modifier.align(Alignment.BottomStart).widthIn(max = COLUMN).padding(16.dp)) {
        BasicText("relay".asThemedTitle(), Modifier.semantics { heading() }, RelayType.HeroTitle.copy(fontSize = 88.sp, lineHeight = 92.sp), maxLines = 1)
        Lead("Set up Relay in four short steps. You can skip any of them and change everything later in settings.", Modifier.padding(top = 8.dp))
    }
}

/** Across, down and how near each square is, all from 0 to 1. */
private val WELCOME_TILES = listOf(
    Triple(0.12f, 0.05f, 0.9f), Triple(0.72f, 0.18f, 0.5f), Triple(0.4f, 0.3f, 0.2f), Triple(0.92f, 0.42f, 1f), Triple(0.22f, 0.52f, 0.4f),
    Triple(0.58f, 0.62f, 0.75f), Triple(0.06f, 0.74f, 0.15f), Triple(0.8f, 0.8f, 0.3f), Triple(0.34f, 0.9f, 0.6f),
)

@Composable
private fun MusicStep(state: RelayAppState, actions: RelayAppActions, still: Boolean) {
    val chosen = state.mainFolderName
    Lead("Which folder is your music in?")
    Note("Relay plays the songs in the folder you choose, and in the folders inside it. Downloads and backups are saved there too.")
    CoverWall(state.tracks, still, Modifier.padding(vertical = 16.dp))
    val problem = (state.library as? LibraryUiState.Error)?.message
    Note(
        when {
            chosen == null -> "Android shows its own screen to choose a folder."
            problem != null -> problem
            state.library != LibraryUiState.Ready -> "Relay is reading the songs in $chosen."
            state.tracks.isEmpty() -> "Relay found no songs in $chosen. You can choose another folder or add one."
            else -> "${trackCountLabel(state.tracks.size)} from $chosen" + when (val more = state.extraFolders.size) {
                0 -> "."
                1 -> " and one more folder."
                else -> " and $more more folders."
            }
        },
        Modifier.padding(bottom = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
    TransportAction(
        if (chosen == null) "CHOOSE FOLDER" else "CHANGE FOLDER",
        "Choose the folder with your music",
        true,
        actions.onChooseStorageRoot,
        Modifier.fillMaxWidth(),
        kind = if (chosen == null) ActionKind.MAIN else ActionKind.NORMAL,
    )
    if (chosen != null && actions.onAddMusicFolder != null) {
        Lead("Is there music in other folders too?", Modifier.padding(top = 28.dp))
        ExtraFolders(MusicFolders(chosen, state.extraFolders, actions.onAddMusicFolder, actions.onRemoveMusicFolder))
    }
    if (HostFeature.BACKUP in state.features) {
        TransportAction("RESTORE FROM A BACKUP FILE", "Choose a Relay backup file to restore", true, actions.onBackupImport, Modifier.padding(top = 12.dp), kind = ActionKind.QUIET)
    }
}

/** Empty squares that fill with the covers of the library, one after the other. */
@Composable
private fun CoverWall(tracks: List<Track>, still: Boolean, modifier: Modifier) {
    val covers = remember(tracks) { tracks.filter { it.artworkUri != null }.distinctBy { it.album ?: it.artworkUri }.take(WALL_SQUARES) }
    val rows = if (LocalLandscape.current) 1 else 2
    val columns = WALL_SQUARES / rows
    Column(modifier.clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(rows) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(columns) { column ->
                    val index = row * columns + column
                    val cover = covers.getOrNull(index)
                    val shown = remember(cover?.artworkUri) { Animatable(if (still) 1f else 0f) }
                    LaunchedEffect(cover?.artworkUri) {
                        if (cover != null && !still) {
                            delay(index * 70L)
                            shown.animateTo(1f, tween(320))
                        }
                    }
                    Box(Modifier.weight(1f).aspectRatio(1f).relayBorder()) {
                        if (cover != null) {
                            TrackCover(
                                cover,
                                Modifier.fillMaxSize().graphicsLayer {
                                    alpha = shown.value
                                    scaleX = 0.8f + 0.2f * shown.value
                                    scaleY = scaleX
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val WALL_SQUARES = 10

@Composable
private fun LookStep(state: RelayAppState, onChange: (Appearance) -> Unit) {
    val appearance by rememberUpdatedState(state.settings.appearance)
    val layouts = PlayerLayoutChoice.entries - PlayerLayoutChoice.THEME
    // Paging past Lagoon switches a visualizer on; the next layout gets the listener's own back.
    val visualizer = remember { state.settings.appearance.visualizer }
    val start = layouts.indexOf(appearance.playerLayout).takeIf { it >= 0 }
        ?: layouts.indexOfFirst { RelayPresentation.layoutOf(it) == RelayPresentation.layout }.coerceAtLeast(0)
    val pager = rememberPagerState(start) { layouts.size }
    val scope = rememberCoroutineScope()
    val still = rememberRelayReduceMotion()
    // Only a layout the finger or a press went to is a choice; the one it opens on is not.
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.drop(1).collect { onChange(appearance.copy(visualizer = visualizer).withLayout(layouts[it])) }
    }
    Lead("How should the player look?")
    val playback = remember(state.tracks) { state.tracks.firstOrNull { it.artworkUri != null }?.let { SAMPLE_PLAYBACK.copy(queue = listOf(it)) } ?: SAMPLE_PLAYBACK }
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(PHONE_HEIGHT)) {
        CompositionLocalProvider(LocalLandscape provides false, LocalFlowSurface provides null, LocalSound provides Sound(playing = true) { SampleAudioFrame }) {
            androidx.compose.foundation.layout.BoxWithConstraints {
                val phone = PHONE_HEIGHT * PHONE_SHAPE
                HorizontalPager(
                    pager,
                    contentPadding = PaddingValues(horizontal = (maxWidth - phone) / 2),
                    pageSpacing = 14.dp,
                    beyondViewportPageCount = 1,
                ) { page ->
                    Box(
                        Modifier
                            .size(phone, PHONE_HEIGHT)
                            .graphicsLayer {
                                val away = (page - pager.currentPage - pager.currentPageOffsetFraction).absoluteValue.coerceAtMost(1f)
                                scaleX = 1f - 0.1f * away
                                scaleY = scaleX
                                alpha = 1f - 0.5f * away
                            }
                            .relayBorder()
                            .background(RelayColors.Ink)
                            .clipToBounds()
                            .clearAndSetSemantics { contentDescription = "Preview of the ${layouts[page].label} player" },
                    ) {
                        AtWidth(UPRIGHT) { PlayingScreen(previewPlayer(playback, null, state.settings.appearance), layout = RelayPresentation.layoutOf(layouts[page])) }
                        // The small player is only a picture, so a touch goes past it to the pager.
                        Box(Modifier.matchParentSize().clickable(interactionSource = null, indication = null) { scope.launch { pager.animateScrollToPage(page) } })
                    }
                }
            }
        }
    }
    Setting("layout") {
        layouts.forEachIndexed { index, layout ->
            Choice(layout.label, pager.targetPage == index) { scope.launch { if (still) pager.scrollToPage(index) else pager.animateScrollToPage(index) } }
        }
    }
    Setting("colour") {
        AccentChoice.entries.forEach { accent ->
            val pick = { onChange(appearance.copy(accent = accent)) }
            val colour = accent.argb
            if (colour == null) Choice(accent.label, appearance.accent == accent, onClick = pick)
            else Swatch(accent.label, Color(colour).readableOn(listOf(RelayColors.Ink, RelayColors.Panel)), appearance.accent == accent, pick)
        }
    }
    Setting("font") {
        FontChoice.entries.forEach { Choice(it.label, appearance.font == it) { onChange(appearance.copy(font = it)) } }
    }
}

private val PHONE_HEIGHT: Dp = 330.dp
private const val PHONE_SHAPE = 0.5f

/** What the listener tries, how the page asks for it and what it says once it worked. */
private enum class Practice(val ask: String, val why: String, val away: Offset) {
    NEXT_PAGE("Slide left to go to the next page.", "Sliding right takes you back.", Offset(-1f, 0f)),
    MENU("Slide down to open the menu.", "It works anywhere on this screen.", Offset(0f, 1f)),
    OPTIONS("Slide up to see the options.", "Shuffle, lyrics and the sleep timer are there.", Offset(0f, -1f)),
    HOLD("Hold the play button.", "Holding a button opens more choices.", Offset.Zero),
}

private val PRACTICE = Practice.entries

/** The playing screen in small, where each gesture does what it does in the app. */
@Composable
private fun GestureStep(state: RelayAppState, still: Boolean, at: Int, onAt: (Int) -> Unit, modifier: Modifier) {
    val now = PRACTICE.getOrNull(at)
    val scope = rememberCoroutineScope()
    // How far the gesture has come, from 0 to 1, and the finger that shows it.
    val part = remember(at) { Animatable(0f) }
    val finger = remember(at) { Animatable(0f) }
    var busy by remember(at) { mutableStateOf(false) }

    suspend fun move(to: Float, ms: Int = 260) = if (still) part.snapTo(to) else { part.animateTo(to, tween(ms)); Unit }
    fun finish() {
        if (busy) return
        busy = true
        scope.launch {
            move(1f)
            delay(900)
            move(0f)
            onAt(at + 1)
        }
    }
    fun show() {
        if (busy) return
        busy = true
        scope.launch {
            launch { finger.animateTo(1f, tween(if (still) 0 else 1_100)) }
            delay(if (still) 0 else 300)
            move(1f, 800)
            delay(900)
            move(0f)
            finger.snapTo(0f)
            busy = false
        }
    }

    Column(modifier.fillMaxWidth()) {
        Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            Lead(now?.ask ?: "That's all of them.")
            Note(now?.why ?: "You can try them again here, or open your library.")
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 12.dp)
                .relayBorder()
                .clipToBounds()
                .pointerInput(at) {
                    val away = now?.away ?: return@pointerInput
                    if (away == Offset.Zero) return@pointerInput
                    val reach = if (away.x != 0f) size.width * 0.7f else size.height * 0.6f
                    detectDragGestures(
                        onDragEnd = { if (!busy) { if (part.value > PRACTICE_DONE) finish() else scope.launch { move(0f) } } },
                        onDragCancel = { if (!busy) scope.launch { move(0f) } },
                    ) { change, by ->
                        change.consume()
                        if (!busy) scope.launch { part.snapTo((part.value + (by.x * away.x + by.y * away.y) / reach).coerceIn(0f, 1f)) }
                    }
                },
        ) {
            val track = remember(state.tracks) { state.tracks.firstOrNull { it.artworkUri != null } ?: SAMPLE_PLAYBACK.queue.first() }
            Box(Modifier.fillMaxSize().graphicsLayer { if (now == Practice.NEXT_PAGE) translationX = -part.value * size.width }) {
                PracticePlayer(track, holds = now == Practice.HOLD, onHeld = ::finish)
            }
            when (now) {
                Practice.NEXT_PAGE -> Sheet({ translationX = (1f - part.value) * size.width }, "playlists", listOf("Favourites", "Recently added", "Most played"))
                Practice.MENU -> Sheet({ translationY = -(1f - part.value) * size.height }, null, METRO_SECTIONS.map { it.title.lowercase() })
                Practice.OPTIONS -> Sheet({ translationY = (1f - part.value) * size.height }, "options", listOf("Shuffle mode", "Sleep timer", "Lyrics"), SHEET)
                Practice.HOLD -> Sheet({ translationY = (1f - part.value) * size.height }, "sleep timer", listOf("15 minutes", "30 minutes", "End of song"), SHEET)
                null -> Unit
            }
            if (finger.value > 0f && now != null) Finger(now.away) { finger.value }
        }
        Row(Modifier.fillMaxWidth().height(48.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Note(if (now == null) "" else "${at + 1} of ${PRACTICE.size}")
            if (now == null) TransportAction("TRY AGAIN", "Try the gestures again", true, { onAt(0) }, kind = ActionKind.QUIET)
            else TransportAction("SHOW ME", "Show this gesture", !busy, ::show, kind = ActionKind.QUIET)
        }
    }
}

private const val PRACTICE_DONE = 0.3f
private const val SHEET = 0.6f

@Composable
private fun PracticePlayer(track: Track, holds: Boolean, onHeld: () -> Unit) {
    val shown = track.resolveEffectiveMetadata().display
    val cover = @Composable { Box(Modifier.aspectRatio(1f, matchHeightConstraintsFirst = true)) { TrackCover(track, Modifier.fillMaxSize()) } }
    val title = @Composable { BasicText(shown.title, style = RelayType.SectionTitle.copy(fontSize = 24.sp, lineHeight = 28.sp), maxLines = 1, overflow = TextOverflow.Ellipsis) }
    val buttons = @Composable {
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
            RelayIcon(RelayIcons.Previous, null, size = 30.dp)
            Box(
                Modifier.size(64.dp).relayBorder(if (holds) RelayColors.Signal else RelayColors.Line).then(
                    if (holds) Modifier.tapAndHold("Play, hold for the sleep timer", {}, "Open the sleep timer", onHeld) else Modifier,
                ),
                contentAlignment = Alignment.Center,
            ) { RelayIcon(RelayIcons.Pause, null, size = 36.dp) }
            RelayIcon(RelayIcons.Next, null, size = 30.dp)
        }
    }
    if (LocalLandscape.current) {
        Row(Modifier.fillMaxSize().padding(12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            cover()
            Column(Modifier.weight(1f)) {
                title()
                Note(shown.artist)
            }
            buttons()
        }
    } else {
        Column(Modifier.fillMaxSize().padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { cover() }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                title()
                Note(shown.artist)
            }
            buttons()
        }
    }
}

/** A page or menu that the practised gesture brings in. */
@Composable
private fun BoxScope.Sheet(place: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit, title: String?, lines: List<String>, part: Float = 1f) = Column(
    Modifier
        .align(Alignment.BottomStart)
        .graphicsLayer(place)
        .fillMaxWidth()
        .fillMaxHeight(part)
        .background(RelayColors.Panel)
        .padding(16.dp)
        .clearAndSetSemantics { },
) {
    title?.let { BasicText(it.asThemedTitle(), Modifier.padding(bottom = 8.dp), RelayType.SectionTitle.copy(color = RelayColors.Signal), maxLines = 1) }
    lines.forEach { line ->
        BasicText(line, Modifier.weight(1f, fill = false).padding(vertical = 8.dp), RelayType.SectionTitle.copy(fontSize = 22.sp, lineHeight = 26.sp), maxLines = 1)
    }
}

/** A round spot that makes the gesture once. */
@Composable
private fun BoxScope.Finger(away: Offset, part: () -> Float) = Box(
    Modifier.matchParentSize().drawBehind {
        val going = ((part() - 0.25f) / 0.75f).coerceIn(0f, 1f)
        val from = if (away == Offset.Zero) Offset(size.width / 2, size.height - 48.dp.toPx())
        else Offset(size.width * (0.5f - 0.3f * away.x), size.height * (0.5f - 0.25f * away.y))
        val spot = from + Offset(away.x * size.width * 0.6f, away.y * size.height * 0.5f) * going
        drawCircle(Color.White, 20.dp.toPx(), spot, alpha = 0.55f * (1f - going * 0.3f))
    },
)
