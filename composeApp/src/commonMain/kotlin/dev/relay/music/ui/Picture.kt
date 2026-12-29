package dev.relay.music.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

/** How wide a shared picture is at least, whatever the size of the screen it was made on. */
internal const val PICTURE_WIDTH = 1080

/** Keeps what is drawn here in [picture] as well, large enough to share. */
internal fun Modifier.keepPicture(picture: GraphicsLayer): Modifier = drawWithContent {
    val grow = if (size.width > 0f) (PICTURE_WIDTH / size.width).coerceAtLeast(1f) else 1f
    picture.record(size = IntSize((size.width * grow).roundToInt(), (size.height * grow).roundToInt())) {
        scale(grow, grow, Offset.Zero) { this@drawWithContent.drawContent() }
    }
    drawContent()
}

/** The picture as the bytes of a JPEG file, or null when this device couldn't make it. */
internal expect fun ImageBitmap.jpeg(): ByteArray?
