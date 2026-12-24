package dev.relay.music.wallpaper

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.relay.music.TransportAction
import dev.relay.music.haptics.HapticAction
import dev.relay.music.haptics.LocalRelayHaptics
import dev.relay.music.model.Track
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayType

/** Anchor-aware translation; x/y is the anchor point, so a move shifts both directly. */
fun moveElementLayoutBy(
    layout: WallpaperElementLayout,
    dxNorm: Float,
    dyNorm: Float,
): WallpaperElementLayout = layout.copy(
    x = (layout.x + dxNorm).coerceIn(0f, 1f),
    y = (layout.y + dyNorm).coerceIn(0f, 1f),
)

/** Corner-handle resize; the anchor point stays fixed, matching renderer behavior. */
fun resizeElementLayoutBy(
    layout: WallpaperElementLayout,
    dWidth: Float,
    dHeight: Float,
): WallpaperElementLayout = layout.copy(
    width = (layout.width + dWidth).coerceIn(0.01f, 1f),
    height = (layout.height + dHeight).coerceIn(0.005f, 1f),
)

/** Which corner of an element moves when it is resized: the one away from its anchor. */
internal data class ResizeCorner(val atLeft: Boolean, val atTop: Boolean)

internal fun resizeCorner(anchor: WallpaperAnchor): ResizeCorner = ResizeCorner(
    atLeft = anchor in listOf(WallpaperAnchor.TOP_RIGHT, WallpaperAnchor.CENTER_RIGHT, WallpaperAnchor.BOTTOM_RIGHT),
    atTop = anchor in listOf(WallpaperAnchor.BOTTOM_LEFT, WallpaperAnchor.BOTTOM_CENTER, WallpaperAnchor.BOTTOM_RIGHT),
)

/** Sizes the element so that its free corner follows a drag; a centred side grows both ways. */
fun dragResizeCorner(layout: WallpaperElementLayout, dxNorm: Float, dyNorm: Float): WallpaperElementLayout {
    val corner = resizeCorner(layout.anchor)
    val centredAcross = layout.anchor in listOf(WallpaperAnchor.TOP_CENTER, WallpaperAnchor.CENTER, WallpaperAnchor.BOTTOM_CENTER)
    val centredDown = layout.anchor in listOf(WallpaperAnchor.CENTER_LEFT, WallpaperAnchor.CENTER, WallpaperAnchor.CENTER_RIGHT)
    return resizeElementLayoutBy(
        layout,
        dxNorm * (if (corner.atLeft) -1f else 1f) * (if (centredAcross) 2f else 1f),
        dyNorm * (if (corner.atTop) -1f else 1f) * (if (centredDown) 2f else 1f),
    )
}

/**
 * Snaps toward the canvas center line when close enough. Pure so the editor's feel is testable.
 */
fun snapNormalized(value: Float, threshold: Float = 0.02f): Float =
    if ((value - 0.5f).let { it >= -threshold && it <= threshold }) 0.5f else value

private const val UNDO_LIMIT = 25

/**
 * Direct-manipulation wallpaper composition editor: drag to move, corner handle to resize,
 * with an always-available fine-tune panel for exact values. Edits stay in a local draft
 * until SAVE, so the live wallpaper is not rewritten on every gesture.
 */
@Composable
internal fun WallpaperEditorScreen(
    initial: WallpaperPreset,
    track: Track?,
    positionMs: () -> Long,
    durationMs: Long,
    clock: String,
    onSave: (WallpaperPreset) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember { mutableStateOf(initial) }
    var undoStack by remember { mutableStateOf(listOf<WallpaperPreset>()) }
    var redoStack by remember { mutableStateOf(listOf<WallpaperPreset>()) }
    var selected by remember { mutableIntStateOf(draft.elements.indexOfFirst { it !is WallpaperElement.Artwork }.coerceAtLeast(0)) }
    val haptics = LocalRelayHaptics.current

    fun update(transform: (WallpaperPreset) -> WallpaperPreset) {
        val next = transform(draft)
        if (next == draft) return
        undoStack = (undoStack + draft).takeLast(UNDO_LIMIT)
        redoStack = emptyList()
        draft = next
        selected = selected.coerceIn(0, (draft.elements.size - 1).coerceAtLeast(0))
    }

    Column(modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransportAction("CANCEL", "Discard wallpaper edits", true, onCancel, Modifier.weight(1f))
            BasicText("EDIT WALLPAPER", style = RelayType.Track, modifier = Modifier.weight(2f).padding(top = 15.dp))
            TransportAction("SAVE", "Save the wallpaper composition", true, { onSave(draft) }, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransportAction("UNDO", "Undo the last edit", undoStack.isNotEmpty(), {
                redoStack = (redoStack + draft).takeLast(UNDO_LIMIT)
                draft = undoStack.last()
                undoStack = undoStack.dropLast(1)
            }, Modifier.weight(1f))
            TransportAction("REDO", "Redo the undone edit", redoStack.isNotEmpty(), {
                undoStack = (undoStack + draft).takeLast(UNDO_LIMIT)
                draft = redoStack.last()
                redoStack = redoStack.dropLast(1)
            }, Modifier.weight(1f))
        }

        EditorCanvas(
            preset = draft,
            selectedIndex = selected,
            moment = WallpaperMoment(track, clock, { if (durationMs > 0) positionMs().toFloat() / durationMs else 0f }),
            onSelect = { index ->
                if (index != selected) {
                    haptics.perform(HapticAction.SELECT_TRACK)
                    selected = index
                }
            },
            onGestureStart = {
                // One drag is one step to undo, however many movements it takes.
                undoStack = (undoStack + draft).takeLast(UNDO_LIMIT)
                redoStack = emptyList()
            },
            onLayoutChange = { index, layout -> draft = draft.withElementLayout(index, layout) },
        )

        ElementRail(
            elements = draft.elements,
            selected = selected,
            onSelect = { index -> selected = index },
            onAdd = { label ->
                update { preset -> preset.copy(elements = preset.elements + defaultWallpaperElement(label)) }
                selected = draft.elements.lastIndex
            },
            onFront = { update { preset -> preset.moveElementOrder(selected, +1) }; selected = (selected + 1).coerceAtMost(draft.elements.lastIndex) },
            onBack = { update { preset -> preset.moveElementOrder(selected, -1) }; selected = (selected - 1).coerceAtLeast(0) },
            onRemove = {
                update { preset -> preset.copy(elements = preset.elements.filterIndexed { index, _ -> index != selected }) }
                selected = 0
            },
        )

        FineTunePanel(
            element = draft.elements.getOrNull(selected),
            onChange = { layout -> update { preset -> preset.withElementLayout(selected, layout) } },
        )

        BasicText(
            "Drag to move · drag the corner square to resize · fine-tune below for exact values.",
            style = RelayType.Metadata,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

private fun WallpaperPreset.withElementLayout(index: Int, layout: WallpaperElementLayout): WallpaperPreset =
    copy(elements = elements.mapIndexed { i, element -> if (i == index) element.withLayout(layout) else element })

private fun WallpaperPreset.moveElementOrder(index: Int, delta: Int): WallpaperPreset {
    val target = index + delta
    if (index < 0 || target < 0 || target > elements.lastIndex) return this
    return copy(elements = elements.toMutableList().apply {
        val item = removeAt(index)
        add(target, item)
    })
}

@Composable
internal fun EditorCanvas(
    preset: WallpaperPreset,
    selectedIndex: Int,
    moment: WallpaperMoment,
    onSelect: (Int) -> Unit,
    onGestureStart: () -> Unit,
    onLayoutChange: (Int, WallpaperElementLayout) -> Unit,
) {
    // Read through state holders, so a changing layout never restarts the drag that changes it.
    val currentPreset by rememberUpdatedState(preset)
    val currentSelection by rememberUpdatedState(selectedIndex)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentOnStart by rememberUpdatedState(onGestureStart)
    val currentOnChange by rememberUpdatedState(onLayoutChange)
    Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) {
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .aspectRatio(9f / 19f)
                .border(1.dp, RelayColors.Line)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val x = down.position.x / size.width
                        val y = down.position.y / size.height
                        val chosen = currentPreset.elements.getOrNull(currentSelection)
                        val resizing = chosen != null && chosen.layout.isAtResizeCorner(down.position, size, HANDLE_REACH.toPx())
                        // A cover that fills the canvas only drags once it is chosen; otherwise the page scrolls.
                        val index = if (resizing) currentSelection else draggableElementAt(currentPreset, currentSelection, x, y)
                            ?: return@awaitEachGesture
                        var travelled = Offset.Zero
                        val start = awaitTouchSlopOrCancellation(down.id) { change, _ ->
                            change.consume()
                            travelled = change.position - down.position
                        } ?: return@awaitEachGesture
                        currentOnSelect(index)
                        currentOnStart()
                        val before = currentPreset.elements[index].layout
                        fun apply() {
                            val dx = travelled.x / size.width
                            val dy = travelled.y / size.height
                            currentOnChange(index, if (resizing) dragResizeCorner(before, dx, dy) else snapped(moveElementLayoutBy(before, dx, dy)))
                        }
                        apply()
                        drag(start.id) { change ->
                            travelled = change.position - down.position
                            change.consume()
                            apply()
                        }
                    }
                },
        ) {
            val width = maxWidth.value
            val height = maxHeight.value
            WallpaperPicture(preset, moment, Modifier.fillMaxSize())
            preset.elements.forEachIndexed { index, element ->
                val chosen = index == selectedIndex
                Box(
                    Modifier
                        .placed(wallpaperElementBounds(element.layout, width, height))
                        .semantics { contentDescription = "Select ${element.label} element" }
                        .clickable(role = Role.Button) { onSelect(index) }
                        .border(1.dp, if (chosen) RelayColors.Signal else RelayColors.Muted.copy(alpha = 0.5f)),
                )
            }
            preset.elements.getOrNull(selectedIndex)?.let { element ->
                val (cornerX, cornerY) = element.layout.resizeCornerOn(width, height)
                Box(
                    Modifier
                        .absoluteOffset((cornerX - 8f).coerceIn(0f, width - 16f).dp, (cornerY - 8f).coerceIn(0f, height - 16f).dp)
                        .size(16.dp)
                        .background(RelayColors.Signal),
                )
            }
        }
    }
}

private val HANDLE_REACH = 24.dp

private fun WallpaperElementLayout.resizeCornerOn(width: Float, height: Float): Pair<Float, Float> {
    val bounds = wallpaperElementBounds(this, width, height)
    val corner = resizeCorner(anchor)
    return (if (corner.atLeft) bounds.left else bounds.left + bounds.width) to (if (corner.atTop) bounds.top else bounds.top + bounds.height)
}

private fun WallpaperElementLayout.isAtResizeCorner(position: Offset, canvas: IntSize, reach: Float): Boolean {
    val (x, y) = resizeCornerOn(canvas.width.toFloat(), canvas.height.toFloat())
    return (position - Offset(x.coerceIn(0f, canvas.width.toFloat()), y.coerceIn(0f, canvas.height.toFloat()))).getDistance() <= reach
}

private fun snapped(layout: WallpaperElementLayout) = layout.copy(x = snapNormalized(layout.x), y = snapNormalized(layout.y))

/** The element a drag at this point moves: the chosen one first, then the topmost, never an unchosen cover. */
internal fun draggableElementAt(preset: WallpaperPreset, selected: Int, x: Float, y: Float): Int? {
    fun hit(index: Int): Boolean {
        val bounds = wallpaperElementBounds(preset.elements[index].layout, 1f, 1f)
        return x in bounds.left..(bounds.left + bounds.width) && y in bounds.top..(bounds.top + bounds.height)
    }
    val others = preset.elements.indices.reversed().filter { preset.elements[it] !is WallpaperElement.Artwork }
    val chosen = selected.takeIf { it in preset.elements.indices && hit(it) }
    // Text sitting on a chosen cover is still what the finger is aiming at.
    if (chosen != null && preset.elements[chosen] !is WallpaperElement.Artwork) return chosen
    return others.firstOrNull(::hit) ?: chosen
}

/** Wallpapers show wall-clock time, not playback time; formatted from the host-supplied instant. */
internal fun formatClock(epochMs: Long): String {
    val totalMinutes = (epochMs / 60_000L).toInt()
    val minutesOfDay = ((totalMinutes % (24 * 60)) + 24 * 60) % (24 * 60)
    val hours = minutesOfDay / 60
    val minutes = minutesOfDay % 60
    return "${hours.toString().padStart(2, '0')}:${minutes.toString().padStart(2, '0')}"
}

/** Horizontal chip strip for selecting, adding, ordering, and removing elements. */
@Composable
private fun ElementRail(
    elements: List<WallpaperElement>,
    selected: Int,
    onSelect: (Int) -> Unit,
    onAdd: (String) -> Unit,
    onFront: () -> Unit,
    onBack: () -> Unit,
    onRemove: () -> Unit,
) {
    BasicText("ELEMENTS", style = RelayType.Utility.copy(color = RelayColors.Muted), modifier = Modifier.padding(top = 12.dp))
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        elements.forEachIndexed { index, element ->
            val active = index == selected
            BasicText(
                text = element.label,
                style = RelayType.Utility.copy(color = if (active) RelayColors.Signal else RelayColors.Muted),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .border(1.dp, if (active) RelayColors.Signal else RelayColors.Line)
                    .clickable(role = Role.Button) { onSelect(index) }
                    .padding(horizontal = 10.dp, vertical = 15.dp),
            )
        }
    }
    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TransportAction("BACK LAYER", "Move the element behind others", selected > 0, onBack, Modifier.weight(1f))
        TransportAction("FRONT LAYER", "Move the element in front of others", selected < elements.lastIndex, onFront, Modifier.weight(1f))
        TransportAction("REMOVE", "Remove the element", elements.isNotEmpty(), onRemove, Modifier.weight(1f))
    }
    val present = elements.map { it.label }.toSet()
    val missing = listOf("ARTWORK", "TITLE", "ARTIST", "ALBUM", "CLOCK", "PROGRESS").filterNot { it in present }
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        maxItemsInEachRow = 3,
    ) {
        missing.forEach { label ->
            TransportAction("+ $label", "Add a $label element", true, { onAdd(label) }, Modifier.weight(1f))
        }
    }
}

/** Exact-value controls; always synced with gestures so either input style works alone. */
@Composable
private fun FineTunePanel(element: WallpaperElement?, onChange: (WallpaperElementLayout) -> Unit) {
    element ?: return
    val l = element.layout
    fun set(transform: (WallpaperElementLayout) -> WallpaperElementLayout) = onChange(transform(l))

    @Composable
    fun Stepper(
        label: String,
        value: Float,
        text: String,
        step: Float,
        range: ClosedFloatingPointRange<Float>,
        update: (WallpaperElementLayout, Float) -> WallpaperElementLayout,
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(label, style = RelayType.Utility.copy(color = RelayColors.Muted), modifier = Modifier.width(84.dp))
            TransportAction("-", "Decrease $label", value > range.start, { set { layout -> update(layout, (value - step).coerceIn(range)) } }, Modifier.weight(1f))
            BasicText(text, style = RelayType.Utility, modifier = Modifier.weight(2f), maxLines = 1)
            TransportAction("+", "Increase $label", value < range.endInclusive, { set { layout -> update(layout, (value + step).coerceIn(range)) } }, Modifier.weight(1f))
        }
    }

    fun percent(value: Float) = "${(value * 100).toInt()}%"

    BasicText("FINE TUNE · ${element.label}", style = RelayType.Utility.copy(color = RelayColors.Muted), modifier = Modifier.padding(top = 12.dp))
    Stepper("X", l.x, percent(l.x), 0.01f, 0f..1f) { layout, v -> layout.copy(x = v) }
    Stepper("Y", l.y, percent(l.y), 0.01f, 0f..1f) { layout, v -> layout.copy(y = v) }
    Stepper("WIDTH", l.width, percent(l.width), 0.01f, 0.01f..1f) { layout, v -> layout.copy(width = v) }
    Stepper("HEIGHT", l.height, percent(l.height), 0.005f, 0.005f..1f) { layout, v -> layout.copy(height = v) }
    Stepper("OPACITY", l.opacity, percent(l.opacity), 0.05f, 0f..1f) { layout, v -> layout.copy(opacity = v) }

    if (element !is WallpaperElement.Artwork && element !is WallpaperElement.Progress) {
        CycleRow("FONT", l.font.name.replaceFirstChar { it.uppercase() }) {
            val values = WallpaperFont.entries
            val next = values[(values.indexOf(l.font) + 1) % values.size]
            set { it.copy(font = next) }
        }
        CycleRow("ALIGN", l.alignment.name) {
            val values = WallpaperTextAlignment.entries
            val next = values[(values.indexOf(l.alignment) + 1) % values.size]
            set { it.copy(alignment = next) }
        }
    }
    CycleRow("VISIBLE ON", l.visibility.name.replace('_', ' ')) {
        val values = WallpaperVisibility.entries
        val next = values[(values.indexOf(l.visibility) + 1) % values.size]
        set { it.copy(visibility = next) }
    }

    BasicText("ANCHOR", style = RelayType.Utility.copy(color = RelayColors.Muted), modifier = Modifier.padding(top = 8.dp))
    Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        WallpaperAnchor.entries.chunked(3).forEach { rowAnchors ->
            rowAnchors.forEach { anchor ->
                val active = anchor == l.anchor
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 36.dp)
                        .border(1.dp, if (active) RelayColors.Signal else RelayColors.Line)
                        .clickable(role = Role.Button) { set { it.copy(anchor = anchor) } }
                        .semantics { contentDescription = "Anchor ${anchor.name.replace('_', ' ').lowercase()}" },
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        anchor.name.take(3),
                        style = RelayType.Utility.copy(color = if (active) RelayColors.Signal else RelayColors.Muted),
                    )
                }
            }
        }
    }
}

@Composable
private fun CycleRow(label: String, value: String, onCycle: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText(label, style = RelayType.Utility.copy(color = RelayColors.Muted), modifier = Modifier.width(84.dp))
        BasicText(value, style = RelayType.Utility, modifier = Modifier.weight(2f), maxLines = 1)
        TransportAction("CHANGE", "Change $label", true, onCycle, Modifier.weight(1f))
    }
}

