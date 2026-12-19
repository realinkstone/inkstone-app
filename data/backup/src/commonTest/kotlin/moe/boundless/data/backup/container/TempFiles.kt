package moe.boundless.data.backup.container

import okio.FileSystem
import okio.Path
import kotlin.random.Random

/** A scratch directory on the real file system, removed when [use] ends. */
internal class TempFiles private constructor(
    val dir: Path,
) {
    fun file(name: String): Path = dir / name

    fun write(
        name: String,
        bytes: ByteArray,
    ): Path = file(name).also { path -> FileSystem.SYSTEM.write(path) { write(bytes) } }

    fun read(path: Path): ByteArray = FileSystem.SYSTEM.read(path) { readByteArray() }

    fun exists(path: Path): Boolean = FileSystem.SYSTEM.exists(path)

    companion object {
        fun use(block: (TempFiles) -> Unit) {
            val dir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-container-${Random.nextLong().toULong().toString(16)}"
            FileSystem.SYSTEM.createDirectories(dir)
            try {
                block(TempFiles(dir))
            } finally {
                FileSystem.SYSTEM.deleteRecursively(dir)
            }
        }
    }
}
