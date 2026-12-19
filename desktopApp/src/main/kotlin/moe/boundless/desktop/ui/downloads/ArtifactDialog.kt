package moe.boundless.desktop.ui.downloads

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.desktop.platform.FilePicker
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.common.LocalFilePicker
import moe.boundless.desktop.ui.common.Tr
import moe.boundless.desktop.ui.rememberScopedHolder
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.feature.downloads.export.ExportEvent
import moe.boundless.feature.downloads.export.ExportPhase
import moe.boundless.feature.downloads.export.ExportTarget
import moe.boundless.feature.downloads.export.ExportViewModel
import moe.boundless.feature.downloads.export.ExportedFile
import moe.boundless.ui.app.export.ExportSheet
import org.koin.core.parameter.parametersOf
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.random.Random

/** The words of saving a finished artifact. */
internal object ArtifactText {
    val SAVE: String get() = Tr.t("Save")
    val SAVE_FOLDER: String get() = Tr.t("Save to Folder")
    val SAVED: String get() = Tr.t("Saved.")
    val SAVE_FAILED: String get() = Tr.t("The file could not be saved.")
    val FOLDER_FAILED: String get() = Tr.t("The folder could not be opened.")
}

/**
 * The export sheet of one title: the shared Mint sheet over its own holder for as long as it is shown. Closing stops a running export
 * and deletes its files. Where the phones open the share sheet, the finished files are saved where the reader chooses.
 */
@Composable
internal fun ArtifactDialog(
    target: ExportTarget,
    onDismiss: () -> Unit,
) {
    // One holder per opening, so a second artifact of the same title starts from the choice and not from the last result.
    val nonce = remember { Random.nextLong() }
    val holder = rememberScopedHolder<ExportViewModel>(key = "export-${target.series}-$nonce", parameters = { parametersOf(target) })
    val state by holder.state.collectAsState()
    val picker = LocalFilePicker.current
    val notices = LocalNotices.current
    val scope = rememberCoroutineScope()
    val save: () -> Unit = {
        scope.launch {
            val where = ArtifactSaving.save(picker, state.files)
            when {
                where == null -> Unit
                where.failed -> notices(ArtifactText.SAVE_FAILED)
                else -> notices(ArtifactText.SAVED)
            }
        }
    }
    val close: () -> Unit = {
        holder.onEvent(ExportEvent.Release)
        onDismiss()
    }
    LaunchedEffect(state.phase) { if (state.phase == ExportPhase.Done) save() }
    MintHost { ExportSheet(state, holder::onEvent, save, close, animate = !LocalReduceMotion.current) }
}

/** Where a finished artifact was saved, or that saving failed. */
internal class SaveResult(
    val folder: Path?,
    val failed: Boolean,
)

/** Copies the finished files out of the temporary folder to a place the reader chose. */
internal object ArtifactSaving {
    /** Asks where, then copies. Null when the reader closed the dialog. One file asks for a name; several ask for a folder. */
    suspend fun save(
        picker: FilePicker,
        files: List<ExportedFile>,
    ): SaveResult? {
        if (files.isEmpty()) return null
        if (files.size == 1) {
            val file = files.single()
            val target = picker.saveFile(ArtifactText.SAVE, file.name) ?: return null
            return copy(listOf(Path.of(file.path) to target), target.parent)
        }
        val folder = picker.openFolder(ArtifactText.SAVE_FOLDER) ?: return null
        return copy(files.map { Path.of(it.path) to folder.resolve(it.name) }, folder)
    }

    private suspend fun copy(
        pairs: List<Pair<Path, Path>>,
        folder: Path?,
    ): SaveResult =
        withContext(Dispatchers.IO) {
            try {
                for ((from, to) in pairs) Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING)
                SaveResult(folder, failed = false)
            } catch (e: java.io.IOException) {
                SaveResult(null, failed = true)
            }
        }
}
