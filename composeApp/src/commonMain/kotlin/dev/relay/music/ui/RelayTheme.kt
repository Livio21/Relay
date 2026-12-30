package dev.relay.music.ui

import dev.relay.music.settings.PlayerLayoutChoice
import dev.relay.music.settings.WheelStep
import dev.relay.music.player.PlayerLayout
import dev.relay.music.player.LagoonLayout
import dev.relay.music.player.PocketLayout
import dev.relay.music.player.CassetteLayout
import dev.relay.music.player.WheelLayout
import dev.relay.music.player.StandardLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.Modifier
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import dev.relay.music.extension.ThemePack
import dev.relay.music.extension.ThemeFill
import dev.relay.music.extension.ThemeFont
import dev.relay.music.extension.ThemeIconSet
import dev.relay.music.extension.ThemeEffect
import dev.relay.music.extension.ThemeEffectKind
import dev.relay.music.extension.ThemeBackground
import dev.relay.music.extension.ThemeLibraryLayout
import dev.relay.music.extension.ThemePlayerLayout
import dev.relay.music.extension.ThemeTransportLayout
import dev.relay.music.extension.ThemeShadow
import dev.relay.music.extension.validate
import dev.relay.music.haptics.HapticAction
import dev.relay.music.settings.AccentChoice
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.BackgroundChoice
import dev.relay.music.settings.CoverMaterial
import dev.relay.music.settings.CoverTurn
import dev.relay.music.settings.LyricsSize
import dev.relay.music.settings.FontChoice
import dev.relay.music.settings.OWN_PICTURE_PACK
import dev.relay.music.settings.SeekColour
import dev.relay.music.settings.SeekStyle
import dev.relay.music.settings.SeekThickness
import dev.relay.music.settings.TintStrength
import dev.relay.music.settings.TitleCase
import dev.relay.music.settings.VisualizerDetail
import dev.relay.music.settings.VisualizerLook
import dev.relay.music.haptics.HapticPattern

/**
 * Snapshot-state palette: applying a Theme Pack mutates these and every composable reading
 * them recomposes. Defaults are Relay's fixed design tokens.
 */
object RelayColors {
    var Ink by mutableStateOf(DEFAULT_INK); internal set
    var Panel by mutableStateOf(DEFAULT_PANEL); internal set
    var Line by mutableStateOf(DEFAULT_LINE); internal set
    var Paper by mutableStateOf(DEFAULT_PAPER); internal set
    var Muted by mutableStateOf(DEFAULT_MUTED); internal set
    internal var themeSignal by mutableStateOf(DEFAULT_SIGNAL)
    /** The accent colour: the listener's own pick, or else the theme's. */
    val Signal: Color get() = RelayPresentation.accent ?: themeSignal
    var Danger by mutableStateOf(DEFAULT_DANGER); internal set
}

/** Bounded presentation tokens. Theme packs select values; they never supply UI code. */
object RelayChrome {
    var borderWidth by mutableStateOf(1.dp); internal set
    var cornerRadius by mutableStateOf(0.dp); internal set
    /** Buttons may round differently from panels; -1 inherits the panel radius. */
    var buttonRadiusDpRaw by mutableStateOf(-1); internal set
    var fill by mutableStateOf(ThemeFill.OUTLINE); internal set
    var shadow by mutableStateOf(ThemeShadow.NONE); internal set
    var contentFont by mutableStateOf(ThemeFont.SANS); internal set
    var utilityFont by mutableStateOf(ThemeFont.MONO); internal set
    var iconSet by mutableStateOf(ThemeIconSet.TEXT); internal set
    var titleUppercase by mutableStateOf(false); internal set
    internal var themeTypeScale by mutableStateOf(1f)
    internal var chosenTypeScale by mutableStateOf<Float?>(null)
    internal var fontChoice by mutableStateOf(FontChoice.THEME)
    internal var weightShift by mutableStateOf(0)
    internal var titleCase by mutableStateOf(TitleCase.THEME)
    /** The listener's own font for all text, or null for the theme's two. */
    internal val chosenFont: FontFamily?
        get() = when (fontChoice) {
            FontChoice.THEME -> null
            FontChoice.INTER -> RelayFonts.sans
            FontChoice.GROTESK, FontChoice.READABLE -> RelayFonts.extra ?: RelayFonts.sans
            FontChoice.SYSTEM -> FontFamily.Default
            FontChoice.SERIF -> FontFamily.Serif
            FontChoice.MONO -> FontFamily.Monospace
        }
    val typeScale: Float get() = chosenTypeScale ?: themeTypeScale

    val buttonRadius: Dp
        get() = (if (buttonRadiusDpRaw < 0) cornerRadius.value else buttonRadiusDpRaw.toFloat()).dp
}

/** Per-action haptic remapping supplied by the active pack; null means use host defaults. */
object RelayHaptics {
    private var overrides by mutableStateOf(emptyMap<HapticAction, HapticPattern>())

    fun patternFor(action: HapticAction): HapticPattern? = overrides[action]

    internal fun replace(newOverrides: Map<HapticAction, HapticPattern>) {
        overrides = newOverrides
    }
}

/** Effects remain host-rendered, bounded data; Theme Packs cannot provide rendering code. */
object RelayPresentation {
    var libraryLayout by mutableStateOf(ThemeLibraryLayout.LIST); internal set
    var playerLayout by mutableStateOf(ThemePlayerLayout.STANDARD); internal set
    /** The playing screen's layout from the theme, and the listener's own pick over it. */
    var themeLayout by mutableStateOf(StandardLayout); internal set
    var wheelStep by mutableStateOf(WheelStep.ONE); internal set
    var layoutChoice by mutableStateOf(PlayerLayoutChoice.THEME); internal set
    var transportLayout by mutableStateOf(ThemeTransportLayout.CENTERED_ICONS); internal set
    var showIndexRail by mutableStateOf(true); internal set
    var background by mutableStateOf(ThemeBackground.ARTWORK_BLEED); internal set
    var backgroundChoice by mutableStateOf(BackgroundChoice.THEME); internal set
    var tintStrength by mutableStateOf(TintStrength.SOFT); internal set
    internal var pictureName by mutableStateOf<String?>(null)
    internal var accentChoice by mutableStateOf(AccentChoice.THEME)
    internal var seekStyle by mutableStateOf(SeekStyle.HANDLE)
    internal var seekThickness by mutableStateOf(SeekThickness.MEDIUM)
    internal var seekColour by mutableStateOf(SeekColour.ACCENT)
    /** The strongest colour in the current cover, or null when it has none. */
    internal var coverColor by mutableStateOf<Color?>(null)
    /** The cover as a small square, while a visualizer that uses it is chosen. */
    internal var coverPicture by mutableStateOf<ImageBitmap?>(null)
    /** How every visualizer looks, and how finely it is drawn. */
    internal var looks by mutableStateOf<List<VisualizerLook>>(emptyList())
    internal var visualizerDetail by mutableStateOf(VisualizerDetail.AUTO)
    /** True when pages should change without sliding. */
    var reducedMotion by mutableStateOf(false); internal set
    internal var coverMaterial by mutableStateOf(CoverMaterial.CD_CASE)
    internal var coverShine by mutableStateOf(1f)
    internal var coverWear by mutableStateOf(0f)
    /** How many times normal white the brightest light on a cover may be, or null without HDR. */
    internal var coverHdr by mutableStateOf<Float?>(null)
    /** How bright that light is right now, in the screen's own scale: 1 is normal white. [CoverBrightness] sets it. */
    internal var coverBrightest by mutableStateOf(1f)
    /** How much of the light above white the music leaves right now, from 0 to 1. */
    internal var beatLight by mutableStateOf(1f)
    internal var coverTouch by mutableStateOf(CoverTurn())
    internal var coverPhone by mutableStateOf(CoverTurn())
    /** Size of the current lyric line, in sp. */
    var lyricsSize by mutableStateOf(LyricsSize.MEDIUM.sp); internal set
    var backgroundAsset by mutableStateOf<String?>(null); internal set
    var effects by mutableStateOf<List<ThemeEffect>>(emptyList()); internal set
    var activePackId by mutableStateOf<String?>(null); internal set

    /** The accent the listener picked, made light or dark enough to read. Null keeps the theme's. */
    internal val accent: Color?
        get() = when (accentChoice) {
            AccentChoice.THEME -> null
            AccentChoice.COVER -> coverColor
            else -> accentChoice.argb?.let { Color(it) }
        }?.readableOn(listOf(RelayColors.Ink, RelayColors.Panel))

    /** The listener's own picture, or null when it isn't chosen or its file is gone. */
    internal val ownPicture: String?
        get() = if (backgroundChoice == BackgroundChoice.PICTURE) storedPicture() else null
    internal val hasOwnPicture: Boolean get() = storedPicture() != null

    private fun storedPicture() = localThemeImage(assetResolver(OWN_PICTURE_PACK, pictureName))

    /** The theme's background after the user's own choice. */
    val shownBackground: ThemeBackground
        get() = when (backgroundChoice) {
            BackgroundChoice.ALBUM -> ThemeBackground.ARTWORK_BLEED
            BackgroundChoice.STILL -> background.takeIf { it == ThemeBackground.ASSET } ?: ThemeBackground.NONE
            else -> background
        }

    val layout: PlayerLayout
        get() = layoutOf(layoutChoice)

    fun layoutOf(choice: PlayerLayoutChoice): PlayerLayout = when (choice) {
        PlayerLayoutChoice.THEME -> themeLayout
        PlayerLayoutChoice.STANDARD -> StandardLayout
        PlayerLayoutChoice.WHEEL -> WheelLayout
        PlayerLayoutChoice.CASSETTE -> CassetteLayout
        PlayerLayoutChoice.POCKET -> PocketLayout
        PlayerLayoutChoice.LAGOON -> LagoonLayout
    }

    /**
     * Host-supplied resolver turning a validated pack asset token into a renderable URI.
     * Shared code never touches storage itself. Settable by platform hosts only at startup.
     */
    var assetResolver: (packId: String?, token: String?) -> String?
        by mutableStateOf<(String?, String?) -> String?>({ _, _ -> null })
}

private val RelayChrome.shape
    get() = if (cornerRadius.value == 0f) RectangleShape else RoundedCornerShape(cornerRadius)

internal val RelayChrome.buttonShape
    get() = if (buttonRadius.value == 0f) RectangleShape else RoundedCornerShape(buttonRadius)

fun Modifier.relayBorder(color: Color = RelayColors.Line): Modifier =
    if (RelayChrome.borderWidth.value == 0f) this else border(RelayChrome.borderWidth, color, RelayChrome.shape)

fun Modifier.relayButtonBorder(color: Color = RelayColors.Line): Modifier =
    if (RelayChrome.borderWidth.value == 0f) this else border(RelayChrome.borderWidth, color, RelayChrome.buttonShape)

fun Modifier.relayChrome(fillColor: Color = RelayColors.Panel): Modifier =
    then(if (RelayChrome.fill == ThemeFill.PANEL) Modifier.background(fillColor, RelayChrome.shape) else Modifier)
        .then(
            when (RelayChrome.shadow) {
                ThemeShadow.NONE -> Modifier
                ThemeShadow.SOFT -> Modifier.shadow(4.dp, RelayChrome.shape)
                ThemeShadow.HARD -> Modifier.shadow(8.dp, RelayChrome.shape)
            },
        )

fun Modifier.relayButtonChrome(fillColor: Color = RelayColors.Panel): Modifier =
    then(if (RelayChrome.fill == ThemeFill.PANEL) Modifier.background(fillColor, RelayChrome.buttonShape) else Modifier)
        .then(
            when (RelayChrome.shadow) {
                ThemeShadow.NONE -> Modifier
                ThemeShadow.SOFT -> Modifier.shadow(4.dp, RelayChrome.buttonShape)
                ThemeShadow.HARD -> Modifier.shadow(8.dp, RelayChrome.buttonShape)
            },
        )

private fun ThemeFont.asFontFamily(): FontFamily = when (this) {
    ThemeFont.SANS -> RelayFonts.sans
    ThemeFont.SERIF -> FontFamily.Serif
    ThemeFont.MONO -> FontFamily.Monospace
}

/** Runtime-loaded display family. Falls back to the platform sans until the bundled font loads. */
object RelayFonts {
    var sans: FontFamily = FontFamily.SansSerif
    /** The bundled font the listener picked besides the usual one. Loaded only then. */
    internal var extra by mutableStateOf<FontFamily?>(null)
}

/** Computed per read so text styles always carry the active palette, scale, and case. */
object RelayType {
    private val scale: Float get() = RelayChrome.typeScale
    private val content: FontFamily get() = RelayChrome.chosenFont ?: RelayChrome.contentFont.asFontFamily()
    private val utility: FontFamily get() = RelayChrome.chosenFont ?: RelayChrome.utilityFont.asFontFamily()

    private fun weight(usual: FontWeight): FontWeight =
        if (RelayChrome.weightShift == 0) usual else FontWeight((usual.weight + RelayChrome.weightShift).coerceIn(100, 900))

    val Title: TextStyle
        get() = TextStyle(
            color = RelayColors.Paper,
            fontFamily = content,
            fontSize = (24f * scale).sp,
            fontWeight = weight(FontWeight.Bold),
            letterSpacing = (1.2f * scale).sp,
        )
    val Track: TextStyle
        get() = TextStyle(
            color = RelayColors.Paper,
            fontFamily = content,
            fontSize = (15f * scale).sp,
            fontWeight = weight(FontWeight.Medium),
        )
    val Metadata: TextStyle
        get() = TextStyle(
            color = RelayColors.Muted,
            fontFamily = content,
            fontSize = (12f * scale).sp,
            fontWeight = weight(FontWeight.Normal),
        )
    val Utility: TextStyle
        get() = TextStyle(
            color = RelayColors.Muted,
            fontFamily = utility,
            fontSize = (11f * scale).sp,
            fontWeight = weight(FontWeight.Normal),
            letterSpacing = (0.5f * scale).sp,
        )

    // Metro-first roles. The existing roles above stay for dense screens and theme packs.
    val SectionTitle: TextStyle
        get() = TextStyle(
            color = RelayColors.Paper,
            fontFamily = content,
            fontSize = (48f * scale).sp,
            lineHeight = (40f * scale).sp,
            fontWeight = weight(FontWeight.ExtraLight),
            letterSpacing = (-1.4f * scale).sp,
        )
    val HeroTitle: TextStyle
        get() = TextStyle(
            color = RelayColors.Paper,
            fontFamily = content,
            fontSize = (40f * scale).sp,
            lineHeight = (38f * scale).sp,
            fontWeight = weight(FontWeight.Light),
            letterSpacing = (-0.6f * scale).sp,
        )
    val HeroArtist: TextStyle
        get() = TextStyle(
            color = RelayColors.Paper,
            fontFamily = content,
            fontSize = (25f * scale).sp,
            lineHeight = (27f * scale).sp,
            fontWeight = weight(FontWeight.Light),
        )
    val Kicker: TextStyle
        get() = TextStyle(
            color = RelayColors.Muted,
            fontFamily = utility,
            fontSize = (9f * scale).sp,
            fontWeight = weight(FontWeight.Normal),
            letterSpacing = (0.9f * scale).sp,
        )
    val TileTitle: TextStyle
        get() = TextStyle(
            color = RelayColors.Paper,
            fontFamily = content,
            fontSize = (13f * scale).sp,
            lineHeight = (16f * scale).sp,
            fontWeight = weight(FontWeight.SemiBold),
            letterSpacing = (-0.1f * scale).sp,
        )
    val TileTitleLarge: TextStyle
        get() = TileTitle.copy(fontSize = (15f * scale).sp, lineHeight = (18f * scale).sp)
    val MiniTitle: TextStyle
        get() = TileTitleLarge.copy(fontSize = (14f * scale).sp)
}

/**
 * Applies the listener's or else the active pack's casing to display titles. Styles cannot transform text
 * cross-platform, so titled render sites wrap their strings with this.
 */
fun CharSequence.asThemedTitle(): String = when (RelayChrome.titleCase) {
    TitleCase.THEME -> if (RelayChrome.titleUppercase) toString().uppercase() else toString()
    TitleCase.AS_WRITTEN -> toString()
    TitleCase.SMALL -> toString().lowercase()
    TitleCase.CAPITALS -> toString().uppercase()
}

/** Applies a validated data-only Theme Pack's tokens; null restores Relay's defaults. */
fun applyThemePack(pack: ThemePack?) {
    if (pack == null || pack.validate() != null) {
        RelayColors.Ink = DEFAULT_INK
        RelayColors.Panel = DEFAULT_PANEL
        RelayColors.Line = DEFAULT_LINE
        RelayColors.Paper = DEFAULT_PAPER
        RelayColors.Muted = DEFAULT_MUTED
        RelayColors.themeSignal = DEFAULT_SIGNAL
        RelayColors.Danger = DEFAULT_DANGER
        RelayChrome.borderWidth = 1.dp
        RelayChrome.cornerRadius = 0.dp
        RelayChrome.buttonRadiusDpRaw = -1
        RelayChrome.fill = ThemeFill.OUTLINE
        RelayChrome.shadow = ThemeShadow.NONE
        RelayChrome.contentFont = ThemeFont.SANS
        RelayChrome.utilityFont = ThemeFont.MONO
        RelayChrome.iconSet = ThemeIconSet.TEXT
        RelayChrome.titleUppercase = false
        RelayChrome.themeTypeScale = 1f
        RelayHaptics.replace(emptyMap())
        RelayPresentation.libraryLayout = ThemeLibraryLayout.LIST
        RelayPresentation.playerLayout = ThemePlayerLayout.STANDARD
        RelayPresentation.themeLayout = StandardLayout
        RelayPresentation.transportLayout = ThemeTransportLayout.CENTERED_ICONS
        RelayPresentation.showIndexRail = true
        RelayPresentation.background = ThemeBackground.ARTWORK_BLEED
        RelayPresentation.backgroundAsset = null
        RelayPresentation.effects = emptyList()
        RelayPresentation.activePackId = null
        return
    }
    RelayColors.Ink = pack.colors.ink.asThemeColor(DEFAULT_INK)
    RelayColors.Panel = pack.colors.panel.asThemeColor(DEFAULT_PANEL)
    RelayColors.Line = pack.colors.line.asThemeColor(DEFAULT_LINE)
    RelayColors.Paper = pack.colors.paper.asThemeColor(DEFAULT_PAPER)
    RelayColors.Muted = pack.colors.muted.asThemeColor(DEFAULT_MUTED)
    RelayColors.themeSignal = pack.colors.signal.asThemeColor(DEFAULT_SIGNAL)
    RelayColors.Danger = pack.colors.danger.asThemeColor(DEFAULT_DANGER)
    RelayChrome.borderWidth = pack.presentation.chrome.borderWidthDp.dp
    RelayChrome.cornerRadius = pack.presentation.chrome.cornerRadiusDp.dp
    RelayChrome.buttonRadiusDpRaw = pack.presentation.chrome.buttonRadiusDp
    RelayChrome.fill = pack.presentation.chrome.fill
    RelayChrome.shadow = pack.presentation.chrome.shadow
    RelayChrome.contentFont = pack.presentation.typography.contentFont
    RelayChrome.utilityFont = pack.presentation.typography.utilityFont
    RelayChrome.iconSet = pack.presentation.icons.set
    RelayChrome.titleUppercase = pack.presentation.typography.titleUppercase
    RelayChrome.themeTypeScale = pack.presentation.typography.typeScale.coerceIn(0.85f, 1.25f)
    RelayHaptics.replace(pack.presentation.haptics.actions.mapNotNull { (action, pattern) ->
        val actionEnum = HapticAction.entries.firstOrNull { it.name == action }
        val patternEnum = HapticPattern.entries.firstOrNull { it.name == pattern }
        if (actionEnum != null && patternEnum != null) actionEnum to patternEnum else null
    }.toMap())
    RelayPresentation.libraryLayout = pack.presentation.libraryLayout
    RelayPresentation.playerLayout = pack.presentation.playerLayout
    RelayPresentation.themeLayout = pack.playerLayout
    RelayPresentation.transportLayout = pack.presentation.transportLayout
    RelayPresentation.showIndexRail = pack.presentation.showIndexRail
    RelayPresentation.background = pack.presentation.background
    RelayPresentation.backgroundAsset = pack.presentation.backgroundAsset
    RelayPresentation.effects = pack.presentation.effects.toList()
    RelayPresentation.activePackId = pack.id
}

/** Puts the user's own choices on top of the theme that [applyThemePack] has just applied. */
fun applyAppearance(appearance: Appearance) {
    RelayPresentation.backgroundChoice = appearance.background
    RelayPresentation.tintStrength = appearance.tintStrength
    RelayPresentation.layoutChoice = appearance.playerLayout
    RelayPresentation.wheelStep = appearance.wheelStep
    RelayPresentation.lyricsSize = appearance.lyricsSize.sp
    RelayPresentation.pictureName = appearance.picture
    RelayPresentation.accentChoice = appearance.accent
    RelayPresentation.seekStyle = appearance.seekStyle
    RelayPresentation.seekThickness = appearance.seekThickness
    RelayPresentation.seekColour = appearance.seekColour
    RelayPresentation.reducedMotion = appearance.reducedMotion
    RelayPresentation.looks = appearance.looks
    RelayPresentation.visualizerDetail = appearance.visualizerDetail
    RelayPresentation.coverMaterial = appearance.coverMaterial
    RelayPresentation.coverShine = appearance.coverShinePercent / 100f
    RelayPresentation.coverWear = appearance.coverWearPercent / 100f
    RelayPresentation.coverHdr = if (appearance.coverHdr) appearance.coverHdrPercent / 100f else null
    RelayPresentation.coverTouch = appearance.coverTouch
    RelayPresentation.coverPhone = appearance.coverPhone
    RelayChrome.fontChoice = appearance.font
    RelayChrome.weightShift = appearance.textWeight.shift
    RelayChrome.titleCase = appearance.titleCase
    RelayChrome.chosenTypeScale = appearance.textSizePercent?.let { it / 100f }
}

fun String.asThemeColor(fallback: Color): Color = runCatching {
    Color(0xFF000000 or removePrefix("#").toLong(16))
}.getOrDefault(fallback)

@Composable
fun RelayTheme(
    backgroundArtworkUri: String? = null,
    backgroundParallax: () -> Float = { 0f },
    backgroundStrength: () -> Float = { TintPlace.LIBRARY.strength(RelayPresentation.tintStrength) },
    content: @Composable () -> Unit,
) {
    val effects = RelayPresentation.effects
    val colorFilter = remember(effects, RelayColors.Ink, RelayColors.Signal) {
        themeColorFilter(effects, RelayColors.Ink, RelayColors.Signal)
    }
    val blurStrength = effects.strength(ThemeEffectKind.BLUR)
    val reaction = RelayReaction(still = rememberRelayReduceMotion())
    CompositionLocalProvider(LocalAmbientParallax provides backgroundParallax, LocalIndication provides reaction) { Box(modifier = Modifier.fillMaxSize()) {
        RelayBackdrop(backgroundArtworkUri, backgroundStrength, Modifier.matchParentSize())
        Box(
            modifier = Modifier
                .matchParentSize()
                .then(if (blurStrength > 0f) Modifier.blur((blurStrength * 6f).dp) else Modifier)
                .themeColorFilter(colorFilter),
        ) {
            content()
        }
        ThemeEffectOverlay(effects, Modifier.matchParentSize())
    } }
}

internal fun localThemeImage(value: String?): String? {
    val uri = value?.trim()?.takeIf { it.length in 1..4_096 } ?: return null
    return uri.takeIf {
        it.startsWith("content://", ignoreCase = true) ||
            it.startsWith("file://", ignoreCase = true) ||
            it.startsWith("android.resource://", ignoreCase = true)
    }
}

private fun Modifier.themeColorFilter(colorFilter: ColorFilter?): Modifier =
    if (colorFilter == null) this else drawWithContent {
        drawContext.canvas.withSaveLayer(
            Rect(0f, 0f, size.width, size.height),
            Paint().apply { this.colorFilter = colorFilter },
        ) { drawContent() }
    }

@Composable
private fun ThemeEffectOverlay(effects: List<ThemeEffect>, modifier: Modifier) {
    val grain = effects.strength(ThemeEffectKind.GRAIN)
    val vignette = effects.strength(ThemeEffectKind.VIGNETTE)
    if (grain <= 0f && vignette <= 0f) return
    Canvas(modifier = modifier) {
        if (vignette > 0f) {
            drawRect(
                Brush.radialGradient(
                    colors = listOf(Color.Transparent, Color.Transparent, RelayColors.Ink.copy(alpha = vignette * 0.8f)),
                    center = center,
                    radius = maxOf(size.width, size.height) * 0.72f,
                ),
            )
        }
        if (grain > 0f) repeat(160) { index ->
            val x = ((index * 47 % 163) / 163f) * size.width
            val y = ((index * 89 % 191) / 191f) * size.height
            drawCircle(
                color = if (index % 2 == 0) RelayColors.Paper else RelayColors.Ink,
                radius = 0.5f + (index % 3) * 0.35f,
                center = androidx.compose.ui.geometry.Offset(x, y),
                alpha = grain * 0.12f,
            )
        }
    }
}

private fun List<ThemeEffect>.strength(kind: ThemeEffectKind): Float =
    fold(0f) { strongest, effect -> if (effect.kind == kind) maxOf(strongest, effect.strength) else strongest }

private fun themeColorFilter(effects: List<ThemeEffect>, low: Color, high: Color): ColorFilter? {
    val duotone = effects.strength(ThemeEffectKind.DUOTONE)
    val grayscale = effects.strength(ThemeEffectKind.GRAYSCALE)
    val matrix = when {
        duotone > 0f -> duotoneColorMatrix(low, high, duotone)
        grayscale > 0f -> ColorMatrix().also { it.setToSaturation(1f - grayscale) }
        else -> return null
    }
    return ColorFilter.colorMatrix(matrix)
}

private fun duotoneColorMatrix(low: Color, high: Color, strength: Float): ColorMatrix {
    val amount = strength.coerceIn(0f, 1f)
    fun row(lowChannel: Float, highChannel: Float, identity: Float): FloatArray {
        val delta = highChannel - lowChannel
        return floatArrayOf(
            identity * (1f - amount) + 0.2126f * delta * amount,
            0.7152f * delta * amount,
            0.0722f * delta * amount,
            0f,
            lowChannel * 255f * amount,
        )
    }
    return ColorMatrix(
        row(low.red, high.red, 1f) +
            row(low.green, high.green, 0f) +
            row(low.blue, high.blue, 0f) +
            floatArrayOf(0f, 0f, 0f, 1f, 0f),
    )
}

private val DEFAULT_INK = Color(0xFF050505)
private val DEFAULT_PANEL = Color(0xFF0E0E0E)
private val DEFAULT_LINE = Color(0xFF414141)
private val DEFAULT_PAPER = Color(0xFFFBFBF5)
private val DEFAULT_MUTED = Color(0xFFC4C4BA)
private val DEFAULT_SIGNAL = Color(0xFFFF4F00)
private val DEFAULT_DANGER = Color(0xFFFF453A)
