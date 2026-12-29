package dev.relay.music.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import java.io.ByteArrayOutputStream

internal actual fun ImageBitmap.jpeg(): ByteArray? =
    ByteArrayOutputStream().use { out -> out.takeIf { asAndroidBitmap().compress(Bitmap.CompressFormat.JPEG, 92, it) }?.toByteArray() }
