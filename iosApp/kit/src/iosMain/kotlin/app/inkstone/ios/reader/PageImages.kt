package app.inkstone.ios.reader

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.writeToURL
import platform.Photos.PHAssetChangeRequest
import platform.Photos.PHPhotoLibrary
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIImage
import platform.UIKit.popoverPresentationController
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** What the page actions do with the picture of a page on iPhone: keep a copy in Photos, or hand it to the share sheet. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal object PageImages {
    /** Adds the picture to Photos. [done] hears on the main thread whether it was saved. Photos asks for leave the first time. */
    fun save(
        bytes: ByteArray,
        done: (Boolean) -> Unit,
    ) {
        val image = imageOf(bytes) ?: return done(false)
        PHPhotoLibrary.sharedPhotoLibrary().performChanges(
            { PHAssetChangeRequest.creationRequestForAssetFromImage(image) },
            completionHandler = { saved, _ -> dispatch_async(dispatch_get_main_queue()) { done(saved) } },
        )
    }

    /** Opens the share sheet with the picture as a file named [name]. False when there was nothing to share it from. */
    fun share(
        bytes: ByteArray,
        name: String,
    ): Boolean {
        val data = dataOf(bytes)
        val file = NSURL.fileURLWithPath(NSTemporaryDirectory() + name)
        val item: Any = if (data.writeToURL(file, atomically = true)) file else imageOf(bytes) ?: return false
        return present(item)
    }

    /** Opens the share sheet with a passage of text. */
    fun shareText(text: String) {
        if (text.isBlank()) return
        present(text)
    }

    private fun present(item: Any): Boolean {
        val presenter = ReaderWindowState.presenter() ?: return false
        val sheet = UIActivityViewController(activityItems = listOf(item), applicationActivities = null)
        // On iPad the sheet is a popover and needs somewhere to point, or UIKit stops the app.
        sheet.popoverPresentationController?.let { popover ->
            popover.sourceView = presenter.view
            popover.sourceRect = presenter.view.bounds.useContents { CGRectMake(size.width / 2, size.height / 2, 1.0, 1.0) }
        }
        presenter.presentViewController(sheet, animated = true, completion = null)
        return true
    }

    /** The file name of a page: the title, the chapter and the page, with the extension its bytes say. */
    fun fileName(
        title: String,
        chapter: String,
        page: Int,
        bytes: ByteArray,
    ): String {
        val clean = "$title $chapter".replace(Regex("[^A-Za-z0-9 _-]"), "").trim().replace(Regex("\\s+"), " ").take(NAME_MAX)
        return "${clean.ifEmpty { "Page" }} p$page.${extensionOf(bytes)}"
    }

    // UIKit reads the usual formats; anything else Skia can read goes over as a PNG.
    private fun imageOf(bytes: ByteArray): UIImage? {
        UIImage.imageWithData(dataOf(bytes))?.let { return it }
        val png =
            runCatching { Image.makeFromEncoded(bytes).encodeToData(EncodedImageFormat.PNG)?.bytes }.getOrNull() ?: return null
        return UIImage.imageWithData(dataOf(png))
    }

    private fun dataOf(bytes: ByteArray): NSData =
        if (bytes.isEmpty()) {
            NSData()
        } else {
            bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
        }

    private fun extensionOf(bytes: ByteArray): String =
        when {
            bytes.size > 3 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() -> "png"
            bytes.size > 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "jpg"
            bytes.size > 11 && bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() -> "webp"
            bytes.size > 3 && bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() -> "gif"
            else -> "jpg"
        }

    private const val NAME_MAX = 60
}
