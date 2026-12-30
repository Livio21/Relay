package dev.relay.music

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.relay.music.extension.ExtensionCatalogEntry
import dev.relay.music.extension.ExtensionKind
import dev.relay.music.extension.RepositoryDescriptor
import dev.relay.music.extension.isCompatible
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.BUILT_IN_PACKS
import dev.relay.music.settings.LOOK_BEAT
import dev.relay.music.settings.LOOK_REACTION
import dev.relay.music.settings.LOOK_SPEED
import dev.relay.music.settings.VisualizerChange
import dev.relay.music.settings.VisualizerChoice
import dev.relay.music.settings.VisualizerColours
import dev.relay.music.settings.VisualizerDetail
import dev.relay.music.settings.VisualizerLook
import dev.relay.music.settings.lookOf
import dev.relay.music.settings.withLook
import dev.relay.music.settings.withSavedLook
import dev.relay.music.settings.withoutPack
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIconButton
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.rememberRelayReduceMotion
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class VisualizerTab(val label: String) { ALL("All"), OPTIONS("Options"), PACKS("Packs") }

/** A pack that a trusted repository offers. */
internal data class OfferedPack(val repository: RepositoryDescriptor, val entry: ExtensionCatalogEntry)

/** What the page can do besides changing the appearance. */
internal class VisualizerPacks(
    val offered: List<OfferedPack> = emptyList(),
    val onGet: (OfferedPack) -> Unit = {},
    val busy: Boolean = false,
    /** Null where no file can be picked. */
    val onAddFile: (() -> Unit)? = null,
)

internal fun offeredPacks(repositories: List<RepositoryDescriptor>, catalogs: Map<String, List<ExtensionCatalogEntry>>) =
    repositories.flatMap { repository ->
        catalogs[repository.id].orEmpty()
            .filter { it.kind == ExtensionKind.VISUALIZER_PACK && it.isCompatible }
            .map { OfferedPack(repository, it) }
    }

private const val REST_MS = 180L
private const val CHANGE_MS = 260
private const val CHANGE_PART = 0.22f
private const val BUTTONS_STAY_MS = 5_000L
private const val NAME_STAYS_MS = 1_400L
private val PULL_TO_LEAVE = 72.dp

/**
 * One visualizer on the whole screen. Swiping sideways changes it, swiping down leaves, a tap shows or hides
 * the buttons, and a finger that rests on the picture bends it. [shown] is what now playing shows.
 */
@Composable
internal fun VisualizerPage(
    appearance: Appearance,
    shown: VisualizerChoice,
    song: String,
    artist: String,
    packs: VisualizerPacks,
    onChange: (Appearance) -> Unit,
    onBack: () -> Unit,
) {
    val still = rememberRelayReduceMotion() || RelayPresentation.reducedMotion
    val scope = rememberCoroutineScope()
    // With the visualiser off on now playing, looking around here doesn't switch it on there.
    var current by rememberSaveable { mutableStateOf(if (shown == VisualizerChoice.OFF) shownVisualizers.first() else shown) }
    LaunchedEffect(shown) { if (shown != VisualizerChoice.OFF) current = shown }
    val latest by rememberUpdatedState(appearance)
    val leave by rememberUpdatedState(onBack)
    var moved by remember { mutableFloatStateOf(0f) }
    var panel by remember { mutableStateOf<VisualizerTab?>(null) }
    var buttons by remember { mutableStateOf(true) }
    var named by remember { mutableStateOf(false) }
    val finger = remember { Finger() }
    var bending by remember { mutableStateOf(false) }

    fun show(choice: VisualizerChoice) {
        moved = 0f
        if (choice == current) return
        current = choice
        named = true
        if (latest.visualizer != VisualizerChoice.OFF) onChange(latest.copy(visualizer = choice))
    }
    fun change(by: Int) {
        val next = nextVisualizer(current, by)
        if (still) return show(next)
        scope.launch {
            animate(moved, -by.toFloat(), animationSpec = tween(CHANGE_MS)) { at, _ -> moved = at }
            show(next)
        }
    }
    LaunchedEffect(bending) {
        animate(finger.pull, if (bending) 1f else 0f, animationSpec = tween(if (bending) 220 else 500)) { at, _ -> finger.pull = at }
    }
    LaunchedEffect(buttons, panel, current) {
        if (buttons && panel == null) {
            delay(BUTTONS_STAY_MS)
            buttons = false
        }
    }
    LaunchedEffect(current, named) {
        if (named) {
            delay(NAME_STAYS_MS)
            named = false
        }
    }
    if (panel != null) CloseOnBack { panel = null }

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).keepScreenOn()) {
        val neighbour = if (moved == 0f) null else nextVisualizer(current, if (moved < 0f) 1 else -1)
        Box(
            Modifier
                .fillMaxSize()
                .focusRequester(focus)
                .stepKeys { change(it) }
                .focusable()
                .semantics {
                    contentDescription = "Visualiser ${current.label}"
                    onClick("show or hide the buttons") { buttons = !buttons; true }
                    customActions = listOf(
                        CustomAccessibilityAction("next visualiser") { change(1); true },
                        CustomAccessibilityAction("previous visualiser") { change(-1); true },
                    )
                }
                .pointerInput(Unit) {
                    visualizerGestures(
                        onTap = { if (panel != null) panel = null else buttons = !buttons },
                        onSwipe = { moved = it.coerceIn(-1f, 1f) },
                        onSwiped = { part ->
                            if (abs(part) > CHANGE_PART) change(if (part < 0f) 1 else -1)
                            else scope.launch { animate(moved, 0f, animationSpec = tween(CHANGE_MS)) { at, _ -> moved = at } }
                        },
                        onLeave = { leave() },
                        onBend = { at -> if (at != null) finger.at = at; bending = at != null },
                    )
                },
        ) {
            listOfNotNull(current, neighbour).forEach { choice ->
                key(choice) {
                    PictureIn(VisualizerPlace.WHOLE, choice, Modifier.fillMaxSize(), if (choice == current) finger else NoFinger) {
                        if (choice == current) 1f else abs(moved)
                    }
                }
            }
        }
        if (named && !buttons && panel == null) BasicText(
            current.label,
            style = RelayType.HeroTitle.copy(color = Color.White),
            modifier = Modifier.align(Alignment.Center),
        )
        if (buttons && panel == null) {
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).windowInsetsPadding(WindowInsets.safeDrawing).padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RelayIconButton(RelayIcons.Back, "Leave the visualiser", onBack, tint = Color.White)
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    BasicText(song, style = RelayType.Track.copy(color = Color.White), maxLines = 1)
                    BasicText(artist, style = RelayType.Metadata.copy(color = Color.White.copy(alpha = 0.8f)), maxLines = 1)
                }
            }
            BottomPanel {
                Column(Modifier.padding(16.dp)) {
                    BasicText(current.label, style = RelayType.HeroArtist)
                    BasicText(current.about, style = RelayType.Metadata, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VisualizerTab.entries.forEach {
                            TransportAction(it.label.uppercase(), "Open ${it.label.lowercase()}", true, { panel = it }, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        panel?.let { open ->
            BottomPanel(Modifier.heightIn(max = maxHeight * 0.56f)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(open.label.lowercase(), style = RelayType.HeroArtist, modifier = Modifier.weight(1f).semantics { heading() })
                    RelayIconButton(RelayIcons.Close, "Close ${open.label.lowercase()}", { panel = null })
                }
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
                    when (open) {
                        VisualizerTab.ALL -> AllVisualizers(current, ::show)
                        VisualizerTab.OPTIONS -> VisualizerOptions(appearance, current, onChange)
                        VisualizerTab.PACKS -> PackList(appearance, packs, onChange) { look ->
                            onChange(latest.withLook(look).let { if (it.visualizer == VisualizerChoice.OFF) it else it.copy(visualizer = look.visualizer) })
                            current = look.visualizer
                        }
                    }
                }
            }
        }
    }
}

/** At the bottom, without darkening the picture, so a change can be seen while it is made. */
@Composable
private fun BoxScope.BottomPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier
        .align(Alignment.BottomCenter)
        .widthIn(max = 560.dp)
        .fillMaxWidth()
        .background(RelayColors.Panel.copy(alpha = 0.94f))
        .pointerInput(Unit) { detectTapGestures { } }
        .navigationBarsPadding()
        .then(modifier),
    content = content,
)

private suspend fun PointerInputScope.visualizerGestures(
    onTap: () -> Unit,
    onSwipe: (Float) -> Unit,
    onSwiped: (Float) -> Unit,
    onLeave: () -> Unit,
    /** Gets the place as a part of the size, or null when the finger goes. */
    onBend: (Offset?) -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown()
    val slop = viewConfiguration.touchSlop
    fun part(at: Offset) = Offset(at.x / size.width, at.y / size.height)
    var at = down.position
    var up = false
    // Resting first and moving after bends the picture; moving at once is a swipe.
    val swipes = withTimeoutOrNull(REST_MS) {
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
            if (change == null || !change.pressed) {
                up = true
                break
            }
            at = change.position
            if ((at - down.position).getDistance() > slop) break
        }
        true
    } ?: false
    if (up) return@awaitEachGesture onTap()
    val sideways = swipes && abs(at.x - down.position.x) >= abs(at.y - down.position.y)
    if (!swipes) onBend(part(at))
    try {
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            at = change.position
            change.consume()
            if (!swipes) onBend(part(at)) else if (sideways) onSwipe((at.x - down.position.x) / size.width)
            if (!change.pressed) break
        }
    } finally {
        if (!swipes) onBend(null) else if (sideways) onSwiped((at.x - down.position.x) / size.width)
    }
    if (swipes && !sideways && at.y - down.position.y > PULL_TO_LEAVE.toPx()) onLeave()
}

@Composable
private fun AllVisualizers(current: VisualizerChoice, onShow: (VisualizerChoice) -> Unit) = shownVisualizers.forEach { choice ->
    TickRow(choice.label, choice == current, "Show ${choice.label}") { onShow(choice) }
    BasicText(choice.about, style = RelayType.Metadata, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp))
}

@Composable
private fun VisualizerOptions(appearance: Appearance, current: VisualizerChoice, onChange: (Appearance) -> Unit) {
    val look = appearance.lookOf(current)
    fun save(changed: VisualizerLook) = onChange(appearance.withLook(changed))
    Column(Modifier.padding(horizontal = 16.dp)) {
        current.own?.let { own ->
            StepSlider(own.label.lowercase(), "${look.shownAmount}", look.shownAmount, own.range, own.step) { save(look.copy(amount = it)) }
        }
        Setting("colours") {
            FlowRow { VisualizerColours.entries.forEach { ColourRow(it, look) { save(look.copy(colours = it)) } } }
        }
        if (look.colours == VisualizerColours.OWN) OWN_COLOURS.forEachIndexed { index, (name, strength) ->
            val hue = hueOf(Color(look.own[index] or (0xFF shl 24)))
            StepSlider(name, "$hue°", hue, 0..350, 10) { to ->
                save(look.copy(own = look.own.toMutableList().also { it[index] = colourOf(to, strength) }))
            }
        }
        StepSlider("how strongly it reacts", "${look.reaction}%", look.reaction, LOOK_REACTION, 10) { save(look.copy(reaction = it)) }
        StepSlider("speed", "${look.speed}%", look.speed, LOOK_SPEED, 10) { save(look.copy(speed = it)) }
        StepSlider("kick on the beat", "${look.beat}%", look.beat, LOOK_BEAT, 10) { save(look.copy(beat = it)) }
    }
    CompositionLocalProvider(LocalInSheet provides true) {
        val places = listOf("nowhere else", "on the cover", "behind the player")
        val place = if (appearance.visualizer == VisualizerChoice.OFF) 0 else if (appearance.visualizerFills) 2 else 1
        PickerRow("also shows", places, places[place], "Choose where else the visualiser shows", name = { it }) {
            val to = places.indexOf(it)
            onChange(
                if (to == 0) appearance.copy(visualizer = VisualizerChoice.OFF)
                else appearance.copy(visualizer = current, visualizerFills = to == 2),
            )
        }
        PickerRow("changes by itself", VisualizerChange.entries, appearance.visualizerChange, "Choose when the next visualiser comes", name = { it.label }) {
            onChange(appearance.copy(visualizerChange = it))
        }
        PickerRow("detail", VisualizerDetail.entries, appearance.visualizerDetail, "Choose how finely it is drawn", name = { it.label }) {
            onChange(appearance.copy(visualizerDetail = it))
        }
        val name = newLookName(current, appearance.savedLooks)
        OptionRow("keep these settings as a look", "Save as $name under packs", { onChange(appearance.withSavedLook(look.copy(name = name))) }, value = name)
        OptionRow("back to the usual settings", "Reset ${current.label}", { save(VisualizerLook(current)) }, value = "", enabled = look != VisualizerLook(current))
    }
}

/** The first number that isn't taken. */
internal fun newLookName(choice: VisualizerChoice, saved: List<VisualizerLook>): String {
    val taken = saved.map { it.name }.toSet()
    return generateSequence(1) { it + 1 }.map { "${choice.label} $it" }.first { it !in taken }
}

@Composable
private fun ColourRow(colours: VisualizerColours, look: VisualizerLook, onChoose: () -> Unit) {
    val chosen = look.colours == colours
    val shown = look.copy(colours = colours).palette(RelayColors.Signal, RelayPresentation.coverColor)
    Row(
        Modifier
            .heightIn(min = 48.dp)
            .selectable(chosen, role = Role.RadioButton, onClick = onChoose)
            .padding(end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.border(1.dp, if (chosen) RelayColors.Signal else RelayColors.Line).padding(3.dp)) {
            shown.forEach { Box(Modifier.size(12.dp, 20.dp).background(it)) }
        }
        BasicText(
            colours.label.lowercase(),
            style = RelayType.Metadata.copy(color = if (chosen) RelayColors.Signal else RelayColors.Paper),
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** Each of the three own colours keeps its lightness, so that they always go from dark to light. */
private val OWN_COLOURS = listOf("dark colour" to (0.85f to 0.22f), "middle colour" to (0.85f to 0.55f), "light colour" to (0.9f to 0.8f))

private fun colourOf(hue: Int, strength: Pair<Float, Float>): Int = Color.hsl(hue.toFloat(), strength.first, strength.second).let {
    ((it.red * 255).roundToInt() shl 16) or ((it.green * 255).roundToInt() shl 8) or (it.blue * 255).roundToInt()
}

/** In steps of ten degrees. */
internal fun hueOf(color: Color): Int {
    val most = maxOf(color.red, color.green, color.blue)
    val room = most - minOf(color.red, color.green, color.blue)
    if (room == 0f) return 0
    val sixth = when (most) {
        color.red -> ((color.green - color.blue) / room).mod(6f)
        color.green -> (color.blue - color.red) / room + 2f
        else -> (color.red - color.green) / room + 4f
    }
    return (sixth * 6f).roundToInt().mod(36) * 10
}

@Composable
private fun PackList(appearance: Appearance, packs: VisualizerPacks, onChange: (Appearance) -> Unit, onApply: (VisualizerLook) -> Unit) {
    CompositionLocalProvider(LocalInSheet provides true) {
        if (appearance.savedLooks.isNotEmpty()) {
            PackHeading("my looks", null)
            appearance.savedLooks.forEach { look ->
                LookRow(look, onApply) { onChange(appearance.copy(savedLooks = appearance.savedLooks - look)) }
            }
        }
        BUILT_IN_PACKS.forEach { pack ->
            PackHeading(pack.name, "comes with Relay")
            pack.looks.forEach { LookRow(it, onApply) }
        }
        appearance.visualizerPacks.forEach { pack ->
            PackHeading(pack.name, pack.author.ifEmpty { null }?.let { "by $it" }) { onChange(appearance.withoutPack(pack.id)) }
            pack.looks.forEach { LookRow(it, onApply) }
        }
        PackHeading("get more", "Packs only hold settings and colours, never code.")
        packs.offered.forEach { offer ->
            val have = appearance.visualizerPacks.firstOrNull { it.id == offer.entry.id }
            if (have == null || have.version.toString() != offer.entry.version) OptionRow(
                offer.entry.name,
                "Get ${offer.entry.name} from ${offer.repository.name}",
                { packs.onGet(offer) },
                value = if (have == null) "get" else "update",
                enabled = !packs.busy,
            )
        }
        packs.onAddFile?.let { OptionRow("add a pack from a file", "Choose a visualiser pack file", it) }
        if (packs.offered.isEmpty()) BasicText(
            "Your extension repositories offer no visualiser packs yet.",
            style = RelayType.Metadata,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun PackHeading(name: String, detail: String?, onRemove: (() -> Unit)? = null) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp, top = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        BasicText(name.lowercase(), style = RelayType.Track.copy(color = RelayColors.Signal), modifier = Modifier.semantics { heading() })
        detail?.let { BasicText(it, style = RelayType.Metadata) }
    }
    onRemove?.let { RelayIconButton(RelayIcons.Close, "Remove $name", it, tint = RelayColors.Muted) }
}

@Composable
private fun LookRow(look: VisualizerLook, onApply: (VisualizerLook) -> Unit, onRemove: (() -> Unit)? = null) {
    val drawn = look.visualizer in shownVisualizers
    Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            OptionRow(look.name.ifEmpty { look.visualizer.label }, "Show ${look.name}", { onApply(look) }, value = if (drawn) look.visualizer.label else "needs Android 13", enabled = drawn)
        }
        onRemove?.let { RelayIconButton(RelayIcons.Close, "Remove ${look.name}", it, tint = RelayColors.Muted) }
    }
}
