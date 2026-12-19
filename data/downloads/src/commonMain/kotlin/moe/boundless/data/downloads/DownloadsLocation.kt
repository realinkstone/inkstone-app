package moe.boundless.data.downloads

import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.use

/**
 * Where saved chapters live on this device: the folder the reader chose, or [defaultPath]. The choice is one line in [pointer], a file
 * of this device only, so a backup or an account sync never carries a folder that does not exist on another phone. A chosen folder that
 * cannot be opened or written (an SD card taken out, a permission lost) falls back to the default instead of failing every download.
 * Blocking: call it at start up or on the io dispatcher.
 */
public class DownloadsLocation(
    private val pointer: Path,
    public val defaultPath: Path,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) {
    /** The folder the reader chose, whether or not it can be used now, or null when none was chosen. */
    public fun chosen(): Path? =
        try {
            if (!fileSystem.exists(pointer)) {
                null
            } else {
                fileSystem
                    .read(pointer) { readUtf8() }
                    .trim()
                    .takeIf { it.isNotEmpty() }
                    ?.toPath()
            }
        } catch (e: IOException) {
            null
        }

    // Worked out once and again whenever the choice changes, because every page written asks where to go.
    private var resolved: Path? = null

    /** The folder downloads use now. */
    public fun current(): Path = resolved ?: resolve().also { resolved = it }

    /** True while the folder in use is the chosen one and not the default it fell back to. */
    public fun usingChosen(): Boolean = chosen() != null && current() != defaultPath

    private fun resolve(): Path = chosen()?.takeIf { usable(it) } ?: defaultPath

    /** Remembers [target] as the folder, or the default again for null. Moving what is saved is [DownloadsRelocator]'s. */
    public fun choose(target: Path?) {
        if (target == null) {
            fileSystem.delete(pointer, mustExist = false)
        } else {
            pointer.parent?.let { fileSystem.createDirectories(it) }
            fileSystem.sink(pointer).buffer().use { it.writeUtf8(target.toString()) }
        }
        resolved = null
    }

    private fun usable(folder: Path): Boolean =
        try {
            fileSystem.createDirectories(folder)
            val probe = folder / ".boundless-write-test"
            fileSystem.write(probe) { writeUtf8("ok") }
            fileSystem.delete(probe, mustExist = false)
            true
        } catch (e: IOException) {
            false
        }
}
