package moe.boundless.feature.downloads.export

import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ExportWorkDirsTest {
    private val base = Files.createTempDirectory("export-dirs").toFile()
    private val root = base.toOkioPath() / "work"
    private val now = 10L * 3_600_000

    private fun dirs() = ExportWorkDirs(FileSystem.SYSTEM, root, { now })

    @Test
    fun `a second export does not delete the folder of one that is running`() {
        val first = dirs().create()
        FileSystem.SYSTEM.write(first / "page.jpg") { writeUtf8("x") }

        val second = dirs().create()

        assertNotEquals(first, second)
        assertTrue(FileSystem.SYSTEM.exists(first / "page.jpg"))
    }

    @Test
    fun `a folder older than an hour is cleared and a newer one stays`() {
        FileSystem.SYSTEM.createDirectories(root / "old")
        FileSystem.SYSTEM.createDirectories(root / "fresh")
        (root / "old").toFile().setLastModified(now - 2 * 3_600_000)
        (root / "fresh").toFile().setLastModified(now - 10 * 60_000)

        dirs().create()

        assertEquals(false, FileSystem.SYSTEM.exists(root / "old"))
        assertTrue(FileSystem.SYSTEM.exists(root / "fresh"))
    }
}
