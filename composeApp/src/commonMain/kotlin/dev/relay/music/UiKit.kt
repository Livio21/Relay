package dev.relay.music

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.relay.music.haptics.HapticAction
import dev.relay.music.haptics.LocalRelayHaptics
import dev.relay.music.model.Track
import dev.relay.music.ui.RelayChrome
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayMarqueeText
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.relayBorder
import dev.relay.music.ui.relayButtonBorder
import dev.relay.music.ui.relayButtonChrome

@Composable
internal fun TransportAction(
    label: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hapticAction: HapticAction = HapticAction.TRANSPORT_PRESS,
) {
    val haptics = LocalRelayHaptics.current
    val actionModifier = if (enabled) {
        Modifier.clickable(role = Role.Button) {
            haptics.perform(hapticAction)
            onClick()
        }
    } else {
        Modifier.semantics { disabled() }
    }

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .relayButtonChrome()
            .relayButtonBorder()
            .semantics { contentDescription = description }
            .then(actionModifier),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label.asThemeActionLabel(),
            style = RelayType.Utility.copy(color = if (enabled) RelayColors.Paper else RelayColors.Muted),
        )
    }
}

/** A bounded icon set can restyle standard controls without accepting icon files from packs. */
private fun String.asThemeActionLabel(): String = when (RelayChrome.iconSet) {
    dev.relay.music.extension.ThemeIconSet.TEXT -> this
    dev.relay.music.extension.ThemeIconSet.SYMBOLS -> when (this) {
        "PREV" -> "◀◀"
        "PLAY" -> "▶"
        "PAUSE" -> "Ⅱ"
        "NEXT" -> "▶▶"
        "MORE" -> "⋯"
        "CLOSE" -> "×"
        "QUEUE" -> "≡"
        "LYRICS" -> "♪"
        "SHUFFLE" -> "⇄"
        else -> this
    }
}

/** One numbered row of an ordered track list (playlist or queue), with optional edit controls. */
@Composable
internal fun TrackOrderRow(
    index: Int,
    track: Track,
    active: Boolean,
    editing: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
    onMove: (Int) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().relayBorder()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .semantics { contentDescription = "Play ${track.title}" }
                .clickable(role = Role.Button, onClick = onPlay),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = (index + 1).toString().padStart(2, '0'),
                style = RelayType.Utility.copy(color = if (active) RelayColors.Signal else RelayColors.Muted),
                modifier = Modifier.width(36.dp).padding(start = 12.dp),
            )
            Column(modifier = Modifier.weight(1f).padding(vertical = 10.dp)) {
                RelayMarqueeText(
                    text = track.title,
                    style = RelayType.Track.copy(color = if (active) RelayColors.Signal else RelayColors.Paper),
                )
                RelayMarqueeText(
                    text = listOfNotNull(track.artist, track.album).joinToString(" — "),
                    style = RelayType.Metadata,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            track.durationMs?.let { duration ->
                BasicText(
                    formatDuration(duration),
                    style = RelayType.Utility.copy(color = RelayColors.Muted),
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
        if (editing) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TransportAction("UP", "Move ${track.title} up", !isFirst, { onMove(-1) }, Modifier.weight(1f), HapticAction.QUEUE_REORDER)
                TransportAction("DOWN", "Move ${track.title} down", !isLast, { onMove(1) }, Modifier.weight(1f), HapticAction.QUEUE_REORDER)
                TransportAction("REMOVE", "Remove ${track.title} from playlist", true, onRemove, Modifier.weight(1f), HapticAction.QUEUE_REORDER)
            }
        }
    }
}

@Composable
internal fun Rule() {
    Spacer(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(RelayColors.Line),
    )
}

fun formatDuration(durationMs: Long): String {
    val totalSeconds = (durationMs.coerceAtLeast(0) / 1_000).toInt()
    val seconds = totalSeconds % 60
    val minutes = totalSeconds / 60
    return if (minutes >= 60) {
        "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
    } else {
        "${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
    }
}

fun formatFileSize(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0)
    return when {
        safe >= 1_000_000_000 -> "${safe / 100_000_000 / 10.0} GB"
        safe >= 1_000_000 -> "${safe / 100_000 / 10.0} MB"
        safe >= 1_000 -> "${safe / 1_000} KB"
        else -> "$safe B"
    }
}

/**
 * A row of plain text tabs with one line that slides under the chosen one. The library, the sources
 * page and a song's options all use it. [description] is what a screen reader says for a tab.
 */
@Composable
internal fun RelayTabs(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    small: Boolean = false,
    description: (String) -> String = { "Show $it" },
) {
    val haptics = LocalRelayHaptics.current
    BoxWithConstraints(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        val tabWidth = maxWidth / labels.size
        val indicatorOffset by animateDpAsState(tabWidth * selected, label = "tab indicator")
        Row(modifier = Modifier.fillMaxWidth()) {
            labels.forEachIndexed { index, label ->
                val isSelected = index == selected
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .semantics(mergeDescendants = true) {
                            this.selected = isSelected
                            contentDescription = description(label)
                        }
                        .clickable(role = Role.Tab) {
                            if (!isSelected) {
                                haptics.perform(HapticAction.TAB_CHANGE)
                                onSelect(index)
                            }
                        },
                ) {
                    BasicText(
                        label,
                        style = RelayType.HeroArtist.copy(
                            fontSize = if (small) 15.sp else 18.sp,
                            lineHeight = 20.sp,
                            color = if (isSelected) RelayColors.Signal else RelayColors.Muted,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Box(
            Modifier
                .offset(x = indicatorOffset)
                .width(tabWidth)
                .height(2.dp)
                .align(Alignment.BottomStart)
                .background(RelayColors.Signal),
        )
    }
}

/** One choice in a list of options: the words on the left, what they are set to or a chevron on the right. */
@Composable
internal fun OptionRow(
    label: String,
    description: String,
    onClick: () -> Unit,
    /** The setting as it is now. Without one an arrow shows that something opens; empty is for what is done on the spot. */
    value: String? = null,
    enabled: Boolean = true,
) {
    val haptics = LocalRelayHaptics.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                if (!value.isNullOrEmpty()) stateDescription = value
                if (!enabled) disabled()
            }
            .clickable(enabled = enabled, role = Role.Button) {
                haptics.perform(HapticAction.TRANSPORT_PRESS)
                onClick()
            }
            .padding(horizontal = 16.dp),
    ) {
        BasicText(
            label,
            style = RelayType.Track.copy(color = if (enabled) RelayColors.Paper else RelayColors.Muted),
            modifier = Modifier.weight(1f),
        )
        if (value != null) {
            BasicText(value, style = RelayType.Metadata, maxLines = 1, modifier = Modifier.padding(start = 12.dp))
        } else {
            RelayIcon(RelayIcons.ChevronRight, null, tint = RelayColors.Muted, size = 18.dp)
        }
    }
}

/**
 * Small things that are open on top of a page, such as a song's options or a naming sheet. The
 * system's back button closes the newest one before it leaves the page.
 */
internal class OpenLayers {
    private val layers = mutableStateListOf<() -> Unit>()
    val closeNewest: (() -> Unit)? get() = layers.lastOrNull()

    fun add(close: () -> Unit) { layers += close }
    fun remove(close: () -> Unit) { layers -= close }
}

internal val LocalOpenLayers = staticCompositionLocalOf { OpenLayers() }

/** Lets back close what is open. Call it only while the thing is on screen. */
@Composable
internal fun CloseOnBack(onClose: () -> Unit) {
    val layers = LocalOpenLayers.current
    val close by rememberUpdatedState(onClose)
    DisposableEffect(layers) {
        val layer = { close() }
        layers.add(layer)
        onDispose { layers.remove(layer) }
    }
}
