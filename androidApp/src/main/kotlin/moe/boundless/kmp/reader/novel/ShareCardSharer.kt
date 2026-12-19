package moe.boundless.kmp.reader.novel

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import java.io.File

/**
 * Writes the card as a PNG under `cacheDir/reader_share/` and hands it to the system share sheet through the app's `FileProvider`
 * (`<applicationId>.reader.share`, declared by the wiring task), because an image `ACTION_SEND` needs a content URI and the app asks
 * for no storage permission. Older cards are deleted first. The names and the sweep are [ShareCardFiles]; this is the file system and
 * the intent.
 */
internal object ShareCardSharer {
    private const val PNG_QUALITY = 100

    /** Writes [bitmap] as a new card and returns its file, or null when the file could not be written. */
    fun write(
        context: Context,
        bitmap: Bitmap,
        stamp: Long,
    ): File? =
        try {
            val directory = File(context.cacheDir, ShareCardFiles.plan(emptyList(), stamp).directory).apply { mkdirs() }
            val plan = ShareCardFiles.plan(directory.list()?.toList().orEmpty(), stamp)
            plan.delete.forEach { File(directory, it).delete() }
            File(directory, plan.name).also { file ->
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: java.io.IOException) {
            null
        }

    /** The chooser that shares [file] as an image, or null when the provider is not declared (the app has no path file yet). */
    fun intent(
        context: Context,
        file: File,
        title: String,
    ): Intent? {
        val uri = uriOf(context, file) ?: return null
        val spec = ShareCardFiles.intentSpec()
        val send =
            Intent(Intent.ACTION_SEND).apply {
                type = spec.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(file.name, uri)
                if (spec.grantRead) addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        return Intent.createChooser(send, title).apply {
            clipData = send.clipData
            if (spec.grantRead) addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun uriOf(
        context: Context,
        file: File,
    ): Uri? =
        try {
            FileProvider.getUriForFile(context, ShareCardFiles.authority(context.packageName), file)
        } catch (e: IllegalArgumentException) {
            // No provider or no path for this directory: the wiring task declares both.
            null
        }
}
