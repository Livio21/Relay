package dev.relay.music

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.relay.music.model.Track
import dev.relay.music.player.PressPoint
import dev.relay.music.playback.PlaybackState
import dev.relay.music.haptics.LocalRelayHaptics
import dev.relay.music.settings.FontChoice
import dev.relay.music.settings.TextWeight
import dev.relay.music.settings.TitleCase
import dev.relay.music.settings.AccentChoice
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.BEAT_STRENGTH_PERCENT
import dev.relay.music.settings.BackgroundChoice
import dev.relay.music.settings.COVER_HDR_PERCENT
import dev.relay.music.settings.LandscapeChoice
import dev.relay.music.settings.LibraryDensity
import dev.relay.music.settings.LyricsSize
import dev.relay.music.settings.PlayerLayoutChoice
import dev.relay.music.settings.TEXT_SIZE_PERCENT
import dev.relay.music.settings.SeekColour
import dev.relay.music.settings.SeekStyle
import dev.relay.music.settings.WidgetColour
import dev.relay.music.settings.SeekThickness
import dev.relay.music.settings.TintStrength
import dev.relay.music.settings.VisualizerChoice
import dev.relay.music.settings.WheelStep
import dev.relay.music.wallpaper.SampleAudioFrame
import dev.relay.music.ui.RelayBackdrop
import dev.relay.music.ui.RelayChrome
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.TintPlace
import dev.relay.music.ui.readableOn
import dev.relay.music.ui.relayBorder
import dev.relay.music.ui.screenHasHdr
import kotlin.math.roundToInt

/** The part of Relay that the preview shows: always the one the last touched setting changes. */
internal enum class PreviewOf { PLAYER, SIDEWAYS, LIBRARY, LYRICS, MOTION, TITLE }

/** The listener's own choices for how Relay looks, under a preview that stays in view. */
@Composable
internal fun AppearanceScreen(
    /** The appearance page itself, or one of [APPEARANCE_PAGES] except the cover, which has its own. */
    page: SettingsSubmenu,
    appearance: Appearance,
    player: PlayerFunctions,
    albums: List<AlbumGroup>,
    onChange: (Appearance) -> Unit,
    onPickPicture: (() -> Unit)?,
    onOpen: (SettingsSubmenu) -> Unit,
    hasWidget: Boolean = false,
    hasHdr: Boolean = screenHasHdr(),
) {
    var preview by remember { mutableStateOf(if (page == SettingsSubmenu.PAGES) PreviewOf.LIBRARY else PreviewOf.PLAYER) }
    var turned by remember { mutableIntStateOf(0) }
    fun change(shows: PreviewOf, to: Appearance) {
        preview = shows
        if (shows == PreviewOf.MOTION) turned++
        onChange(to)
    }
    val title: @Composable () -> Unit = { PageTitle(page.title, Modifier.padding(horizontal = 16.dp)) }
    val picture: @Composable (Modifier) -> Unit = { AppearancePreview(preview, turned, appearance, player, albums, it) }
    val choices: @Composable (Modifier) -> Unit = {
        Column(it.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            when (page) {
                SettingsSubmenu.COLOURS -> ColourChoices(appearance, ::change, onPickPicture, hasWidget)
                SettingsSubmenu.PLAYER -> PlayerChoices(appearance, ::change)
                SettingsSubmenu.LIGHT -> LightChoices(appearance, ::change, hasHdr, player.held.onOpenVisualizer)
                SettingsSubmenu.PAGES -> PageChoices(appearance, ::change)
                else -> AppearanceGroups(appearance, ::change, onOpen)
            }
        }
    }
    if (LocalLandscape.current) {
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.width(330.dp)) {
                title()
                picture(Modifier.padding(horizontal = 16.dp).weight(1f, fill = false).aspectRatio(PREVIEW_SHAPE))
            }
            choices(Modifier.weight(1f))
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            title()
            picture(Modifier.padding(horizontal = 16.dp).fillMaxWidth().aspectRatio(PREVIEW_SHAPE))
            choices(Modifier.padding(top = 8.dp).weight(1f))
        }
    }
}

/** The five pages with the settings, each with what it is about. */
@Composable
private fun AppearanceGroups(appearance: Appearance, change: (PreviewOf, Appearance) -> Unit, onOpen: (SettingsSubmenu) -> Unit) {
    APPEARANCE_PAGES.forEach { page ->
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .semantics { contentDescription = "Open ${page.title} settings" }
                .clickable(role = Role.Button) { onOpen(page) }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                BasicText(page.title, style = RelayType.HeroArtist.copy(color = RelayColors.Paper))
                BasicText(page.holds, style = RelayType.Metadata)
            }
            RelayIcon(icon = RelayIcons.ChevronRight, description = null, tint = RelayColors.Muted, size = 20.dp)
        }
        Rule()
    }
    // The picture stays stored, so choosing it again needs no new pick. What was picked for single albums stays too.
    Choice("Reset to theme", null) { change(PreviewOf.PLAYER, Appearance(picture = appearance.picture, albumMaterials = appearance.albumMaterials, albumDepths = appearance.albumDepths, savedLooks = appearance.savedLooks, visualizerPacks = appearance.visualizerPacks)) }
}

private val SettingsSubmenu.holds
    get() = when (this) {
        SettingsSubmenu.COLOURS -> "background, album colour, accent"
        SettingsSubmenu.PLAYER -> "layout, seek bar, artist picture"
        SettingsSubmenu.COVER -> "material, wear, depth, tilt"
        SettingsSubmenu.LIGHT -> "HDR, visualiser, low notes"
        else -> "library view, font and text, movement"
    }

@Composable
private fun ColourChoices(appearance: Appearance, change: (PreviewOf, Appearance) -> Unit, onPickPicture: (() -> Unit)?, hasWidget: Boolean) {
    Setting("background") {
        BackgroundChoice.entries.forEach { choice ->
            if (choice == BackgroundChoice.PICTURE && onPickPicture == null) return@forEach
            Choice(choice.label, appearance.background == choice) {
                // A picture picked before is used again. Without one, the picker sets the choice once a picture is in.
                if (choice == BackgroundChoice.PICTURE && !RelayPresentation.hasOwnPicture) onPickPicture?.invoke()
                else change(PreviewOf.PLAYER, appearance.copy(background = choice))
            }
        }
        if (appearance.background == BackgroundChoice.PICTURE && RelayPresentation.hasOwnPicture && onPickPicture != null) {
            Choice("Change picture", null, onClick = onPickPicture)
        }
    }
    // A picture that is gone leaves the theme's own background, where the strength still counts.
    if (appearance.background != BackgroundChoice.STILL && RelayPresentation.ownPicture == null) Setting("album colour strength") {
        TintStrength.entries.forEach {
            Choice(it.label, appearance.tintStrength == it) { change(PreviewOf.PLAYER, appearance.copy(tintStrength = it)) }
        }
    }
    Setting("accent colour") {
        AccentChoice.entries.forEach {
            val pick = { change(PreviewOf.PLAYER, appearance.copy(accent = it)) }
            val color = it.argb
            if (color == null) Choice(it.label, appearance.accent == it, onClick = pick)
            else Swatch(it.label, Color(color).readableOn(listOf(RelayColors.Ink, RelayColors.Panel)), appearance.accent == it, pick)
        }
    }
    if (hasWidget) Setting("home screen widget") {
        WidgetColour.entries.forEach { Choice(it.label, appearance.widgetColour == it) { change(PreviewOf.PLAYER, appearance.copy(widgetColour = it)) } }
    }
}

@Composable
private fun PlayerChoices(appearance: Appearance, change: (PreviewOf, Appearance) -> Unit) {
    Setting("layout") {
        PlayerLayoutChoice.entries.forEach {
            Choice(it.label, appearance.playerLayout == it) { change(PreviewOf.PLAYER, appearance.withLayout(it)) }
        }
    }
    if (RelayPresentation.layout.hasWheel) Setting("wheel steps") {
        WheelStep.entries.forEach {
            Choice("${it.size}%", appearance.wheelStep == it) { change(PreviewOf.PLAYER, appearance.copy(wheelStep = it)) }
        }
    }
    Setting("landscape opens on") {
        LandscapeChoice.entries.forEach {
            Choice(it.label, appearance.landscape == it) { change(PreviewOf.SIDEWAYS, appearance.copy(landscape = it)) }
        }
    }
    SwitchRow("artist picture", appearance.artistPicture) { change(PreviewOf.PLAYER, appearance.copy(artistPicture = it)) }
    Setting("seek bar") {
        SeekStyle.entries.forEach { Choice(it.label, appearance.seekStyle == it) { change(PreviewOf.PLAYER, appearance.copy(seekStyle = it)) } }
    }
    SeekLine(handle = true, height = 28.dp) { 0.4f }
    Setting("seek bar thickness") {
        SeekThickness.entries.forEach { Choice(it.label, appearance.seekThickness == it) { change(PreviewOf.PLAYER, appearance.copy(seekThickness = it)) } }
    }
    Setting("seek bar colour") {
        SeekColour.entries.forEach { Choice(it.label, appearance.seekColour == it) { change(PreviewOf.PLAYER, appearance.copy(seekColour = it)) } }
    }
}

/** All that shines or moves with the music. What needs HDR switches it on. */
@Composable
internal fun LightChoices(appearance: Appearance, change: (PreviewOf, Appearance) -> Unit, hasHdr: Boolean, onOpenVisualizer: (() -> Unit)? = null) {
    if (hasHdr) {
        SwitchRow("HDR", appearance.coverHdr) { change(PreviewOf.PLAYER, appearance.copy(coverHdr = it)) }
        Note("Makes the shine on the cover and the flow visualiser brighter than white on now playing. The rest of the screen may look darker.")
        if (appearance.coverHdr) {
            val hdr = appearance.coverHdrPercent
            StepSlider("HDR brightness", "$hdr% of white", hdr, COVER_HDR_PERCENT, 20) { change(PreviewOf.PLAYER, appearance.copy(coverHdrPercent = it)) }
        }
        SwitchRow("HDR follows low notes", appearance.beatLight && appearance.coverHdr) {
            change(PreviewOf.PLAYER, appearance.copy(beatLight = it, coverHdr = it || appearance.coverHdr))
        }
        if (!appearance.coverHdr) Note("Switches on HDR as well.")
    }
    val canTap = LocalRelayHaptics.current.canTapBeats
    if (canTap) SwitchRow("vibration follows low notes", appearance.beatTaps) { change(PreviewOf.PLAYER, appearance.copy(beatTaps = it)) }
    if (canTap && appearance.beatTaps || hasHdr && appearance.beatLight && appearance.coverHdr) {
        val strength = appearance.beatStrengthPercent
        StepSlider("strength on low notes", "$strength%", strength, BEAT_STRENGTH_PERCENT, 10) { change(PreviewOf.PLAYER, appearance.copy(beatStrengthPercent = it)) }
        Note("Only while now playing is open, and not while the phone lies flat.")
    }
    Setting("visualiser on now playing") {
        (listOf(VisualizerChoice.OFF) + shownVisualizers).forEach {
            Choice(it.label.replaceFirstChar(Char::uppercase), appearance.visualizer == it) { change(PreviewOf.PLAYER, appearance.copy(visualizer = it)) }
        }
    }
    if (appearance.visualizer != VisualizerChoice.OFF) Setting("where it shows") {
        listOf("On the cover" to false, "Whole screen" to true).forEach { (label, fills) ->
            Choice(label, appearance.visualizerFills == fills) { change(PreviewOf.PLAYER, appearance.copy(visualizerFills = fills)) }
        }
    }
    SwitchRow("visualiser behind page titles", appearance.titleVisualizer) { change(PreviewOf.TITLE, appearance.copy(titleVisualizer = it)) }
    onOpenVisualizer?.let { SettingRow("visualiser on the whole screen", "options and packs", "Open the visualiser, its options and packs", onClick = it) }
}

@Composable
private fun PageChoices(appearance: Appearance, change: (PreviewOf, Appearance) -> Unit) {
    Setting("library view") {
        LibraryDensity.entries.forEach {
            Choice(it.choiceLabel, appearance.libraryView == it) { change(PreviewOf.LIBRARY, appearance.copy(libraryView = it)) }
        }
    }
    Setting("font") {
        FontChoice.entries.forEach {
            Choice(it.label, appearance.font == it) { change(PreviewOf.PLAYER, appearance.copy(font = it)) }
        }
    }
    Setting("text weight") {
        TextWeight.entries.forEach {
            Choice(it.label, appearance.textWeight == it) { change(PreviewOf.PLAYER, appearance.copy(textWeight = it)) }
        }
    }
    val textSize = (RelayChrome.typeScale * 100).roundToInt()
    StepSlider("text size", "$textSize%", textSize, TEXT_SIZE_PERCENT, TEXT_STEP) { change(PreviewOf.LIBRARY, appearance.copy(textSizePercent = it)) }
    Setting("lyrics size") {
        LyricsSize.entries.forEach {
            Choice(it.label, appearance.lyricsSize == it) { change(PreviewOf.LYRICS, appearance.copy(lyricsSize = it)) }
        }
    }
    Setting("capitals in titles") {
        TitleCase.entries.forEach {
            Choice(it.label, appearance.titleCase == it) { change(PreviewOf.LIBRARY, appearance.copy(titleCase = it)) }
        }
    }
    SwitchRow("less movement between pages", appearance.reducedMotion) { change(PreviewOf.MOTION, appearance.copy(reducedMotion = it)) }
}

/** A line that says more about the setting above it. */
@Composable
internal fun Note(text: String) = BasicText(text, style = RelayType.Metadata, modifier = Modifier.padding(top = 4.dp, bottom = 4.dp))

@Composable
internal fun Setting(name: String, enabled: Boolean = true, choices: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 14.dp).alpha(if (enabled) 1f else 0.35f)) {
        BasicText(name, style = RelayType.Metadata.copy(fontSize = RelayType.Metadata.fontSize * 1.25f))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) { choices() }
    }
}

/** One choice as plain text, in the accent colour when it is the current one. Null [selected] makes it an action. */
@Composable
internal fun Choice(label: String, selected: Boolean?, enabled: Boolean = true, onClick: () -> Unit) {
    val pressed = if (selected == null) Modifier.clickable(enabled, role = Role.Button, onClick = onClick)
    else Modifier.selectable(selected, enabled, Role.RadioButton, onClick = onClick)
    Box(pressed.heightIn(min = 48.dp).widthIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
        BasicText(
            label,
            style = RelayType.HeroArtist.copy(
                color = if (selected == true) RelayColors.Signal else RelayColors.Paper,
                fontSize = RelayType.HeroArtist.fontSize * 0.88f,
            ),
        )
    }
}

@Composable
internal fun Swatch(label: String, color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label }
            .then(if (selected) Modifier.border(2.dp, RelayColors.Paper) else Modifier)
            .padding(8.dp)
            .background(color),
    )
}

/**
 * Relay's real screens at a smaller scale, with the current song, so the preview can't differ
 * from what the setting does. It can't be pressed.
 */
@Composable
private fun AppearancePreview(
    shows: PreviewOf,
    turned: Int,
    appearance: Appearance,
    player: PlayerFunctions,
    albums: List<AlbumGroup>,
    modifier: Modifier,
) {
    val playback = player.playback.takeIf { it.currentTrack != null } ?: SAMPLE_PLAYBACK
    val shown = previewPlayer(playback, player.artistPicture, appearance)
    val cover = playback.currentTrack?.artworkUri
    val library: @Composable () -> Unit = {
        AtWidth(UPRIGHT) { AlbumBrowser(albums.take(9), "Your albums show here.", {}, appearance.libraryView) }
    }
    val sideways: @Composable () -> Unit = {
        AtWidth(SIDEWAYS) { CompositionLocalProvider(LocalLandscape provides true) { PlayingScreen(shown) } }
    }
    val playing: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.aspectRatio(SIDEWAYS_SHAPE)) { sideways() }
        }
    }
    Box(modifier.relayBorder().clipToBounds()) {
        Box(Modifier.fillMaxSize().clearAndSetSemantics { contentDescription = "Preview" }) {
            val tint = when (shows) {
                PreviewOf.LIBRARY -> TintPlace.LIBRARY
                PreviewOf.LYRICS -> TintPlace.LYRICS
                else -> TintPlace.PLAYING
            }
            val sound = LocalSound.current
            CompositionLocalProvider(
                LocalFlowSurface provides null,
                // Without music a still sample shows what the pictures look like.
                LocalSound provides if (sound.playing && sound.frame != null) sound else Sound(playing = true) { SampleAudioFrame },
            ) {
                RelayBackdrop(cover, { tint.strength(appearance.tintStrength) }, Modifier.matchParentSize())
                when (shows) {
                    PreviewOf.PLAYER -> playing()
                    PreviewOf.LIBRARY -> library()
                    PreviewOf.TITLE -> AtWidth(UPRIGHT) {
                        Box(Modifier.fillMaxWidth().height(titleBandHeight()), contentAlignment = Alignment.BottomStart) {
                            if (appearance.titleVisualizer) TitleSoundPicture(Modifier.matchParentSize())
                            BasicText("library", style = RelayType.SectionTitle, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                    PreviewOf.LYRICS -> AtWidth(UPRIGHT) {
                        Lyrics(previewPlayer(playback.copy(positionMs = SAMPLE_LINE_MS, isPlaying = false), null, appearance))
                    }
                    PreviewOf.SIDEWAYS -> Box(Modifier.fillMaxSize().padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.aspectRatio(SIDEWAYS_SHAPE).border(1.dp, RelayColors.Muted).padding(1.dp).clipToBounds()) {
                            if (appearance.landscape == LandscapeChoice.PLAYER) sideways()
                            else AtWidth(SIDEWAYS) {
                                val tracks = albums.mapNotNull { it.tracks.firstOrNull() }.take(7).ifEmpty { playback.queue }
                                CoverFlow(tracks, tracks.size / 2, {}, {})
                            }
                        }
                    }
                    PreviewOf.MOTION -> AnimatedContent(
                        turned % 2 == 1,
                        transitionSpec = {
                            if (appearance.reducedMotion) fadeIn(tween(220)) togetherWith ExitTransition.None
                            else slideInHorizontally(tween(420)) { it } togetherWith slideOutHorizontally(tween(420)) { -it }
                        },
                        label = "page motion",
                    ) { open -> if (open) playing() else library() }
                }
            }
        }
        // Takes every touch, so nothing in the preview can play, open or scroll.
        Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { } })
    }
}

/** Draws [content] as if it had a screen this wide, scaled to the room there is. */
@Composable
internal fun AtWidth(width: Dp, content: @Composable () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density * (maxWidth / width), density.fontScale)) {
        Box(Modifier.fillMaxSize()) { content() }
    }
}

/** Every control is shown and none of them does anything. */
internal fun previewPlayer(playback: PlaybackState, artistPicture: String?, appearance: Appearance) = PlayerFunctions(
    playback = playback,
    lyricsText = SAMPLE_LYRICS,
    artistPicture = artistPicture,
    held = HeldOptions(visualizer = appearance.visualizer, visualizerFills = appearance.visualizerFills),
    presses = PressPoint.entries.associateWith { {} },
    onSeekTo = {},
    volume = 60,
)

private val BackgroundChoice.label
    get() = when (this) {
        BackgroundChoice.THEME -> "Theme"
        BackgroundChoice.ALBUM -> "Album"
        BackgroundChoice.STILL -> "Still"
        BackgroundChoice.PICTURE -> "My picture"
    }

private val TintStrength.label
    get() = when (this) {
        TintStrength.LIGHT -> "Light"
        TintStrength.SOFT -> "Soft"
        TintStrength.STRONG -> "Strong"
    }

internal val AccentChoice.label
    get() = when (this) {
        AccentChoice.THEME -> "Theme"
        AccentChoice.BLUE -> "Blue"
        AccentChoice.GREEN -> "Green"
        AccentChoice.PINK -> "Pink"
        AccentChoice.COVER -> "From cover"
    }

/** Lagoon is built round its window, so it opens with a picture in it. Its own buttons bring the large cover back. */
internal fun Appearance.withLayout(layout: PlayerLayoutChoice): Appearance {
    val opens = layout == PlayerLayoutChoice.LAGOON && playerLayout != layout && visualizer == VisualizerChoice.OFF
    return copy(playerLayout = layout, visualizer = if (opens) VisualizerChoice.FLOW else visualizer)
}

internal val PlayerLayoutChoice.label
    get() = when (this) {
        PlayerLayoutChoice.THEME -> "Theme"
        PlayerLayoutChoice.STANDARD -> "Standard"
        PlayerLayoutChoice.WHEEL -> "Wheel"
        PlayerLayoutChoice.CASSETTE -> "Cassette"
        PlayerLayoutChoice.POCKET -> "Pocket"
        PlayerLayoutChoice.LAGOON -> "Lagoon"
    }

private val LandscapeChoice.label get() = if (this == LandscapeChoice.PLAYER) "Player" else "Cover Flow"

private val LyricsSize.label
    get() = when (this) {
        LyricsSize.SMALL -> "Small"
        LyricsSize.MEDIUM -> "Medium"
        LyricsSize.LARGE -> "Large"
    }

internal val LibraryDensity.choiceLabel
    get() = when (this) {
        LibraryDensity.THREE -> "3 across"
        LibraryDensity.TWO -> "2 across"
        LibraryDensity.LIST -> "List"
    }

private const val TEXT_STEP = 5
private const val PREVIEW_SHAPE = 268f / 176f
private const val SIDEWAYS_SHAPE = 2.1f
internal val UPRIGHT = 390.dp
private val SIDEWAYS = 660.dp

private const val SAMPLE_LINE_MS = 6_000L
private const val SAMPLE_LYRICS = "[00:00.00]The words before\n[00:05.00]The line being sung\n[00:10.00]The words that follow\n[00:15.00]And the ones after"
internal val SAMPLE_PLAYBACK = PlaybackState(
    queue = listOf(Track("preview", "preview", "", "Song title", "Artist")),
    currentIndex = 0,
    positionMs = 60_000,
    durationMs = 200_000,
)
