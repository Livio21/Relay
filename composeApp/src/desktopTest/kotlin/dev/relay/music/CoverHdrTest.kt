package dev.relay.music

import dev.relay.music.settings.CoverMaterial
import dev.relay.music.settings.Appearance
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.relay.music.ui.COVER_MATERIAL_SHADER
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.applyAppearance
import dev.relay.music.ui.screenValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.Surface

/** The brightest light on covers, drawn with room for more than white. What a screen makes of it only a phone can show. */
class CoverHdrTest : AppScreens() {
    private val side = 300

    /** Draws a shader over a grey cover with room for more than white, and gives every pixel's brightest colour. */
    private fun draw(source: String, numbers: FloatArray, blend: BlendMode = BlendMode.SRC_OVER, name: String? = null): List<Float> {
        val info = ImageInfo(side, side, ColorType.RGBA_F16, ColorAlphaType.PREMUL, ColorSpace.sRGB)
        val surface = Surface.makeRaster(info)
        surface.canvas.clear(0xFF606060.toInt())
        val shader = RuntimeShaderBuilder(RuntimeEffect.makeForShader(source)).apply { uniform("v", numbers) }.makeShader()
        surface.canvas.drawRect(Rect.makeWH(side.toFloat(), side.toFloat()), Paint().also { it.shader = shader; it.blendMode = blend })
        val image = surface.makeImageSnapshot()
        name?.let { write(image, it) }
        val bitmap = Bitmap().also { it.allocPixels(info); check(surface.readPixels(it, 0, 0)) }
        val bytes = java.nio.ByteBuffer.wrap(bitmap.readPixels()!!).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        check(bytes.capacity() == side * side * 8)
        return (0 until side * side).map { at -> (0..2).maxOf { half(bytes.getShort(at * 8 + it * 2).toInt()) } }
    }

    /** A 16-bit float, as the surface keeps its colours. */
    private fun half(bits: Int): Float {
        val exponent = bits shr 10 and 31
        val rest = (bits and 1023) / 1024f
        val size = if (exponent == 0) rest / 16384f else (1f + rest) * 2f.pow(exponent - 15)
        return if (bits and 0x8000 != 0) -size else size
    }

    private fun material(kind: CoverMaterial, brightest: Float) =
        floatArrayOf(side.toFloat(), side.toFloat(), 0.05f, 0.05f, 0f, 0f, kind.number.toFloat(), 1f, 1f + brightest, 0f, 0f)

    @Test
    fun theShineOfHardMaterialsGoesAboveWhiteAndTheRestDoesNot() {
        val brightest = screenValue(2f)
        val dull = setOf(CoverMaterial.PAPER, CoverMaterial.WORN, CoverMaterial.LINEN)
        for (kind in CoverMaterial.entries.drop(1)) {
            val pixels = draw(COVER_MATERIAL_SHADER, material(kind, brightest), name = "hdr-${kind.name.lowercase()}.png")
            val above = pixels.count { it > 1.01f } / pixels.size.toFloat()
            println("HDR $kind max ${pixels.max()} above white $above")
            if (kind in dull) assertEquals(0f, above, "$kind")
            else assertTrue(pixels.max() in 1.1f..brightest + 0.01f && above in 0.002f..0.35f, "$kind: ${pixels.max()}, $above")
        }
    }

    /** Why the bright parts are laid over the cover: light that is added ends at normal white. */
    @Test
    fun addedLightEndsAtWhiteAndLaidLightDoesNot() {
        val light = "uniform float v[1]; half4 main(float2 at) { return half4(half3(v[0]), 1.0); }"
        assertEquals(1f, draw(light, floatArrayOf(1.4f), BlendMode.PLUS).max(), 0.01f)
        assertEquals(1.4f, draw(light, floatArrayOf(1.4f)).max(), 0.01f)
    }

    @Test
    fun theFlowsThreadsGoAboveWhite() {
        val brightest = screenValue(2f)
        val numbers = floatArrayOf(side.toFloat(), side.toFloat(), 24f, 0.6f, 0.4f, 0.3f, 0.9f, 0.4f, 0.2f, 0.3f, 0.5f, 0.9f, 0.5f, 0.9f, 0.4f, 0f, 0f, 0f, brightest, 1f, 1f).copyOf(FLOW_NUMBERS)
        val pixels = draw(FLOW_SHADER, numbers, name = "hdr-flow.png")
        val above = pixels.count { it > 1.01f } / pixels.size.toFloat()
        println("HDR flow max ${pixels.max()} above white $above")
        assertTrue(pixels.max() in 1.1f..brightest + 0.01f && above in 0.002f..0.4f, "${pixels.max()}, $above")
    }

    /** At normal white the extra light is not there yet, so it can come and go without a jump. */
    @Test
    fun theExtraLightStartsFromNothing() {
        val cover = 0x60 / 255f
        for (kind in CoverMaterial.entries.drop(1)) assertEquals(cover, draw(COVER_MATERIAL_SHADER, material(kind, 1.0001f)).max(), 0.01f, "$kind")
    }

    /** How much of the cover the CD case's extra light takes away. */
    @Test
    fun theCdCaseLeavesTheCoverInSight() {
        val pixels = draw(COVER_MATERIAL_SHADER, material(CoverMaterial.CD_CASE, screenValue(2f)))
        val changed = pixels.count { it > 0x60 / 255f + 0.1f } / pixels.size.toFloat()
        println("HDR CD case changes $changed")
        assertTrue(changed < 0.06f, "$changed")
    }

    @Test
    fun aScreenWithoutHdrStaysAtNormalWhite() {
        applyAppearance(Appearance(coverHdr = true, coverHdrPercent = 300))
        try {
            screenshot("hdr-not-here.png") { RelayAppContent(state(), sampleActions()) }
            assertEquals(3f, RelayPresentation.coverHdr)
            assertEquals(1f, RelayPresentation.coverBrightest)
        } finally {
            applyAppearance(Appearance())
        }
    }

    /** The switch for HDR has its brightness and the low notes right under it, and what needs it switches it on. */
    @Test
    fun lightAndBeatHoldsAllOfHdr() {
        var appearance by mutableStateOf(Appearance())
        screenshot("hdr-settings.png", height = 2_600, interact = {
            settle().close()
            tap(700f, LOW_NOTES_Y)
            write(settle(), "hdr-settings-on.png")
            assertEquals(Appearance(coverHdr = true, beatLight = true), appearance)
        }) { Column(Modifier.padding(16.dp)) { LightChoices(appearance, { _, to -> appearance = to }, hasHdr = true) } }
    }

    private companion object {
        const val LOW_NOTES_Y = 330f
    }
}
