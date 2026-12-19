package moe.boundless.kmp.settings.backup

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.feature.backup.screen.BackupEvent
import moe.boundless.feature.backup.screen.BackupViewModel
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.pages.BackupScreen
import org.koin.compose.viewmodel.koinViewModel
import java.io.File
import java.io.IOException
import java.util.UUID

private const val IMPORT_DIRECTORY = "backup-import"

/**
 * The Backup and Restore page, pushed over the tabs from the More hub: hosts the shared Mint
 * [BackupScreen]. The system picker hands back a content URI, which is copied into the cache and given to the holder as a path;
 * a file the holder wants shared goes out through the app's file provider.
 */
@Composable
fun BackupRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<BackupViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (BackupEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                scope.launch {
                    val copy = copyToCache(context, uri)
                    if (copy != null) {
                        onEvent(BackupEvent.FilePicked(copy.absolutePath))
                    } else {
                        Toast.makeText(context, R.string.backup_import_failed, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    MintPage { padding, animate ->
        BackupScreen(
            state,
            onEvent,
            formatTime = { text -> text.toLongOrNull()?.let { BackupLabels.date(it) }.orEmpty() },
            onPickFile = { picker.launch(arrayOf("*/*")) },
            onShareFile = { path, name ->
                val chooser = shareIntent(context, File(path), name)
                if (chooser != null) {
                    context.startActivity(chooser)
                } else {
                    Toast.makeText(context, R.string.backup_share_missing, Toast.LENGTH_LONG).show()
                }
            },
            onBack = onBack,
            contentPadding = padding,
            animate = animate,
        )
    }
}

// Copies the picked document into the cache, where the holder reads and later deletes it. A failed copy leaves nothing behind.
private suspend fun copyToCache(
    context: Context,
    uri: Uri,
): File? =
    withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, IMPORT_DIRECTORY).apply { mkdirs() }
        val target = File(directory, "${UUID.randomUUID()}.tmp")
        try {
            val input = context.contentResolver.openInputStream(uri) ?: return@withContext null
            input.use { source -> target.outputStream().use { sink -> source.copyTo(sink) } }
            target
        } catch (e: CancellationException) {
            target.delete()
            throw e
        } catch (e: IOException) {
            target.delete()
            null
        } catch (e: SecurityException) {
            target.delete()
            null
        }
    }

private fun shareIntent(
    context: Context,
    file: File,
    name: String,
): Intent? {
    val uri =
        try {
            FileProvider.getUriForFile(context, "${context.packageName}.reader.share", file, name)
        } catch (e: IllegalArgumentException) {
            return null
        }
    val send =
        Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    return Intent.createChooser(send, context.getString(R.string.backup_share_title)).apply {
        clipData = send.clipData
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
