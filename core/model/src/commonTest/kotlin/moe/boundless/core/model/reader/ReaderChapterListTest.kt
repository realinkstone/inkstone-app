package moe.boundless.core.model.reader

import moe.boundless.core.model.SourceChapter
import kotlin.test.Test
import kotlin.test.assertEquals

/** The cases of `reader_chapter_list_test`. */
class ReaderChapterListTest {
    private fun chapter(
        id: String,
        number: Double,
        scanlator: String? = null,
    ) = SourceChapter(id = id, name = "Chapter $number", number = number, timeEpochMillis = null, scanlator = scanlator, volume = null)

    private val newestFirst = listOf(chapter("c3", 3.0), chapter("c2", 2.0), chapter("c1", 1.0))

    @Test
    fun `it sorts into ascending reading order whatever the source order`() {
        val list = ReaderChapterList.of(newestFirst, requestedChapterId = "c1")

        assertEquals(listOf("c1", "c2", "c3"), list.chapters.map { it.id })
        assertEquals(0, list.startIndex)
    }

    @Test
    fun `the raw index translates back to the source order`() {
        val list = ReaderChapterList.of(newestFirst, requestedChapterId = "c1")

        assertEquals(2, list.rawIndexOf("c1"))
        assertEquals(0, list.rawIndexOf("c3"))
        assertEquals(-1, list.rawIndexOf("nope"))
    }

    @Test
    fun `skip read drops a read chapter but keeps the one just opened`() {
        val chapters = listOf(chapter("c1", 1.0), chapter("c2", 2.0), chapter("c3", 3.0))
        val list =
            ReaderChapterList.of(chapters, "c2", ReaderChapterOptions(skipChaptersMarkedRead = true), isRead = { it == "c2" })

        assertEquals(listOf("c1", "c2", "c3"), list.chapters.map { it.id })
        assertEquals(1, list.startIndex)
    }

    @Test
    fun `skip read drops a read chapter that was not requested`() {
        val chapters = listOf(chapter("c1", 1.0), chapter("c2", 2.0), chapter("c3", 3.0))
        val list =
            ReaderChapterList.of(chapters, "c2", ReaderChapterOptions(skipChaptersMarkedRead = true), isRead = { it == "c1" })

        assertEquals(listOf("c2", "c3"), list.chapters.map { it.id })
        assertEquals(0, list.startIndex)
    }

    @Test
    fun `skip duplicates keeps the last occurring release of a number`() {
        val chapters = listOf(chapter("old5", 5.0), chapter("new5", 5.0), chapter("c6", 6.0))
        val list = ReaderChapterList.of(chapters, "c6", ReaderChapterOptions(skipDuplicatedChapters = true))

        assertEquals(listOf("new5", "c6"), list.chapters.map { it.id })
    }

    @Test
    fun `skip sub chapters groups a point one release under its whole number`() {
        val chapters = listOf(chapter("c5", 5.0), chapter("c5.1", 5.1), chapter("c5.2", 5.2), chapter("c6", 6.0))
        val list = ReaderChapterList.of(chapters, "c6", ReaderChapterOptions(skipSubChapters = true))

        assertEquals(listOf("c5", "c6"), list.chapters.map { it.id })
    }

    @Test
    fun `a group with no whole number falls back to its last sub chapter`() {
        val chapters = listOf(chapter("c7.1", 7.1), chapter("c7.2", 7.2), chapter("c8", 8.0))
        val list = ReaderChapterList.of(chapters, "c8", ReaderChapterOptions(skipSubChapters = true))

        assertEquals(listOf("c7.2", "c8"), list.chapters.map { it.id })
    }

    @Test
    fun `skip filtered drops a chapter whose group the content settings hide`() {
        val chapters = listOf(chapter("a", 1.0, "Bad Group"), chapter("b", 2.0, "Good Group"), chapter("c", 3.0))
        val list =
            ReaderChapterList.of(chapters, "c", ReaderChapterOptions(skipFilteredChapters = true), hidesScanlator = { it == "Bad Group" })

        assertEquals(listOf("b", "c"), list.chapters.map { it.id })
    }

    @Test
    fun `a requested chapter that is missing starts at the first`() {
        val list = ReaderChapterList.of(newestFirst, requestedChapterId = "gone")

        assertEquals(0, list.startIndex)
    }

    @Test
    fun `chapter numbers read the way a label writes them`() {
        assertEquals("12", ChapterNumbers.format(12.0))
        assertEquals("12.5", ChapterNumbers.format(12.5))
        assertEquals("12.25", ChapterNumbers.format(12.254))
        assertEquals(null, ChapterNumbers.normalize(-1.0))
        assertEquals(null, ChapterNumbers.normalize(100000.0))
        assertEquals(1.23, ChapterNumbers.normalize(1.2345))
    }
}
