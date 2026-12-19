package moe.boundless.kmp.settings.textreplace

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.preferences.reader.TextReplaceJson
import moe.boundless.feature.settings.textreplace.TextReplaceEvent
import moe.boundless.feature.settings.textreplace.TextReplaceViewModel
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.pages.TextReplaceScreen
import org.koin.compose.viewmodel.koinViewModel
import java.io.ByteArrayOutputStream
import java.io.File

/** The Text Replacement page over the shared Mint [TextReplaceScreen]; sharing and the file picker are the system's. */
@Composable
fun TextReplaceRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<TextReplaceViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (TextReplaceEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) scope.launch { onEvent(readRules(context, uri)) }
        }
    MintPage { padding, animate ->
        TextReplaceScreen(
            state,
            onEvent,
            onShare = { name, text -> share(context, name, text) },
            onImport = { picker.launch(arrayOf("application/json", "text/plain", "*/*")) },
            onBack = onBack,
            contentPadding = padding,
            animate = animate,
        )
    }
}

// Reads a rules file off the main thread; a file past the limit or one that cannot be read is told to the holder as such.
private suspend fun readRules(
    context: Context,
    uri: Uri,
): TextReplaceEvent =
    withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(BUFFER)
                while (true) {
                    val read = stream.read(buffer)
                    if (read < 0) break
                    if (out.size() + read >
                        TextReplaceJson.MAX_IMPORT_BYTES
                    ) {
                        return@runCatching TextReplaceEvent.ImportFailed(tooLarge = true)
                    }
                    out.write(buffer, 0, read)
                }
                TextReplaceEvent.Import(out.toString(Charsets.UTF_8.name()))
            } ?: TextReplaceEvent.ImportFailed()
        }.getOrDefault(TextReplaceEvent.ImportFailed())
    }

// Hands the rules file to the share sheet as a file under the cache.
private fun share(
    context: Context,
    fileName: String,
    text: String,
): Boolean =
    runCatching {
        val directory = File(context.cacheDir, "text-replace-share").apply { mkdirs() }
        directory.listFiles()?.forEach { it.delete() }
        val file = File(directory, fileName).apply { writeText(text) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.reader.share", file, fileName)
        val send =
            Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.textreplace_share_subject))
                clipData = ClipData.newRawUri(fileName, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        val chooser =
            Intent.createChooser(send, context.getString(R.string.textreplace_share_title)).apply {
                clipData = send.clipData
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        context.startActivity(chooser)
        true
    }.getOrDefault(false)

private const val BUFFER = 8192
