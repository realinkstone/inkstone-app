package moe.boundless.data.downloads

import moe.boundless.core.common.Outcome
import okio.FileSystem
import okio.ForwardingFileSystem
import okio.IOException
import okio.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Moving the downloads folder: whole pages move, a page still being written does not, and a failure leaves the old folder whole. */
class DownloadsRelocatorTest {
    private val fileSystem = FileSystem.SYSTEM
    private val root: Path =
        FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-relocate-${kotlin.random.Random.nextLong().toULong().toString(16)}"
    private val from = root / "old"
    private val to = root / "new"
    private val chapter = "ext/m1/c1"

    @AfterTest
    fun clean() {
        fileSystem.deleteRecursively(root, mustExist = false)
    }

    private fun page(name: String) {
        val file = from / chapter / name
        fileSystem.createDirectories(file.parent!!)
        fileSystem.write(file) { writeUtf8(name) }
    }

    // The names of the files under [folder]; the folders on the way have no dot in their names.
    private fun names(folder: Path): Set<String> {
        if (!fileSystem.exists(folder)) return emptySet()
        return fileSystem.listRecursively(folder).mapTo(HashSet()) { it.name }.filterTo(HashSet()) { '.' in it }
    }

    @Test
    fun `a page still being written and a half done copy stay out of the move`() {
        page("0.img")
        page("1.img.part")
        page("2.img.moving")

        val moved = DownloadsRelocator(fileSystem).move(from, to)

        assertIs<Outcome.Success<Long>>(moved)
        assertEquals(setOf("0.img"), names(to))
        // The page being written and the half done copy are the app's own and go with the old folder's pages.
        assertEquals(emptySet(), names(from))
    }

    @Test
    fun `a move that fails midway takes back its half done copy and leaves the old folder`() {
        page("0.img")
        page("1.img")
        var moves = 0
        val failing =
            object : ForwardingFileSystem(fileSystem) {
                override fun atomicMove(
                    source: Path,
                    target: Path,
                ) {
                    if (++moves == 2) throw IOException("No space left on device")
                    super.atomicMove(source, target)
                }
            }

        val moved = DownloadsRelocator(failing).move(from, to)

        assertIs<Outcome.Failure>(moved)
        assertTrue(names(to).isEmpty(), names(to).toString())
        assertEquals(setOf("0.img", "1.img"), names(from))
    }
}
