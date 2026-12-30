package dev.relay.music.extension

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import dev.relay.music.DepthAddOnState
import dev.relay.music.ui.DepthFinder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The app `depth-add-on`, which holds the AI model that finds depth on covers. Relay trusts only one
 * that is signed with the same key as itself. It never loads the add-on's code: it hands over the cover
 * and gets numbers back.
 */
class DepthAddOn(private val context: Context) : DepthFinder {
    private val packageName = "${context.packageName}.depth"
    private val packages = context.packageManager
    private val oneAtATime = Mutex()
    private val found = SavedDepths(File(context.cacheDir, "cover-depths"))
    private var version = 0L

    /** Null on a phone that can't draw depth or run the model. */
    var state by mutableStateOf<DepthAddOnState?>(null)
        private set

    init { refresh() }

    /** Looks again whether the add-on is there, after anything that may have changed it. */
    fun refresh() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || MODEL_ABI !in Build.SUPPORTED_ABIS) return
        version = runCatching { packages.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0)).longVersionCode }.getOrDefault(0L)
            .takeIf { packages.checkSignatures(context.packageName, packageName) == PackageManager.SIGNATURE_MATCH } ?: 0L
        if (version == 0L) found.clear()
        state = (state ?: DepthAddOnState()).copy(installed = version != 0L, problem = null)
    }

    /** Checks the file that was picked and gives the question that Android asks to install it. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    suspend fun installer(from: Uri): Result<Intent> = withContext(Dispatchers.IO) {
        runCatching {
            // Relay's own copy, so that what was checked is what gets installed.
            val folder = File(context.cacheDir, "add-on").apply { deleteRecursively(); mkdirs() }
            val copy = File(folder, "depth-add-on.apk")
            checkNotNull(context.contentResolver.openInputStream(from)) { "The file could not be opened." }.use { input ->
                copy.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        check(total <= MAX_ADD_ON_BYTES) { "That file is too large to be the depth add-on." }
                        output.write(buffer, 0, count)
                    }
                }
            }
            val flags = PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            val inside = packages.getPackageArchiveInfo(copy.path, flags)
            check(inside?.packageName == packageName) { "That file is not the depth add-on for this Relay." }
            val own = packages.getPackageInfo(context.packageName, flags).signingInfo?.apkContentsSigners.orEmpty().toSet()
            check(own.isNotEmpty() && inside.signingInfo?.apkContentsSigners.orEmpty().toSet() == own) { "That add-on was not made by the maker of this Relay." }
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", copy), "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .putExtra(Intent.EXTRA_RETURN_RESULT, true)
        }
    }

    /** The question that Android asks to remove the add-on. */
    fun remover(): Intent = Intent(Intent.ACTION_DELETE).setData("package:$packageName".toUri()).putExtra(Intent.EXTRA_RETURN_RESULT, true)

    override suspend fun find(argb: IntArray, width: Int, height: Int): ByteArray? = withContext(Dispatchers.IO) {
        val by = version
        if (by == 0L) return@withContext null
        val name = savedDepthName(argb, width, by)
        // The big and the small player ask for the same cover at once, and the second finds the first one's answer.
        oneAtATime.withLock {
            found[name] ?: run {
                state = state?.copy(working = true)
                val answer = runCatching { ask(argb, width, height) }.onFailure { Log.w("DepthAddOn", "No answer", it) }.getOrNull()
                answer?.let { found[name] = it }
                state = state?.copy(working = false, problem = if (answer == null) "The add-on did not answer, so this is Relay's guess." else null)
                answer
            }
        }
    }

    private fun ask(argb: IntArray, width: Int, height: Int): ByteArray? {
        val cover = ByteArrayOutputStream()
        val whole = Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888)
        // What one app hands another has to stay well under a megabyte.
        Bitmap.createScaledBitmap(whole, COVER_SIDE, COVER_SIDE, true).compress(Bitmap.CompressFormat.JPEG, 92, cover)
        // Unstable: if the add-on's process ends, Android doesn't end Relay's with it.
        val answer = context.contentResolver.acquireUnstableContentProviderClient(packageName)?.use { client ->
            client.call("depth", null, Bundle().apply { putByteArray("cover", cover.toByteArray()) })
        }
        return answer?.getByteArray("depths")?.takeIf { it.isEmpty() || it.size == DEPTHS }
    }

    private companion object {
        const val MODEL_ABI = "arm64-v8a"
        const val COVER_SIDE = 518
        const val MAX_ADD_ON_BYTES = 120L * 1024 * 1024
    }
}

private const val DEPTHS = 256 * 256

/** Names an answer after the cover's picture and the add-on that gave it, so a changed cover or a newer add-on is worked out again. */
internal fun savedDepthName(argb: IntArray, width: Int, version: Long): String {
    val bytes = ByteBuffer.allocate(argb.size * 4).apply { asIntBuffer().put(argb) }.array()
    return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("", limit = 16, truncated = "") { "%02x".format(it) } + "-$width-$version"
}

/** Answers kept on the phone. Android may clear them, and then covers are worked out again. */
internal class SavedDepths(private val folder: File, private val most: Int = 500) {
    operator fun get(name: String): ByteArray? {
        val file = File(folder, name)
        if (!file.isFile) return null
        val bytes = runCatching { GZIPInputStream(file.inputStream()).use { it.readBytes() } }.getOrNull()
        if (bytes == null || bytes.isNotEmpty() && bytes.size != DEPTHS) { file.delete(); return null }
        // The ones that were not used for longest go first.
        file.setLastModified(System.currentTimeMillis())
        return bytes
    }

    operator fun set(name: String, depths: ByteArray) {
        runCatching {
            folder.mkdirs()
            GZIPOutputStream(File(folder, name).outputStream()).use { it.write(depths) }
            folder.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(most).forEach { it.delete() }
        }
    }

    fun clear() { folder.deleteRecursively() }
}
