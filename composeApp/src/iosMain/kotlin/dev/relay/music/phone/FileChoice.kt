@file:OptIn(ExperimentalForeignApi::class)

package dev.relay.music.phone

import kotlinx.cinterop.ExperimentalForeignApi
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import platform.Foundation.NSURL
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTType
import platform.darwin.NSObject

/** Opens the iPhone's own file chooser and hands over copies of what was chosen. */
internal class FileChoice(private val screen: () -> UIViewController) {
    // The chooser itself doesn't hold on to the one it reports to.
    private var listener: NSObject? = null

    fun choose(types: List<UTType>, several: Boolean, onChosen: (List<Path>) -> Unit) {
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = types, asCopy = true)
        val reports = object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                listener = null
                onChosen(didPickDocumentsAtURLs.mapNotNull { (it as? NSURL)?.path?.toPath() })
            }

            override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
                listener = null
            }
        }
        listener = reports
        picker.delegate = reports
        picker.allowsMultipleSelection = several
        screen().presentViewController(picker, animated = true, completion = null)
    }
}

/** Moves [songs] into [folder]. One that is already there stays the only copy, and another with the same name gets a number. */
internal fun FileSystem.moveInto(folder: Path, songs: List<Path>): Int = songs.count { song ->
    runCatching {
        val size = metadata(song).size
        val name = song.name.substringBeforeLast('.')
        val ending = song.name.substringAfterLast('.', "")
        val places = sequenceOf(folder / song.name) + generateSequence(2) { it + 1 }.map { folder / "$name $it.$ending" }
        val place = places.first { metadataOrNull(it).let { there -> there == null || there.size == size } }
        if (exists(place)) delete(song) else atomicMove(song, place)
    }.isSuccess
}
