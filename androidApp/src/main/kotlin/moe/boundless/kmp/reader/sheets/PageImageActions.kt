package moe.boundless.kmp.reader.sheets

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.images.ImageRef
import moe.boundless.kmp.R
import moe.boundless.kmp.reader.platform.readerImageLoader
import java.io.File

/** What the page actions do with the picture of the page: hand it to the share sheet, or keep a copy in Pictures. */
internal class PageImageActions(
    private val context: Context,
    private val loader: ImageLoader,
    private val scope: CoroutineScope,
) {
    fun share(ref: ImageRef) {
        scope.launch {
            val bitmap = bitmapOf(ref) ?: return@launch failed()
            val file = withContext(Dispatchers.IO) { writeCache(bitmap) } ?: return@launch failed()
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.reader.share", file)
            val send =
                Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun save(ref: ImageRef) {
        scope.launch {
            val bitmap = bitmapOf(ref) ?: return@launch failed()
            val saved = withContext(Dispatchers.IO) { saveToPictures(bitmap) }
            Toast
                .makeText(
                    context,
                    if (saved) R.string.reader_sheets_actions_saved else R.string.reader_sheets_actions_save_failed,
                    Toast.LENGTH_SHORT,
                ).show()
        }
    }

    private suspend fun bitmapOf(ref: ImageRef): Bitmap? {
        val request =
            ImageRequest
                .Builder(context)
                .data(ref)
                .allowHardware(false)
                .build()
        return (loader.execute(request) as? SuccessResult)?.image?.toBitmap()
    }

    private fun failed() {
        Toast.makeText(context, R.string.reader_sheets_actions_save_failed, Toast.LENGTH_SHORT).show()
    }

    private fun writeCache(bitmap: Bitmap): File? =
        try {
            val dir = File(context.cacheDir, "reader_share").apply { mkdirs() }
            dir.listFiles()?.filter { it.name.startsWith("page-") }?.forEach { it.delete() }
            File(dir, "page-${System.currentTimeMillis()}.png").also { file ->
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        } catch (e: java.io.IOException) {
            null
        }

    // Pictures/Boundless through the media store, which needs no storage permission from Android 10 on.
    private fun saveToPictures(bitmap: Bitmap): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val values =
            ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "Inkstone-${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Inkstone")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        return try {
            resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } ?: return false
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        } catch (e: java.io.IOException) {
            resolver.delete(uri, null, null)
            false
        }
    }
}

@Composable
internal fun rememberPageImageActions(): PageImageActions {
    val context = LocalContext.current
    val loader = readerImageLoader()
    val scope = rememberCoroutineScope()
    return androidx.compose.runtime.remember(context, loader, scope) { PageImageActions(context, loader, scope) }
}
