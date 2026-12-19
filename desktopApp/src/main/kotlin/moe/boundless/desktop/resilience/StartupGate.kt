package moe.boundless.desktop.resilience

import moe.boundless.core.database.DatabaseNewerException
import moe.boundless.core.database.DatabaseState
import java.awt.Desktop
import java.awt.GraphicsEnvironment
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.net.URI
import javax.swing.JOptionPane
import javax.swing.SwingUtilities

/** What kind of start failure it was, which decides what the dialog tells the person to do. */
internal enum class StartupProblem { MissingRuntime, Graphics, NewerLibrary, Other }

internal data class StartupFailure(
    val problem: StartupProblem,
    val error: Throwable,
)

/**
 * The earliest point the native libraries are touched: Skiko's drawing library and JNA's dispatch library. Both need the Visual C++
 * runtime on Windows, and a PC without it fails with an `UnsatisfiedLinkError` that looks, to the person, like the app closing for
 * no reason. Catching it here turns it into a dialog that says what to install.
 */
internal object StartupGate {
    const val WINGET_COMMAND = "winget install Microsoft.VCRedist.2015+.x64"
    const val DOWNLOAD_URL = "https://aka.ms/vs/17/release/vc_redist.x64.exe"
    const val LATEST_RELEASE_URL = "https://github.com/realinkstone/inkstone-app/releases/latest"

    /**
     * The failure of a start over a library a newer Boundless wrote, or null when this version can read it. The check opens the
     * database once, after the object graph is up and before anything else reads it.
     */
    fun newerLibrary(state: DatabaseState): StartupFailure? =
        (state as? DatabaseState.Newer)?.let { StartupFailure(StartupProblem.NewerLibrary, DatabaseNewerException(it.found, it.known)) }

    /** Loads what the window and the platform calls need, and returns what stopped it, or null when all is well. */
    fun probe(load: () -> Unit = ::loadNativeLibraries): StartupFailure? =
        try {
            load()
            null
        } catch (error: Throwable) {
            StartupFailure(classify(error), error)
        }

    private fun loadNativeLibraries() {
        org.jetbrains.skiko.Library
            .load()
        // Reading a field of JNA's Native class runs its static setup, which loads the dispatch library.
        check(com.sun.jna.Native.POINTER_SIZE > 0) { "JNA reports no pointer size" }
    }

    fun classify(error: Throwable): StartupProblem {
        val chain = generateSequence(error) { it.cause?.takeIf { cause -> cause !== it } }.take(CHAIN_DEPTH).toList()
        val text = chain.joinToString(" ") { "${it.javaClass.name} ${it.message.orEmpty()}" }.lowercase()
        return when {
            chain.any { it is UnsatisfiedLinkError } || RUNTIME_WORDS.any { it in text } -> StartupProblem.MissingRuntime

            chain.any {
                it.javaClass.name == "org.jetbrains.skiko.RenderException"
            } || GRAPHICS_WORDS.any { it in text } -> StartupProblem.Graphics

            else -> StartupProblem.Other
        }
    }

    /** The words of the dialog for [failure]. */
    fun message(failure: StartupFailure): String =
        when (failure.problem) {
            StartupProblem.MissingRuntime -> {
                "Inkstone could not load one of its native parts. This usually means the Microsoft Visual C++ runtime is missing " +
                    "or damaged on this PC.\n\n" +
                    "To fix it, open a terminal and run:\n    $WINGET_COMMAND\n\n" +
                    "or download and run the installer from:\n    $DOWNLOAD_URL\n\n" +
                    "Then start Inkstone again.\n\n" +
                    "Detail: ${failure.error.javaClass.simpleName}: ${failure.error.message.orEmpty().take(MESSAGE_LIMIT)}"
            }

            StartupProblem.Graphics -> {
                "Inkstone could not draw its window with this PC's graphics driver.\n\n" +
                    "To fix it, start Inkstone from a terminal with the flag $FLAG_HELP,\n" +
                    "or update the graphics driver from the maker of the card.\n\n" +
                    "Detail: ${failure.error.javaClass.simpleName}: ${failure.error.message.orEmpty().take(MESSAGE_LIMIT)}"
            }

            StartupProblem.NewerLibrary -> {
                "This library was last opened by a newer version of Inkstone, and this version cannot read it.\n\n" +
                    "Install the latest Inkstone to open your library. Nothing in it was changed.\n\n" +
                    "Detail: ${failure.error.message.orEmpty().take(MESSAGE_LIMIT)}"
            }

            StartupProblem.Other -> {
                "Inkstone could not start.\n\n${failure.error.javaClass.simpleName}: ${failure.error.message.orEmpty().take(
                    MESSAGE_LIMIT,
                )}"
            }
        }

    /** Shows [message] in a plain dialog. With no screen to show it on, the text goes to the error stream. */
    fun show(failure: StartupFailure) {
        val text = message(failure)
        if (GraphicsEnvironment.isHeadless()) {
            System.err.println(text)
            return
        }
        runCatching {
            val missingRuntime = failure.problem == StartupProblem.MissingRuntime
            val newerLibrary = failure.problem == StartupProblem.NewerLibrary
            val options =
                when {
                    missingRuntime -> arrayOf("Open the download page", "Copy the winget command", "Close")
                    newerLibrary -> arrayOf("Get the latest version", "Close")
                    else -> arrayOf("Close")
                }
            var choice = -1
            val dialog =
                Runnable {
                    choice =
                        JOptionPane.showOptionDialog(
                            null,
                            text,
                            "Inkstone",
                            JOptionPane.DEFAULT_OPTION,
                            JOptionPane.ERROR_MESSAGE,
                            null,
                            options,
                            options.last(),
                        )
                }
            if (SwingUtilities.isEventDispatchThread()) dialog.run() else SwingUtilities.invokeAndWait(dialog)
            if (missingRuntime) {
                when (choice) {
                    0 -> runCatching { Desktop.getDesktop().browse(URI(DOWNLOAD_URL)) }
                    1 -> runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(WINGET_COMMAND), null) }
                }
            }
            if (newerLibrary && choice == 0) runCatching { Desktop.getDesktop().browse(URI(LATEST_RELEASE_URL)) }
        }.onFailure { System.err.println(text) }
    }

    private const val FLAG_HELP = RenderMode.FLAG
    private const val CHAIN_DEPTH = 8
    private const val MESSAGE_LIMIT = 300
    private val RUNTIME_WORDS = listOf("vcruntime", "msvcp", "dependent libraries", "specified module could not be found")
    private val GRAPHICS_WORDS = listOf("direct3d", "opengl", "gpu", "graphics driver")
}
