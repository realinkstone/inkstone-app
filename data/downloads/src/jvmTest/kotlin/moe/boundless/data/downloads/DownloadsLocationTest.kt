package moe.boundless.data.downloads

import moe.boundless.core.common.Outcome
import okio.FileSystem
import okio.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DownloadsLocationTest {
    private val fileSystem = FileSystem.SYSTEM
    private val root: Path =
        FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-location-${kotlin.random.Random.nextLong().toULong().toString(16)}"

    @AfterTest
    fun clean() {
        fileSystem.deleteRecursively(root, mustExist = false)
    }

    private fun location(): DownloadsLocation = DownloadsLocation(root / "pointer.txt", root / "default", fileSystem)

    @Test
    fun `with no choice the default folder is used`() {
        val location = location()

        assertNull(location.chosen())
        assertEquals(root / "default", location.current())
        assertFalse(location.usingChosen())
    }

    @Test
    fun `a chosen folder is used and choosing nothing returns to the default`() {
        val location = location()

        location.choose(root / "sd" / "books")

        assertEquals(root / "sd" / "books", location.current())
        assertTrue(location.usingChosen())
        location.choose(null)
        assertEquals(root / "default", location.current())
    }

    @Test
    fun `a chosen folder that cannot be written falls back to the default`() {
        val blocker = root / "blocker"
        fileSystem.createDirectories(root)
        fileSystem.write(blocker) { writeUtf8("a file, not a folder") }
        val location = location()

        location.choose(blocker / "inside")

        assertEquals(root / "default", location.current())
        assertFalse(location.usingChosen())
        assertEquals(blocker / "inside", location.chosen())
    }

    @Test
    fun `the relocator moves every file and removes the old folder`() {
        val from = root / "old"
        val to = root / "new"
        fileSystem.createDirectories(from / "source" / "title" / "c1")
        fileSystem.createDirectories(from / "source" / "title" / "c2")
        fileSystem.write(from / "source" / "title" / "c1" / "0.img") { writeUtf8("page zero") }
        fileSystem.write(from / "source" / "title" / "c2" / "1.img") { writeUtf8("page one") }
        // The folder may be one the reader chose, with their own files in it: those stay where they are.
        fileSystem.write(from / "holiday.jpg") { writeUtf8("mine") }

        val moved = DownloadsRelocator(fileSystem).move(from, to)

        assertEquals(17L, assertIs<Outcome.Success<Long>>(moved).value)
        assertEquals("page zero", fileSystem.read(to / "source" / "title" / "c1" / "0.img") { readUtf8() })
        assertEquals("page one", fileSystem.read(to / "source" / "title" / "c2" / "1.img") { readUtf8() })
        assertFalse(fileSystem.exists(from / "source"))
        assertEquals("mine", fileSystem.read(from / "holiday.jpg") { readUtf8() })
        assertFalse(fileSystem.exists(to / "holiday.jpg"))
    }

    @Test
    fun `moving into a folder inside the old one is refused and nothing moves`() {
        val from = root / "old"
        fileSystem.createDirectories(from)
        fileSystem.write(from / "a.img") { writeUtf8("a") }

        val moved = DownloadsRelocator(fileSystem).move(from, from / "inner")

        assertIs<Outcome.Failure>(moved)
        assertTrue(fileSystem.exists(from / "a.img"))
    }
}
