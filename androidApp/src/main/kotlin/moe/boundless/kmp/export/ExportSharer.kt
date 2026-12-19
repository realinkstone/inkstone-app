package moe.boundless.kmp.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import moe.boundless.feature.downloads.export.ExportedFile
import moe.boundless.kmp.R
import java.io.File

/** What the share intent says about [files]: one kind of file keeps its own type, a mix is any file. */
internal object ExportMime {
    const val CBZ = "application/vnd.comicbook+zip"
    const val EPUB = "application/epub+zip"
    const val PDF = "application/pdf"
    const val ZIP = "application/zip"
    const val HTML = "text/html"
    const val TEXT = "text/plain"
    const val ANY = "*/*"

    fun of(names: List<String>): String = names.map(::typeOf).toSet().singleOrNull() ?: ANY

    private fun typeOf(name: String): String =
        when (name.substringAfterLast('.', "").lowercase()) {
            "epub" -> EPUB
            "pdf" -> PDF
            "zip" -> ZIP
            "html" -> HTML
            "txt" -> TEXT
            else -> CBZ
        }
}

/**
 * Hands the finished files to the system share sheet through the app's file provider, so the receiving app can read them without
 * the app holding a public file. The files live below the cache folder the provider exposes as `boundless_export`.
 */
internal fun shareExport(
    context: Context,
    files: List<ExportedFile>,
): Boolean {
    if (files.isEmpty()) return false
    val authority = "${context.packageName}.reader.share"
    val uris =
        runCatching { files.map { FileProvider.getUriForFile(context, authority, File(it.path), it.name) } }
            .getOrNull() ?: return false
    val mime = ExportMime.of(files.map { it.name })
    val send =
        Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
            type = mime
            if (uris.size == 1) {
                putExtra(Intent.EXTRA_STREAM, uris.single())
            } else {
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            }
            clipData =
                ClipData.newRawUri(files.first().name, uris.first()).also { clip ->
                    uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
                }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    val chooser =
        Intent.createChooser(send, context.getString(R.string.export_share_title)).apply {
            clipData = send.clipData
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    return runCatching { context.startActivity(chooser) }.isSuccess
}
