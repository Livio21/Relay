package dev.relay.music.party

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.net.toUri
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** A cover that is on this phone, small enough to send to a guest. Covers that are still online are left out. */
internal fun smallCover(context: Context, artworkUri: String?): ByteArray? {
    val uri = artworkUri?.toUri()?.takeIf { it.scheme == "file" || it.scheme == "content" } ?: return null
    fun open(): InputStream? = context.contentResolver.openInputStream(uri)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
    val shortest = minOf(bounds.outWidth, bounds.outHeight)
    if (shortest <= 0) return null
    val options = BitmapFactory.Options().apply {
        inSampleSize = 1
        while (shortest / (inSampleSize * 2) >= COVER_SIDE) inSampleSize *= 2
    }
    val picture = open()?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
    return try {
        ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray()
    } finally {
        picture.recycle()
    }
}

private const val COVER_SIDE = 320
