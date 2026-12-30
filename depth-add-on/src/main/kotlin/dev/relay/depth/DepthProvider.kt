package dev.relay.depth

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import java.nio.FloatBuffer

/** Relay's only way in: it calls `depth` with a cover as a JPEG and gets the depths back. Nothing is kept here. */
class DepthProvider : ContentProvider() {
    private val environment by lazy { OrtEnvironment.getEnvironment().apply { setTelemetry(false) } }
    private val session by lazy {
        val model = context!!.assets.open("depth-anything-v2-small-uint8.onnx").use { it.readBytes() }
        OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(4)
            environment.createSession(model, options)
        }
    }

    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (context!!.packageManager.checkSignatures(Binder.getCallingUid(), Process.myUid()) != PackageManager.SIGNATURE_MATCH) {
            throw SecurityException("Only Relay can use this add-on.")
        }
        val cover = extras?.getByteArray("cover")?.takeIf { method == "depth" } ?: return null
        return Bundle().apply { putByteArray("depths", depths(cover)) }
    }

    @Synchronized
    private fun depths(cover: ByteArray): ByteArray? {
        val picture = BitmapFactory.decodeByteArray(cover, 0, cover.size) ?: return null
        val pixels = IntArray(MODEL_SIDE * MODEL_SIDE)
        Bitmap.createScaledBitmap(picture, MODEL_SIDE, MODEL_SIDE, true).getPixels(pixels, 0, MODEL_SIDE, 0, 0, MODEL_SIDE, MODEL_SIDE)
        val shape = longArrayOf(1, 3, MODEL_SIDE.toLong(), MODEL_SIDE.toLong())
        return OnnxTensor.createTensor(environment, FloatBuffer.wrap(modelInput(pixels)), shape).use { input ->
            session.run(mapOf("pixel_values" to input)).use { result ->
                val numbers = (result[0] as OnnxTensor).floatBuffer
                answer(FloatArray(numbers.remaining()).also(numbers::get))
            }
        }
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
}
