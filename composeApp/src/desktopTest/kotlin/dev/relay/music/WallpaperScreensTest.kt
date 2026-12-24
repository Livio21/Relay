package dev.relay.music

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.unit.Density
import dev.relay.music.wallpaper.ArtworkFilter
import dev.relay.music.wallpaper.EditorCanvas
import dev.relay.music.wallpaper.WallpaperEditorScreen
import dev.relay.music.wallpaper.WallpaperElement
import dev.relay.music.wallpaper.WallpaperElementLayout
import dev.relay.music.wallpaper.WallpaperMoment
import dev.relay.music.wallpaper.WallpaperPicture
import dev.relay.music.wallpaper.WallpaperPreset
import dev.relay.music.wallpaper.WallpaperVisualizer
import dev.relay.music.wallpaper.withLayout
import dev.relay.music.wallpaper.withVisualizer
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalComposeUiApi::class)
class WallpaperScreensTest {
    private val composed = WallpaperPreset(
        elements = listOf(
            WallpaperElement.Artwork(),
            WallpaperElement.Title(),
            WallpaperElement.Artist(),
            WallpaperElement.Clock(),
            WallpaperElement.Progress(),
        ),
        showMetadata = true,
    )

    private fun moment(pale: Boolean = false) = WallpaperMoment(
        coveredTracks().first().copy(artworkUri = sampleCover("Low Tide", pale).toURI().toString()),
        "21:07",
        { 0.4f },
    )

    @Test
    fun rendersWallpaperPreviews() {
        listOf(
            "bars" to composed.withVisualizer(WallpaperVisualizer.BARS),
            "wave" to composed.withVisualizer(WallpaperVisualizer.WAVE).copy(filters = listOf(ArtworkFilter.Blur(16f), ArtworkFilter.Vignette(0.6f))),
        ).forEach { (name, preset) ->
            listOf(false, true).forEach { pale ->
                screenshot("wallpaper-$name${if (pale) "-pale" else ""}.png", 540, 1140) {
                    WallpaperPicture(preset, moment(pale), Modifier.fillMaxSize())
                }
            }
        }
    }

    @Test
    fun rendersWallpaperSettings() = screenshot("wallpaper-settings.png", height = 2600) {
        RelayAppContent(
            state = sampleState(coveredTracks()).let {
                it.copy(settings = it.settings.copy(wallpaperPreset = composed.withVisualizer(WallpaperVisualizer.BARS)))
            },
            actions = sampleActions().copy(onOpenAlbumWallpaperPicker = {}, onWallpaperSettingsChange = {}),
            initialDestination = RelayDestination(view = SETTINGS_VIEW, settingsSubmenu = SettingsSubmenu.WALLPAPER),
        )
    }

    @Test
    fun rendersWallpaperEditor() = screenshot("wallpaper-editor.png", height = 2600) {
        WallpaperEditorScreen(
            initial = composed.withVisualizer(WallpaperVisualizer.WAVE),
            track = moment().track,
            positionMs = { 40_000 },
            durationMs = 100_000,
            clock = "21:07",
            onSave = {},
            onCancel = {},
        )
    }

    /** One long drag has to move an element as far as the finger went and count as one change. */
    @Test
    fun draggingMovesAnElementWithTheFinger() {
        val (before, after, gestures) = dragOnCanvas(selected = 0, from = Offset(0.3f, 0.80f), by = Offset(0f, -0.3f), element = 1)
        assertEquals(1, gestures)
        assertEquals(before.y - 0.3f, after.y, 0.01f)
        assertEquals(before.x, after.x, 0.01f)
    }

    @Test
    fun draggingTheCornerResizesFromTheFreeSide() {
        // The clock hangs from its top right corner, so its handle is at the bottom left.
        val (before, after, gestures) = dragOnCanvas(selected = 3, from = Offset(0.42f, 0.18f), by = Offset(-0.1f, 0.05f), element = 3)
        assertEquals(1, gestures)
        assertEquals(before.width + 0.1f, after.width, 0.01f)
        assertEquals(before.height + 0.05f, after.height, 0.01f)
        assertEquals(before.x, after.x)
    }

    @Test
    fun aCoverThatIsNotChosenLeavesTheDragToThePage() {
        val (before, after, gestures) = dragOnCanvas(selected = 1, from = Offset(0.5f, 0.5f), by = Offset(0f, -0.2f), element = 0)
        assertEquals(0, gestures)
        assertEquals(before, after)
    }

    private fun dragOnCanvas(selected: Int, from: Offset, by: Offset, element: Int): Triple<WallpaperElementLayout, WallpaperElementLayout, Int> {
        var preset by mutableStateOf(composed)
        var gestures = 0
        val scene = ImageComposeScene(width = 840, height = 1800, density = Density(2f)) {
            EditorCanvas(preset, selected, moment(), onSelect = {}, onGestureStart = { gestures++ }) { index, layout ->
                preset = preset.copy(elements = preset.elements.mapIndexed { at, item -> if (at == index) item.withLayout(layout) else item })
            }
        }
        val before = preset.elements[element].layout
        fun point(share: Float) = Offset((from.x + by.x * share) * 840f, 24f + (from.y + by.y * share) * 840f * 19f / 9f)
        scene.settle(200)
        scene.sendPointerEvent(PointerEventType.Press, point(0f), type = PointerType.Touch)
        repeat(20) {
            scene.sendPointerEvent(PointerEventType.Move, point((it + 1) / 20f), type = PointerType.Touch)
            scene.settle(32)
        }
        scene.sendPointerEvent(PointerEventType.Release, point(1f), type = PointerType.Touch)
        scene.settle(100)
        scene.close()
        return Triple(before, preset.elements[element].layout, gestures)
    }
}
