package moe.boundless.core.preferences

import okio.FileSystem
import okio.Path.Companion.toPath

/** Small files the app keeps next to its preferences. Neither call throws: a failed read is null, a failed write is skipped. */
public class AppFiles internal constructor(
    private val directory: String,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) {
    public fun read(name: String): ByteArray? =
        try {
            val path = "$directory/$name".toPath()
            if (fileSystem.exists(path)) fileSystem.read(path) { readByteArray() } else null
        } catch (_: Exception) {
            null
        }

    // Written beside it first, then moved over, so a crash mid write never leaves half a file.
    public fun write(
        name: String,
        bytes: ByteArray,
    ) {
        try {
            val path = "$directory/$name".toPath()
            val next = "$directory/$name.next".toPath()
            fileSystem.write(next) { write(bytes) }
            fileSystem.atomicMove(next, path)
        } catch (_: Exception) {
            // Kept in memory until the next write.
        }
    }
}
