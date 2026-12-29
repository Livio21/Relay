package dev.relay.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import dev.relay.music.host.localDay
import dev.relay.music.model.AlbumChartSpec
import dev.relay.music.model.InsightEntry
import dev.relay.music.model.InsightsRange
import dev.relay.music.model.dateOf
import dev.relay.music.model.epochDayOf
import dev.relay.music.model.insightsBetween
import dev.relay.music.ui.ActionKind
import dev.relay.music.ui.PICTURE_WIDTH
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.jpeg
import dev.relay.music.ui.keepPicture
import dev.relay.music.ui.readablePixels
import kotlin.math.absoluteValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where a finished picture goes: a share menu on a phone, a file on a computer. */
internal class PictureShare(
    val label: String,
    val onPicture: (name: String, jpeg: ByteArray) -> Unit,
    val onFailed: () -> Unit,
)

/** How many covers go across and down. */
internal data class CollageSize(val across: Int, val down: Int) {
    val squares: Int get() = across * down

    /** The largest collage up to this one that [albums] covers fill. */
    fun filledBy(albums: Int): CollageSize {
        var (x, y) = this
        while (x * y > albums.coerceAtLeast(1)) if (y >= x) y-- else x--
        return CollageSize(x, y)
    }
}

internal val COLLAGE_SIDES = 1..10

/** The saved album charts of earlier versions had 4, 9 or 16 albums. */
internal fun AlbumChartSpec.collageSize(): CollageSize {
    val across = COLLAGE_SIDES.first { it * it >= limit }
    return CollageSize(across, (limit + across - 1) / across)
}

@Composable
internal fun CollagePage(
    played: PlayedLibrary,
    range: InsightsRange,
    onRange: (InsightsRange) -> Unit,
    share: PictureShare,
    saved: List<AlbumChartSpec>,
    onRemoveSaved: (String) -> Unit,
) {
    var size by remember { mutableStateOf(CollageSize(3, 3)) }
    var ownSize by remember { mutableStateOf(false) }
    val music = played.music
    val today = localDay(played.nowEpochMs)
    // Every album is asked for, so that the page can say how many there are.
    val albums = remember(played.events, music, range, today) { played.insights(range, Int.MAX_VALUE).topAlbums.known(COLLAGE_SIDES.last * COLLAGE_SIDES.last) }
    val picture = rememberGraphicsLayer()
    StripPage(tabs = rangeTabs(range, onRange)) { controls -> Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).padding(bottom = LocalStripRoom.current),
    ) {
        PageTitle(InsightsPage.COLLAGE.title)
        controls()
        Sides(
            left = {
                if (albums.isEmpty()) {
                    BasicText("No albums were played in this time.", style = RelayType.Metadata, modifier = Modifier.padding(vertical = 16.dp))
                } else {
                    Collage(albums, size, music, Modifier.keepPicture(picture))
                }
            },
            right = {
                val empty = size.squares - albums.size
                if (albums.isNotEmpty() && empty > 0) {
                    val filled = size.filledBy(albums.size)
                    BasicText(
                        "You played ${if (albums.size == 1) "1 album" else "${albums.size} albums"} in this time, so " +
                            if (empty == 1) "1 square stays empty." else "$empty squares stay empty.",
                        style = RelayType.Track.copy(fontWeight = FontWeight.Normal),
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    TransportAction("USE ${filled.across} BY ${filled.down}", "Use ${filled.across} by ${filled.down}, without empty squares", true, {
                        size = filled
                        ownSize = filled !in SQUARES
                    }, kind = ActionKind.QUIET)
                }
                RelayTabs(
                    SQUARES.map { "${it.across} × ${it.down}" } + "own size",
                    if (ownSize || size !in SQUARES) SQUARES.size else SQUARES.indexOf(size),
                    { index ->
                        ownSize = index == SQUARES.size
                        SQUARES.getOrNull(index)?.let { size = it }
                    },
                    Modifier.padding(top = 12.dp),
                    inset = 0.dp,
                    description = { "Make the collage $it" },
                )
                if (ownSize || size !in SQUARES) {
                    Stepper("across", size.across) { size = size.copy(across = it) }
                    Stepper("down", size.down) { size = size.copy(down = it) }
                }
                if (albums.isNotEmpty()) ShareRow(picture, "relay-collage", share)
                if (saved.isNotEmpty()) Heading("saved")
                saved.forEach { spec ->
                    val savedSize = spec.collageSize()
                    val name = "${spec.range.name.lowercase()}, ${savedSize.across} × ${savedSize.down}"
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            LinkRow(name, "Show the saved collage: $name") {
                                onRange(spec.range)
                                size = savedSize
                                ownSize = savedSize !in SQUARES
                            }
                        }
                        TransportAction("REMOVE", "Remove the saved collage: $name", true, { onRemoveSaved(spec.id) }, kind = ActionKind.QUIET)
                    }
                }
            },
        )
    } }
}

private val SQUARES = listOf(CollageSize(3, 3), CollageSize(4, 4), CollageSize(5, 5))

@Composable
private fun Collage(albums: List<InsightEntry>, size: CollageSize, music: PlayedMusic, modifier: Modifier) = Column(
    Modifier.widthIn(max = 560.dp).then(modifier).fillMaxWidth().background(PICTURE_GROUND).clearAndSetSemantics {
        contentDescription = "Collage of ${minOf(albums.size, size.squares)} album covers, ${size.across} across and ${size.down} down"
    },
) {
    repeat(size.down) { row ->
        Row(Modifier.fillMaxWidth()) {
            repeat(size.across) { column ->
                val entry = albums.getOrNull(row * size.across + column)
                val square = Modifier.weight(1f).aspectRatio(1f)
                if (entry == null) Spacer(square) else AlbumSquare(entry.label, music.album(entry.play)?.artworkUri, square, pixels = PICTURE_WIDTH / size.across)
            }
        }
    }
}

/**
 * An album as a square: its cover, or its name on a colour of its own when it has none. Its pixels can be read,
 * so it can be part of a picture that is shared.
 */
@Composable
internal fun AlbumSquare(
    name: String?,
    artworkUri: String?,
    modifier: Modifier,
    colorOf: String? = name,
    pixels: Int? = null,
) {
    val context = LocalPlatformContext.current
    var missing by remember(artworkUri) { mutableStateOf(artworkUri == null) }
    Box(modifier.background(colorOf?.let(::ownColor) ?: RelayColors.Panel), contentAlignment = Alignment.BottomStart) {
        if (missing && name != null) {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
                val text = (maxWidth.value / 8f).coerceIn(8f, 24f)
                BasicText(
                    name,
                    style = RelayType.HeroArtist.copy(color = Color.White, fontSize = text.sp, lineHeight = (text * 1.15f).sp),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding((text / 2).dp),
                )
            }
        }
        if (artworkUri != null) {
            val request = remember(artworkUri, pixels, context) {
                ImageRequest.Builder(context).data(artworkUri).readablePixels().apply { pixels?.let { size(it) } }.build()
            }
            AsyncImage(request, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, onError = { missing = true })
        }
    }
}

/** Always the same dark colour for the same name, so an album without a cover can be recognised. */
private fun ownColor(name: String): Color = Color.hsl((name.lowercase().hashCode() % 360).absoluteValue.toFloat(), 0.42f, 0.26f)

private val PICTURE_GROUND = Color(0xFF050505)

@Composable
private fun Stepper(name: String, value: Int, onChange: (Int) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 60.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    BasicText(name, style = RelayType.HeroArtist.copy(fontSize = 20.sp, lineHeight = 24.sp), modifier = Modifier.weight(1f))
    TransportAction("−", "Fewer $name", value > COLLAGE_SIDES.first, { onChange(value - 1) }, Modifier.width(56.dp))
    BasicText("$value", style = RelayType.HeroArtist.copy(fontSize = 20.sp, lineHeight = 24.sp), modifier = Modifier.width(32.dp).padding(start = 6.dp))
    TransportAction("+", "More $name", value < COLLAGE_SIDES.last, { onChange(value + 1) }, Modifier.width(56.dp))
}

@Composable
private fun ShareRow(picture: GraphicsLayer, name: String, share: PictureShare) {
    val scope = rememberCoroutineScope()
    var making by remember { mutableStateOf(false) }
    Spacer(Modifier.height(12.dp))
    LinkRow(share.label, share.label.replaceFirstChar(Char::uppercaseChar), main = true) {
        if (!making) scope.launch {
            making = true
            val jpeg = runCatching {
                val image = picture.toImageBitmap()
                withContext(Dispatchers.Default) { image.jpeg() }
            }.getOrNull()
            making = false
            if (jpeg == null) share.onFailed() else share.onPicture("$name.jpg", jpeg)
        }
    }
}

/** The calendar year a summary is about. In January that is still the year that just ended. */
internal fun summaryYear(today: Long): Int = dateOf(today).let { if (it.month == 1) it.year - 1 else it.year }

@Composable
internal fun YearPage(played: PlayedLibrary, share: PictureShare) {
    val year = summaryYear(localDay(played.nowEpochMs))
    val music = played.music
    val insights = remember(played.events, music, year) {
        insightsBetween(played.events, epochDayOf(year, 1)..epochDayOf(year, 12, 31), limit = 4, songOf = music::songId, albumOf = music::albumId)
    }
    val picture = rememberGraphicsLayer()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        PageTitle("your $year")
        if (insights.plays == 0) {
            BasicText("Nothing was played in $year.", style = RelayType.Metadata)
        } else {
            YearCard(year, insights, music, Modifier.keepPicture(picture))
            ShareRow(picture, "relay-$year", share)
        }
    }
}

/** One picture, four by five like a post: the most played album with the year's numbers over it. */
@Composable
private fun YearCard(year: Int, insights: dev.relay.music.model.Insights, music: PlayedMusic, modifier: Modifier) =
    BoxWithConstraints(Modifier.widthIn(max = 560.dp).then(modifier).fillMaxWidth().aspectRatio(4f / 5f).background(PICTURE_GROUND)) {
        // Everything is measured against the picture, so that it looks the same whatever screen it is made on.
        val part = maxWidth / 360
        val density = androidx.compose.ui.platform.LocalDensity.current
        fun text(size: Int, weight: FontWeight = FontWeight.Light) = with(density) {
            RelayType.HeroArtist.copy(color = Color.White, fontSize = (part * size).toSp(), lineHeight = (part * size * 1.15f).toSp(), fontWeight = weight)
        }
        insights.topAlbums.known(1).firstOrNull()?.let { album ->
            AlbumSquare(null, music.album(album.play)?.artworkUri, Modifier.fillMaxWidth().aspectRatio(1f), album.label, PICTURE_WIDTH)
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.35f), 0.3f to Color.Transparent, 0.68f to PICTURE_GROUND, 1f to PICTURE_GROUND),
            ),
        )
        BasicText("$year", style = text(44, FontWeight.ExtraLight), modifier = Modifier.padding(part * 20))
        Column(Modifier.align(Alignment.BottomStart).padding(part * 20)) {
            BasicText(grouped(insights.plays), style = text(64, FontWeight.ExtraLight))
            BasicText(
                (if (insights.plays == 1) "play" else "plays") + if (insights.timedPlays > 0) ", about ${roughTime(insights.estimatedMs)} of music" else "",
                style = text(17),
            )
            Row(Modifier.fillMaxWidth().padding(top = part * 16), horizontalArrangement = Arrangement.spacedBy(part * 16)) {
                listOf(
                    "songs" to insights.topTracks.known(3).map { music.song(it.play)?.title ?: it.play.title.orEmpty() },
                    "artists" to insights.topArtists.known(3).map { music.artist(it.play)?.name ?: it.label },
                ).forEach { (title, names) ->
                    Column(Modifier.weight(1f)) {
                        BasicText(title, style = text(12).copy(color = Color.White.copy(alpha = 0.7f)))
                        names.forEach { BasicText(it, style = text(16, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
            BasicText("relay", style = text(12).copy(color = Color.White.copy(alpha = 0.7f)), modifier = Modifier.padding(top = part * 12))
        }
    }
