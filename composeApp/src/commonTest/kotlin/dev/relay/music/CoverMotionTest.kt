package dev.relay.music

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import dev.relay.music.settings.CoverTurn
import dev.relay.music.ui.PhoneLevel
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoverMotionTest {
    private fun CoverMotion.rest(): Int {
        var frames = 1
        while (step(1f / 60f)) frames++
        return frames
    }

    @Test
    fun aPressTurnsTheCoverAndLettingGoFlattensIt() {
        val motion = CoverMotion()
        assertFalse(motion.step(1f / 60f))
        motion.press(Offset(100f, 0f), Size(100f, 100f))
        assertTrue(motion.rest() in 10..50)
        assertEquals(listOf(9f, -9f, 1f, -1f), listOf(motion.x, motion.y, motion.lightX, motion.lightY))
        // A finger on the cover wins over the phone.
        motion.lean(-1f, 0f)
        assertFalse(motion.step(1f / 60f))
        motion.release()
        motion.rest()
        assertEquals(listOf(0f, 0f, 0f), listOf(motion.x, motion.y, motion.lightX))
        // A hand that shakes a little changes nothing.
        motion.lean(0.01f, -0.01f)
        assertFalse(motion.step(1f / 60f))
    }

    @Test
    fun touchAndPhoneEachHaveTheirOwnTiltAndSpeed() {
        val motion = CoverMotion().apply {
            touch = CoverTurn(degrees = 20, speed = 100)
            phone = CoverTurn(degrees = 4, speed = 0)
        }
        motion.press(Offset(100f, 50f), Size(100f, 100f))
        val quick = motion.rest()
        assertEquals(20f, motion.x)
        motion.release()
        motion.rest()
        motion.lean(1f, 0f)
        val slow = motion.rest()
        assertEquals(4f, motion.x)
        assertTrue(slow > quick * 4, "$slow $quick")
    }

    /** The phone lying flat, with its right side [right] and its top edge [top] radians lower. */
    private fun rotation(right: Float = 0f, top: Float = 0f) = floatArrayOf(
        cos(right), -sin(top) * sin(right), cos(top) * sin(right),
        0f, cos(top), sin(top),
        -sin(right), -sin(top) * cos(right), cos(top) * cos(right),
    )

    @Test
    fun thePhoneTurnsTheCoverTheWayTheScreenIsHeld() {
        fun lean(rotation: FloatArray, turns: Int = 0) = PhoneLevel().run {
            turned(rotation(), turns, 0.0)
            turned(rotation, turns, 0.0)
            x to y
        }
        val (rightX, rightY) = lean(rotation(right = 0.2f))
        assertTrue(rightX > 0.5f && rightY in -0.01f..0.01f, "$rightX $rightY")
        val (topX, topY) = lean(rotation(top = 0.2f))
        assertTrue(topX in -0.01f..0.01f && topY < -0.5f, "$topX $topY")
        // On its left side, the phone's right edge is the top of the picture.
        val (sideX, sideY) = lean(rotation(right = 0.2f), turns = 1)
        assertTrue(sideX in -0.01f..0.01f && sideY < -0.5f, "$sideX $sideY")
        assertEquals(1f, lean(rotation(right = 1f)).first)
    }

    @Test
    fun aNewWayOfHoldingThePhoneBecomesLevel() {
        val level = PhoneLevel()
        level.turned(rotation(), 0, 0.0)
        for (step in 1..1000) level.turned(rotation(right = 0.3f), 0, step / 50.0)
        assertEquals(0f, level.x, 0.02f)
    }
}
