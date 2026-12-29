package dev.relay.music.phone

import okio.FileSystem
import platform.Foundation.NSURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController

/** Opens the iPhone's share menu with a picture. False when the picture couldn't be written. */
internal fun UIViewController.sharePicture(name: String, jpeg: ByteArray): Boolean {
    val file = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / name
    runCatching { FileSystem.SYSTEM.write(file) { write(jpeg) } }.onFailure { return false }
    val menu = UIActivityViewController(listOf(NSURL.fileURLWithPath(file.toString())), null)
    // An iPad shows the menu as a balloon, which has to point at something.
    menu.popoverPresentationController?.sourceView = view
    presentViewController(menu, animated = true, completion = null)
    return true
}
