package dev.relay.music.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * One-line text that never changes height. Short strings render statically; overflowing strings
 * get a soft edge fade and a slow loop. The full string remains in the semantics tree.
 *
 * This is the host-wide replacement for ad-hoc `maxLines + Ellipsis` titles so dense Metro rows
 * stay aligned while a long title can still be read.
 */
@Composable
fun RelayMarqueeText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    textAlign: TextAlign? = null,
    fadeEdges: Boolean = true,
    scroll: MarqueeScroll = remember(text) { MarqueeScroll() },
    held: Boolean = false,
) {
    BoxWithConstraints(modifier = modifier.clipToBounds()) {
        val measurer = rememberTextMeasurer()
        val widthPx = constraints.maxWidth
        val overflows = if (constraints.hasBoundedWidth) {
            remember(text, style, widthPx) {
                val measured = measurer.measure(
                    text = AnnotatedString(text),
                    style = style,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    constraints = Constraints(maxWidth = widthPx),
                )
                measured.hasVisualOverflow || measured.size.width > widthPx
            }
        } else {
            false
        }
        val shownStyle = if (textAlign == null) style else style.copy(textAlign = textAlign)
        scroll.overflows = overflows
        if (!overflows) {
            BasicText(text, Modifier.fillMaxWidth(), shownStyle, overflow = TextOverflow.Clip, softWrap = false, maxLines = 1)
            return@BoxWithConstraints
        }
        val still = held || rememberRelayReduceMotion()
        val gap = with(LocalDensity.current) { MARQUEE_GAP.toPx() }
        val speed = with(LocalDensity.current) { MARQUEE_SPEED.toPx() }
        LaunchedEffect(scroll, still, speed) {
            if (still) return@LaunchedEffect
            delay(900)
            while (true) {
                val end = scroll.width + gap
                val left = (end - scroll.offset).coerceAtLeast(0f)
                animate(scroll.offset, end, animationSpec = tween((left / speed * 1_000).toInt(), easing = LinearEasing)) { value, _ -> scroll.offset = value }
                scroll.offset = 0f
                delay(1_100)
            }
        }
        Box(Modifier.fillMaxWidth().then(if (fadeEdges) Modifier.fadeEnd() else Modifier)) {
            BasicText(
                text = text,
                style = shownStyle,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .wrapContentWidth(Alignment.Start, unbounded = true)
                    .onSizeChanged { scroll.width = it.width }
                    .drawWithContent {
                        translate(left = -scroll.offset) { this@drawWithContent.drawContent() }
                        if (scroll.offset > 0f) translate(left = size.width + gap - scroll.offset) { this@drawWithContent.drawContent() }
                    },
            )
        }
    }
}

/** How far a long text has scrolled by, so that a copy of it can carry on from exactly there. */
@Stable
class MarqueeScroll {
    var offset by mutableFloatStateOf(0f)
        internal set
    internal var width = 0
    internal var overflows = false
}

/** Fades the text itself, so any background can sit behind it. */
private fun Modifier.fadeEnd(): Modifier = graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        drawRect(Brush.horizontalGradient(MARQUEE_FADE to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
    }

/** Where along its box an overflowing text starts to fade out. */
internal const val MARQUEE_FADE = 0.86f
private val MARQUEE_GAP = 48.dp
private val MARQUEE_SPEED = 26.dp
