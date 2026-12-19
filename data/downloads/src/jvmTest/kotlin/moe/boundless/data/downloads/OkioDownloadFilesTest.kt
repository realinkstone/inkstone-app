package moe.boundless.data.downloads

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.downloads.DownloadPaths
import okio.FileSystem
import okio.Path
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OkioDownloadFilesTest {
    private val fileSystem = FileSystem.SYSTEM
    private val root: Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-downloads-${Random.nextLong().toULong().toString(16)}"
    private val files = OkioDownloadFiles(root, fileSystem)

    @AfterTest
    fun cleanUp() {
        fileSystem.deleteRecursively(root, mustExist = false)
    }

    private fun chapter(
        chapterId: String = "c1",
        manga: String = "m1",
        source: String = "ext",
    ) = ChapterRef(SeriesRef(source, manga), chapterId)

    private fun write(
        path: Path,
        size: Int,
    ) {
        fileSystem.createDirectories(path.parent!!)
        fileSystem.write(path) { write(ByteArray(size) { 1 }) }
    }

    @Test
    fun `a page lives below source title and chapter`() {
        assertEquals(root / "ext" / "m1" / "c1" / "0.img", files.pageFile(chapter(), 0))
        assertEquals(root / "ext" / "m1" / "c1" / "3.img.part", files.partFile(chapter(), 3))
    }

    @Test
    fun `an unsafe id is named by its sanitized segment`() {
        val odd = chapter(chapterId = "ch 1/2")

        assertEquals(root / "ext" / "m1" / DownloadPaths.sanitizeSegment("ch 1/2"), files.chapterDir(odd))
    }

    @Test
    fun `missing pages are the ones with no whole file`() {
        files.prepare(chapter())
        write(files.pageFile(chapter(), 0), 10)
        write(files.partFile(chapter(), 1), 10)
        write(files.pageFile(chapter(), 2), 0)

        assertEquals(listOf(1, 2, 3), files.missingPages(chapter(), 4))
    }

    @Test
    fun `committing renames the part file`() {
        write(files.partFile(chapter(), 0), 8)

        files.commit(chapter(), 0)

        assertTrue(fileSystem.exists(files.pageFile(chapter(), 0)))
        assertFalse(fileSystem.exists(files.partFile(chapter(), 0)))
    }

    @Test
    fun `the size of a chapter leaves part files out`() {
        write(files.pageFile(chapter(), 0), 10)
        write(files.pageFile(chapter(), 1), 5)
        write(files.partFile(chapter(), 2), 99)

        assertEquals(15L, files.byteSize(chapter()))
        assertEquals(0L, files.byteSize(chapter("none")))
    }

    @Test
    fun `page paths come in order or not at all`() {
        write(files.pageFile(chapter(), 0), 1)
        write(files.pageFile(chapter(), 1), 1)

        assertEquals(listOf(files.pageFile(chapter(), 0), files.pageFile(chapter(), 1)), files.pagePaths(chapter(), 2))
        assertNull(files.pagePaths(chapter(), 3))
        assertNull(files.pagePaths(chapter(), 0))
    }

    @Test
    fun `deleting a chapter removes its folder and a missing folder is fine`() {
        write(files.pageFile(chapter(), 0), 1)

        files.deleteChapter(chapter())
        files.deleteChapter(chapter("never"))

        assertFalse(fileSystem.exists(files.chapterDir(chapter())))
    }

    @Test
    fun `the orphan sweep keeps the listed chapters and frees the rest`() {
        val keep = chapter("c1")
        val orphan = chapter("c2")
        val lonely = chapter("c1", manga = "m2", source = "other")
        write(files.pageFile(keep, 0), 4)
        write(files.pageFile(orphan, 0), 6)
        write(files.pageFile(orphan, 1), 7)
        write(files.pageFile(lonely, 0), 3)

        val swept = files.sweepOrphans(setOf(DownloadPaths.relativeFolder(keep)))

        assertEquals(OrphanSweep(folders = 2, bytesFreed = 16L), swept)
        assertTrue(fileSystem.exists(files.pageFile(keep, 0)))
        assertFalse(fileSystem.exists(files.chapterDir(orphan)))
        assertFalse(fileSystem.exists(root / "other"))
    }

    @Test
    fun `sweeping a folder that does not exist frees nothing`() {
        assertEquals(OrphanSweep(0, 0L), files.sweepOrphans(emptySet()))
    }

    @Test
    fun `delete all removes the pages and leaves the reader's own files`() {
        write(files.pageFile(chapter(), 0), 1)
        write(root / "holiday.jpg", 1)

        files.deleteAll()

        assertFalse(fileSystem.exists(files.chapterDir(chapter())))
        assertTrue(fileSystem.exists(root / "holiday.jpg"))
        assertNotNull(files.root)
    }

    @Test
    fun `the text of a novel chapter is saved whole and read back`() {
        val text = "Chapter one.\n\nA line with an accent: caf\u00e9, and a dash \u2014 kept."

        files.writeText(chapter(), text)

        assertEquals(text, files.readText(chapter()))
        assertEquals(root / "ext" / "m1" / "c1" / DownloadPaths.TEXT_FILE_NAME, files.chapterDir(chapter()) / DownloadPaths.TEXT_FILE_NAME)
        assertFalse(fileSystem.exists(files.chapterDir(chapter()) / (DownloadPaths.TEXT_FILE_NAME + ".part")))
    }

    @Test
    fun `a chapter with no text file or an empty one reads as none`() {
        assertNull(files.readText(chapter()))

        files.writeText(chapter(), "")

        assertNull(files.readText(chapter()))
    }

    @Test
    fun `saved text counts toward the size of its chapter and goes with it`() {
        files.writeText(chapter(), "abcde")

        assertEquals(5L, files.byteSize(chapter()))

        files.deleteChapter(chapter())

        assertNull(files.readText(chapter()))
    }
}
