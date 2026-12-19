package moe.boundless.desktop.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.awt.KeyboardFocusManager
import java.io.File
import java.nio.file.Path
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.UIManager

/**
 * The file dialogs of the system, which the data pages ask for: files to import, a backup to open, a folder to watch or to save into,
 * and a place to save one file. A test puts a fake in its place. Every function answers null or an empty list when the reader
 * cancels, and none throws.
 */
internal interface FilePicker {
    /** One or more existing files. [extensions] are the ones the dialog offers first, without the dot. */
    suspend fun openFiles(
        title: String,
        extensions: List<String> = emptyList(),
    ): List<Path>

    /** One existing file. */
    suspend fun openFile(title: String): Path? = openFiles(title).firstOrNull()

    /** One existing folder. */
    suspend fun openFolder(title: String): Path?

    /** A place to write one file called [suggestedName]. The file does not exist yet, or the reader agreed to replace it. */
    suspend fun saveFile(
        title: String,
        suggestedName: String,
    ): Path?
}

/** The dialogs of the host through AWT: the native file dialog of Windows, and its folder chooser for a folder. */
internal object AwtFilePicker : FilePicker {
    override suspend fun openFiles(
        title: String,
        extensions: List<String>,
    ): List<Path> =
        onDialogThread {
            val dialog = FileDialog(owner(), title, FileDialog.LOAD)
            dialog.isMultipleMode = true
            // Windows takes a pattern in the name field as the filter of the list, which is the only filter its native dialog offers.
            if (extensions.isNotEmpty() && HostOs.current == HostOs.Windows) dialog.file = extensions.joinToString(";") { "*.$it" }
            dialog.isVisible = true
            val files = dialog.files.orEmpty().map { it.toPath() }
            dialog.dispose()
            files
        } ?: emptyList()

    override suspend fun openFolder(title: String): Path? =
        onDialogThread {
            runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
            val chooser = JFileChooser()
            chooser.dialogTitle = title
            chooser.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            chooser.isAcceptAllFileFilterUsed = false
            if (chooser.showOpenDialog(owner()) == JFileChooser.APPROVE_OPTION) chooser.selectedFile?.toPath() else null
        }

    override suspend fun saveFile(
        title: String,
        suggestedName: String,
    ): Path? =
        onDialogThread {
            val dialog = FileDialog(owner(), title, FileDialog.SAVE)
            dialog.file = suggestedName
            dialog.isVisible = true
            val name = dialog.file
            val directory = dialog.directory
            dialog.dispose()
            if (name == null || directory == null) null else File(directory, name).toPath()
        }

    // The window in front is the owner, so the dialog stays over it and blocks it, as a modal dialog does.
    private fun owner(): Frame? = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow as? Frame

    // A dialog is modal: the caller waits on a thread of its own while the dialog runs its event loop. A host with no display answers null.
    private suspend fun <T> onDialogThread(block: () -> T): T? =
        withContext(Dispatchers.IO) {
            if (java.awt.GraphicsEnvironment.isHeadless()) return@withContext null
            var result: T? = null
            var failure: Throwable? = null
            SwingUtilities.invokeAndWait {
                try {
                    result = block()
                } catch (
                    @Suppress("TooGenericExceptionCaught") thrown: Exception,
                ) {
                    failure = thrown
                }
            }
            if (failure != null) null else result
        }
}
