package dev.relay.music

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.BiasAlignment
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.relay.music.ui.ReactionShape
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayReaction
import dev.relay.music.ui.RelayType

/** A round picture. Its edge melts into whatever is behind it, unless it is too small for that. */
@Composable
internal fun RoundPicture(uri: String, modifier: Modifier = Modifier, description: String? = null, melts: Boolean = true) = AsyncImage(
    model = uri,
    contentDescription = description,
    contentScale = ContentScale.Crop,
    // Faces are usually in the upper part of a portrait.
    alignment = BiasAlignment(0f, -0.5f),
    modifier = if (!melts) modifier.clip(CircleShape) else modifier
        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            drawRect(
                Brush.radialGradient(0.45f to Color.Black, 1f to Color.Transparent, radius = size.minDimension / 2),
                blendMode = BlendMode.DstIn,
            )
        },
)

/** The artist beside the song's name. A press shows more about the song. */
@Composable
internal fun ArtistPictureButton(player: PlayerFunctions, modifier: Modifier = Modifier, melts: Boolean = true) = player.artistPicture?.let {
    RoundPicture(
        it,
        modifier.tapAndHold(
            "Picture of ${player.artist}. Show more about this song",
            onTap = { player.onSheet(PlayerSheet.SONG.takeIf { player.sheet != it }) },
            reaction = RelayReaction(shape = ReactionShape.ROUND),
        ),
        melts = melts,
    )
}

/**
 * One album cover, wherever it is shown. Covers with the same address travel between pages;
 * [main] marks the page's own cover, and [whole] shows all of a picture that is not square. One that
 * lies in something that travels by itself has [travels] off.
 * [onShown] gets the picture once there is one to see.
 */
@Composable
internal fun RelayCover(
    uri: String?,
    modifier: Modifier = Modifier,
    description: String? = null,
    main: Boolean = false,
    whole: Boolean = false,
    travels: Boolean = true,
    emptyLabel: String = "NO ART",
    onShown: (Painter) -> Unit = {},
) {
    if (uri == null) {
        Box(modifier.background(RelayColors.Panel), contentAlignment = Alignment.Center) {
            BasicText(emptyLabel, style = RelayType.Utility, modifier = Modifier.padding(4.dp))
        }
        return
    }
    val flow = LocalFlowSurface.current?.flow
    var loaded by remember(uri) { mutableStateOf<Painter?>(null) }
    // The picture that travelled here stays until this page has its own, so nothing blinks.
    val standIn = remember(uri) { flow?.standIn(uri) }
    val shown = loaded ?: standIn
    val tell by rememberUpdatedState(onShown)
    LaunchedEffect(shown) { shown?.let { tell(it) } }
    val scale = if (whole) ContentScale.Fit else ContentScale.Crop
    Box(if (travels) modifier.movingCover(uri, shown, main, whole) else modifier) {
        if (loaded == null && standIn != null) Image(standIn, null, Modifier.fillMaxSize(), contentScale = scale)
        AsyncImage(
            model = uri,
            contentDescription = description,
            contentScale = scale,
            onSuccess = { loaded = it.painter },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
