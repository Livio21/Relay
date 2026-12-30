package dev.relay.music

import androidx.compose.ui.graphics.asSkiaBitmap
import dev.relay.music.ui.FOUND_SIDE
import dev.relay.music.ui.heldDepth
import kotlin.math.sqrt
import dev.relay.music.ui.COVER_DEPTH_SHADER
import dev.relay.music.ui.DEPTH_SIDE
import dev.relay.music.ui.coverDepth
import dev.relay.music.ui.greyPicture
import dev.relay.music.ui.squared
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface

/** Finding what stands in front on a cover, and moving it. */
class CoverDepthTest : AppScreens() {
    private val n = DEPTH_SIDE
    private fun picture(colour: (x: Float, y: Float) -> Int) = IntArray(n * n) { colour((it % n + 0.5f) / n, (it / n + 0.5f) / n) or (0xFF shl 24) }
    private fun FloatArray.at(x: Float, y: Float) = this[(y * n).toInt() * n + (x * n).toInt()]

    @Test
    fun whatStandsInTheMiddleIsInFrontAndTheEdgesStay() {
        val depth = assertNotNull(coverDepth(picture { x, y -> if (hypot(x - 0.5f, y - 0.55f) < 0.22f) 0xD04020 else 0x203050 }))
        assertTrue(depth.at(0.5f, 0.55f) > 0.9f)
        assertTrue(depth.at(0.12f, 0.12f) < 0.1f)
        for (i in 0 until n) for (at in listOf(i, i * n, i * n + n - 1, (n - 1) * n + i)) assertEquals(0f, depth[at], 0.001f)
        assertTrue(depth.all { it in 0f..1f })
    }

    @Test
    fun aCoverWithNothingInFrontHasNoDepth() {
        assertNull(coverDepth(picture { _, _ -> 0x808080 }))
        assertNull(coverDepth(picture { _, y -> (0x40 + (y * 40).toInt()) * 0x010101 }))
    }

    @Test
    fun aStraightFrameStaysStraight() {
        val frame = { x: Float, y: Float -> maxOf(abs(x - 0.5f), abs(y - 0.5f)) < 0.3f }
        val depth = coverDepth(picture { x, y -> if (frame(x, y)) 0xE0D8C0 else 0x202020 })
        if (depth != null) for (place in listOf(0.3f, 0.5f, 0.7f)) for (side in listOf(0.2f, 0.8f)) {
            assertTrue(depth.at(place, side) < 0.12f, "$place $side ${depth.at(place, side)}")
            assertTrue(depth.at(side, place) < 0.12f)
        }
    }

    @Test
    fun foundDepthsKeepWordsAtTheEdgesAndFramesInPlace() {
        val m = FOUND_SIDE
        val near = ByteArray(m * m) { -1 }
        val plain = heldDepth(near, picture { _, _ -> 0x808080 })
        fun FloatArray.found(x: Float, y: Float) = this[(y * m).toInt() * m + (x * m).toInt()]
        assertTrue(plain.found(0.5f, 0.5f) > 0.99f)
        // The whole strip that a title stands in, not only the last row.
        for (i in 0..20) for (j in 0..6) {
            val along = i * 0.0499f
            val in7 = j * 0.01f
            for (depth in listOf(plain.found(along, in7), plain.found(in7, along), plain.found(along, 0.999f - in7), plain.found(0.999f - in7, along))) assertEquals(0f, depth, 0.001f)
        }
        val framed = heldDepth(near, picture { x, y -> if (maxOf(abs(x - 0.5f), abs(y - 0.5f)) < 0.25f) 0xE0D8C0 else 0x202020 })
        assertTrue(framed.found(0.25f, 0.5f) < 0.1f)
        assertTrue(framed.found(0.5f, 0.5f) > 0.9f)
    }

    /** Pictures to look at: the covers in the folder that `RELAY_COVERS` names, at rest, turned both ways, and their depths. */
    @Test
    fun turnedCovers() {
        val files = System.getenv("RELAY_COVERS")?.let { File(it).listFiles()!!.filter { it.extension != "depths" }.sorted() } ?: listOf("Field Notes", "Slow Return").map(::sampleCover)
        val side = 300f
        val surface = Surface.makeRasterN32Premul((side * 4).toInt(), (side * files.size).toInt())
        files.forEachIndexed { row, file ->
            val read = ImageIO.read(file)
            val cover = Image.makeFromEncoded(file.readBytes())
            val small = squared(read.getRGB(0, 0, read.width, read.height, null, 0, read.width), read.width, read.height)
            // An add-on's answer beside the cover, if there is one.
            val found = File(file.path + ".depths").takeIf { it.isFile }?.readBytes()
            val depth = if (found != null) heldDepth(found, small) else coverDepth(small)
            println("depth ${file.name} ${depth?.average()}")
            val grey = depth?.let { greyPicture(IntArray(it.size) { at -> (it[at] * 255).toInt() * 0x010101 or (0xFF shl 24) }, sqrt(it.size.toFloat()).toInt()).asSkiaBitmap() }
            for (column in 0..3) {
                surface.canvas.save()
                surface.canvas.translate(column * side, row * side)
                val whole = Rect.makeWH(side, side)
                if (column == 3) grey?.let { surface.canvas.drawImageRect(Image.makeFromBitmap(it), whole) }
                else {
                    val builder = RuntimeShaderBuilder(RuntimeEffect.makeForShader(COVER_DEPTH_SHADER))
                    val paint = Paint()
                    if (grey != null) {
                        builder.child("depth", grey.makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR))
                        builder.uniform("side", grey.width.toFloat())
                        builder.uniform("v", floatArrayOf((column - 1) * 0.03f, (column - 1) * 0.015f, side, side))
                        paint.imageFilter = ImageFilter.makeRuntimeShader(builder, "cover", null)
                    }
                    surface.canvas.saveLayer(whole, paint)
                    surface.canvas.drawImageRect(cover, Rect.makeWH(cover.width.toFloat(), cover.height.toFloat()), whole, SamplingMode.LINEAR, null, true)
                    surface.canvas.restore()
                }
                surface.canvas.restore()
            }
        }
        write(surface.makeImageSnapshot(), "cover-depth.png")
    }
}
