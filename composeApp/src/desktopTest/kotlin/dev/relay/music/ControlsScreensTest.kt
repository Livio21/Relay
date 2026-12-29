package dev.relay.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.dp
import dev.relay.music.settings.Appearance
import dev.relay.music.ui.ActionKind
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayTheme
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import kotlin.math.abs
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Every kind of button while it is left alone, pointed at, pressed and reached with the keyboard. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class ControlsScreensTest {
    @BeforeTest
    fun reset() = showPlainly(Appearance())

    private var clicks = 0

    /** Four buttons in a row at the top, one of each kind, then three in a row and one that is off. */
    private fun buttons(name: String, act: ImageComposeScene.() -> Unit) = screenshot("controls/$name.png", 720, 400, act) {
        RelayTheme {
            Column(Modifier.fillMaxSize().background(RelayColors.Ink).padding(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (kind in ActionKind.entries) TransportAction(kind.name, kind.name, true, { clicks++ }, Modifier.weight(1f), kind = kind)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (label in listOf("ADD TO PLAYLIST", "SAVE AS PLAYLIST", "CLEAR QUEUE")) TransportAction(label, label, true, {}, Modifier.weight(1f))
                }
                TransportAction("SCAN AGAIN", "off", false, {}, Modifier.fillMaxWidth())
            }
        }
    }

    private fun ImageComposeScene.mouse(type: PointerEventType, x: Float, down: Boolean = false) {
        sendPointerEvent(type, Offset(x, 68f), timeMillis = sceneTimeMs, buttons = PointerButtons(isPrimaryPressed = down), button = PointerButton.Primary.takeIf { type != PointerEventType.Move })
    }

    private fun ImageComposeScene.tab() {
        sendKeyEvent(KeyEvent(Key.Tab, KeyEventType.KeyDown))
        sendKeyEvent(KeyEvent(Key.Tab, KeyEventType.KeyUp))
    }

    /** Whether the pixel just inside the first button's left edge has the outline's accent colour. */
    private fun outlined(image: Image): Boolean {
        val pixel = Bitmap.makeFromImage(image).getColor(22, 68)
        val accent = RelayColors.Signal
        return listOf(16 to accent.red, 8 to accent.green, 0 to accent.blue).all { (shift, wanted) -> abs((pixel shr shift and 255) - wanted * 255) < 24 }
    }

    @Test
    fun aClickLeavesNoOutlineAndTheKeyboardDrawsOne() {
        buttons("clicked") {
            mouse(PointerEventType.Move, 90f)
            mouse(PointerEventType.Press, 90f, down = true)
            settle(200).close()
            mouse(PointerEventType.Release, 90f)
            mouse(PointerEventType.Move, 700f)
            assertFalse(outlined(settle(600)), "A click left the keyboard's outline")
        }
        assertEquals(1, clicks)
        buttons("keyboard") {
            tab()
            assertTrue(outlined(settle(600)), "The keyboard's place can't be seen")
        }
    }

    @Test
    fun everyKindShowsThatItIsPointedAtAndPressed() {
        ActionKind.entries.forEachIndexed { i, kind ->
            val x = 90f + i * 178f
            buttons("${kind.name.lowercase()}-pressed") {
                val rest = settle(100)
                mouse(PointerEventType.Move, x)
                val pointed = settle(300)
                write(pointed, "controls/${kind.name.lowercase()}-pointed.png")
                mouse(PointerEventType.Press, x, down = true)
                val pressed = settle(300)
                assertTrue(difference(rest, pointed) > 0.1f, "$kind doesn't show the pointer: ${difference(rest, pointed)}")
                assertTrue(difference(pointed, pressed) > 0.2f, "$kind doesn't show a press: ${difference(pointed, pressed)}")
            }
        }
    }
}
