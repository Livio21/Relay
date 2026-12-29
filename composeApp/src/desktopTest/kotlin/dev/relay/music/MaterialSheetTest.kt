package dev.relay.music

import dev.relay.music.settings.CoverMaterial
import dev.relay.music.ui.COVER_MATERIAL_SHADER
import java.io.File
import kotlin.test.Test
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface

/** Every material on one picture, clean and worn, to look at. */
class MaterialSheetTest : AppScreens() {
    /** RELAY_COVERS names a folder with real covers to look at, which are then drawn as large as on a phone. */
    private val own = System.getenv("RELAY_COVERS")?.let { File(it).listFiles { file -> file.extension == "png" }?.sorted() }.orEmpty()

    @Test
    fun everyMaterialCleanAndWorn() {
        val side = if (own.isEmpty()) 420f else 900f
        val names = listOf("Field Notes", "Slow Return")
        val covers = own.ifEmpty { names.map(::sampleCover) }.map { Image.makeFromEncoded(it.readBytes()) }
        val effect = RuntimeEffect.makeForShader(COVER_MATERIAL_SHADER)
        val kinds = CoverMaterial.entries
        val wears = listOf(0f, 0.4f, 1f)
        val surface = Surface.makeRasterN32Premul((side * wears.size + 20 * (wears.size - 1)).toInt(), ((side + 20) * 5).toInt())
        kinds.chunked(5).forEachIndexed { sheet, some ->
            surface.canvas.clear(0xFF101010.toInt())
            some.forEachIndexed { row, kind ->
                wears.forEachIndexed { column, wear ->
                    val cover = covers[row % covers.size]
                    surface.canvas.save()
                    surface.canvas.translate(column * (side + 20), row * (side + 20))
                    surface.canvas.drawImageRect(cover, Rect.makeWH(cover.width.toFloat(), cover.height.toFloat()), Rect.makeWH(side, side), SamplingMode.LINEAR, null, true)
                    for (pass in if (wear > 0f) listOf(0, 1, -1) else listOf(0, 1)) {
                        val numbers = floatArrayOf(side, side, 0.10f, -0.08f, 0f, 0f, kind.number.toFloat(), 1f, pass.toFloat(), wear, 7f * (row + 1))
                        val shader = RuntimeShaderBuilder(effect).apply { uniform("v", numbers) }.makeShader()
                        surface.canvas.drawRect(Rect.makeWH(side, side), Paint().also { it.shader = shader; it.blendMode = if (pass == 1) BlendMode.PLUS else BlendMode.SRC_OVER })
                    }
                    surface.canvas.restore()
                }
            }
            write(surface.makeImageSnapshot(), "materials-$sheet.png")
        }
    }
}
