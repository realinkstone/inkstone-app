package moe.boundless.data.local

import moe.boundless.data.local.format.ArchiveTooLargeException
import okio.FileSystem
import okio.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Unpacking an archive: a real one comes out whole, and one that unpacks to far more than its own size is stopped. */
class ZipArchiveTest {
    private val fileSystem = FileSystem.SYSTEM
    private val root: Path =
        FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-zip-${kotlin.random.Random.nextLong().toULong().toString(16)}"

    @AfterTest
    fun clean() {
        fileSystem.deleteRecursively(root, mustExist = false)
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): Path {
        fileSystem.createDirectories(root)
        val file = root / "pages.cbz"
        ZipOutputStream(file.toFile().outputStream()).use { out ->
            for ((name, bytes) in entries) {
                out.putNextEntry(ZipEntry(name))
                out.write(bytes)
                out.closeEntry()
            }
        }
        return file
    }

    @Test
    fun `an archive of pictures unpacks whole`() {
        val pages = zip("001.jpg" to ByteArray(3_000) { it.toByte() }, "002.jpg" to ByteArray(2_000) { (it * 7).toByte() })

        val written = ZipArchive(fileSystem, pages).extractTo(root / "out")

        assertEquals(5_000L, written)
        assertEquals(3_000L, fileSystem.metadata(root / "out" / "001.jpg").size)
    }

    @Test
    fun `an archive that unpacks to many times its size is stopped before it fills the device`() {
        val bomb = zip("001.jpg" to ByteArray(4_000_000))

        assertFailsWith<ArchiveTooLargeException> { ZipArchive(fileSystem, bomb, minUnpackBytes = 1_024).extractTo(root / "out") }
    }
}
