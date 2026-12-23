package dev.relay.music.extension

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import dev.relay.music.settings.OWN_PICTURE_PACK
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

private const val LONGEST_SIDE = 2_048
private const val MAX_BYTES = 2 * 1024 * 1024

/**
 * Copies the photo at [uri] into Relay's own storage, small enough for a background and the right way
 * up, and returns its name there. The photo itself is only read.
 */
internal fun ThemeAssetStore.importOwnPicture(context: Context, uri: Uri): Result<String> = runCatching {
    val picture = requireNotNull(readSmall(context, uri)) { "Relay can't open that picture." }
    val bytes = generateSequence(90) { it - 15 }.takeWhile { it > 0 }
        .map { quality -> ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray() }
        .first { it.size <= MAX_BYTES }
    import(OWN_PICTURE_PACK, bytes).getOrThrow().also { keepOnly(OWN_PICTURE_PACK, it) }
}

private fun readSmall(context: Context, uri: Uri): Bitmap? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val scale = LONGEST_SIDE.toFloat() / max(info.size.width, info.size.height)
            if (scale < 1f) decoder.setTargetSize(side(info.size.width, scale), side(info.size.height, scale))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }
    fun open() = context.contentResolver.openInputStream(uri)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
    val longest = max(bounds.outWidth, bounds.outHeight)
    if (longest <= 0) return null
    val options = BitmapFactory.Options().apply {
        inSampleSize = 1
        while (longest / (inSampleSize * 2) >= LONGEST_SIDE) inSampleSize *= 2
    }
    val read = open()?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
    val scale = (LONGEST_SIDE.toFloat() / max(read.width, read.height)).coerceAtMost(1f)
    val turn = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) 0f else open()?.use {
        when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    } ?: 0f
    val matrix = Matrix().apply { postScale(scale, scale); postRotate(turn) }
    return Bitmap.createBitmap(read, 0, 0, read.width, read.height, matrix, true)
}

private fun side(length: Int, scale: Float) = (length * scale).roundToInt().coerceIn(1, LONGEST_SIDE)
