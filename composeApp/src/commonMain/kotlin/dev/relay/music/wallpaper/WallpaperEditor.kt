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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.relay.music.PickerRow
import dev.relay.music.StepSlider
import dev.relay.music.TransportAction
import dev.relay.music.haptics.HapticAction
import dev.relay.music.haptics.LocalRelayHaptics
import dev.relay.music.model.Track
import dev.relay.music.ui.ActionKind
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayType
import kotlin.math.roundToInt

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

    // Sliding one value is one step to undo, however many values it passes.
    var sliding by remember { mutableStateOf<String?>(null) }

    fun update(slider: String? = null, transform: (WallpaperPreset) -> WallpaperPreset) {
        val next = transform(draft)
        if (next == draft) return
        if (slider == null || slider != sliding) undoStack = (undoStack + draft).takeLast(UNDO_LIMIT)
        sliding = slider
        redoStack = emptyList()
        draft = next
        selected = selected.coerceIn(0, (draft.elements.size - 1).coerceAtLeast(0))
    }

    Column(modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransportAction("CANCEL", "Discard wallpaper edits", true, onCancel, Modifier.weight(1f), kind = ActionKind.QUIET)
            BasicText("EDIT WALLPAPER", style = RelayType.Track, modifier = Modifier.weight(2f).padding(top = 15.dp))
            TransportAction("SAVE", "Save the wallpaper composition", true, { onSave(draft) }, Modifier.weight(1f), kind = ActionKind.MAIN)
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransportAction("UNDO", "Undo the last edit", undoStack.isNotEmpty(), {
                redoStack = (redoStack + draft).takeLast(UNDO_LIMIT)
                draft = undoStack.last()
                undoStack = undoStack.dropLast(1)
                sliding = null
            }, Modifier.weight(1f))
            TransportAction("REDO", "Redo the undone edit", redoStack.isNotEmpty(), {
                undoStack = (undoStack + draft).takeLast(UNDO_LIMIT)
                draft = redoStack.last()
                redoStack = redoStack.dropLast(1)
                sliding = null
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
                sliding = null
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
            onChange = { slider, layout -> update(slider?.let { "$selected $it" }) { preset -> preset.withElementLayout(selected, layout) } },
        )

        BasicText(
            "Drag a part to move it, or its corner square to resize it. The sliders set exact values.",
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
            TransportAction(
                label = element.label,
                description = "Choose the ${element.label.lowercase()}",
                enabled = true,
                onClick = { onSelect(index) },
                modifier = Modifier.semantics { this.selected = active },
                kind = if (active) ActionKind.MAIN else ActionKind.NORMAL,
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

/** Exact values for the chosen part, in step with dragging it. */
@Composable
private fun FineTunePanel(element: WallpaperElement?, onChange: (slider: String?, WallpaperElementLayout) -> Unit) {
    element ?: return
    val l = element.layout

    // Tenths of a percent, so a thin progress line can still be set.
    @Composable
    fun Share(label: String, value: Float, from: Int, step: Int, update: (Float) -> WallpaperElementLayout) {
        val tenths = (value * 1000).roundToInt()
        val reading = if (tenths % 10 == 0) "${tenths / 10}%" else "${tenths / 10}.${tenths % 10}%"
        StepSlider(label, reading, tenths, from..1000, step) { onChange(label, update(it / 1000f)) }
    }

    @Composable
    fun <T> Choice(label: String, options: List<T>, selected: T, name: (T) -> String, update: (T) -> WallpaperElementLayout) =
        PickerRow(label, options, selected, "Choose the $label", name = name) { onChange(null, update(it)) }

    BasicText("FINE TUNE · ${element.label}", style = RelayType.Utility.copy(color = RelayColors.Muted), modifier = Modifier.padding(top = 16.dp))
    Share("across", l.x, 0, 10) { l.copy(x = it) }
    Share("down", l.y, 0, 10) { l.copy(y = it) }
    Share("width", l.width, 10, 10) { l.copy(width = it) }
    Share("height", l.height, 5, 5) { l.copy(height = it) }
    Share("opacity", l.opacity, 0, 50) { l.copy(opacity = it) }

    if (element !is WallpaperElement.Artwork && element !is WallpaperElement.Progress) {
        Choice("font", WallpaperFont.entries, l.font, { it.words() }) { l.copy(font = it) }
        Choice("text position", WallpaperTextAlignment.entries, l.alignment, { it.words() }) { l.copy(alignment = it) }
    }
    Choice("visible on", WallpaperVisibility.entries, l.visibility, { it.words() }) { l.copy(visibility = it) }

    BasicText("ANCHOR", style = RelayType.Utility.copy(color = RelayColors.Muted), modifier = Modifier.padding(top = 12.dp))
    AnchorGrid(l.anchor, Modifier.padding(vertical = 4.dp)) { onChange(null, l.copy(anchor = it)) }
}

private fun Enum<*>.words() = name.replace('_', ' ').lowercase()

/** The nine places a part can hang from, laid out the way they lie on the screen. */
@Composable
private fun AnchorGrid(selected: WallpaperAnchor, modifier: Modifier = Modifier, onSelect: (WallpaperAnchor) -> Unit) {
    val haptics = LocalRelayHaptics.current
    Column(modifier.widthIn(max = 240.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        WallpaperAnchor.entries.chunked(3).forEachIndexed { row, anchors ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                anchors.forEachIndexed { column, anchor ->
                    val active = anchor == selected
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .border(1.dp, if (active) RelayColors.Signal else RelayColors.Line)
                            .semantics { contentDescription = "Anchor ${anchor.words()}" }
                            .selectable(active, role = Role.RadioButton) {
                                haptics.perform(HapticAction.SELECT_TRACK)
                                onSelect(anchor)
                            }
                            .padding(10.dp),
                        contentAlignment = BiasAlignment(column - 1f, row - 1f),
                    ) {
                        Box(Modifier.size(10.dp).background(if (active) RelayColors.Signal else RelayColors.Muted))
                    }
                }
            }
        }
    }
}
