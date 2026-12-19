package moe.boundless.desktop.platform

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/** What the arguments of a launch can be: a `boundless://` link, a file Explorer opened with the app, or a switch. */
internal object LaunchArguments {
    /** Starts the app minimized, as the Run key does at sign in. */
    const val MINIMIZED = "--minimized"

    /** The kinds of file the installer associates with the app. */
    val FILE_EXTENSIONS: Set<String> = setOf("cbz", "cbr", "epub", "pdf")

    /** The arguments to hand to the single instance: the switches stay with the process that reads them. */
    fun forwardable(args: List<String>): List<String> = args.filterNot { it.startsWith("--") }

    /** The file [text] names, when it is the path of an existing file of a kind the app reads. A link or a missing file is null. */
    fun fileOf(text: String): Path? {
        val trimmed = text.trim().trim('"')
        if (trimmed.isEmpty() || "://" in trimmed) return null
        val path = runCatching { Paths.get(trimmed) }.getOrNull() ?: return null
        val extension =
            path.fileName
                ?.toString()
                ?.substringAfterLast('.', "")
                ?.lowercase()
                .orEmpty()
        return path.takeIf { extension in FILE_EXTENSIONS && Files.isRegularFile(it) }
    }
}

/**
 * The files Explorer opened with the app, oldest first, until the page that imports them takes them. A double click on a comic or a
 * book arrives here from the launch, or from the second process of a launch while the app already runs.
 */
internal class OpenedFiles {
    private val waiting = MutableStateFlow<List<Path>>(emptyList())

    /** The files not yet taken. */
    val pending: StateFlow<List<Path>> get() = waiting

    fun offer(file: Path) {
        // A Path is itself an Iterable of its parts, so it is wrapped: a bare "+ file" would append the parts, not the file.
        waiting.update { if (file in it) it else it + listOf(file) }
    }

    /** Takes every file waiting, oldest first. */
    fun drain(): List<Path> = waiting.getAndUpdate { emptyList() }
}
