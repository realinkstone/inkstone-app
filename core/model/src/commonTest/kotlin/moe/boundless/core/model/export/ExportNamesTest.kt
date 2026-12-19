package moe.boundless.core.model.export

import moe.boundless.core.model.SourceChapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExportNamesTest {
    @Test
    fun `illegal characters become spaces and the ends are trimmed`() {
        assertEquals("a b c", ExportNames.sanitizeFileName("a:b?c"))
        assertEquals("Title", ExportNames.sanitizeFileName("  ..Title.. "))
        assertEquals("Untitled", ExportNames.sanitizeFileName("???"))
    }

    @Test
    fun `windows reserved names get an underscore with or without an extension`() {
        for (reserved in listOf("CON", "con", "Prn", "AUX", "nul", "COM1", "com9", "LPT1", "lpt9", "CON.txt", "aux.tar.gz", "NUL ")) {
            assertTrue(ExportNames.sanitizeFileName(reserved).startsWith("_"), reserved)
        }
        assertEquals("CONSOLE", ExportNames.sanitizeFileName("CONSOLE"))
        assertEquals("COM10", ExportNames.sanitizeFileName("COM10"))
        assertEquals("Title", ExportNames.sanitizeFileName("Title. . "))
    }

    @Test
    fun `a name is cut by characters and by bytes`() {
        assertEquals("a".repeat(100), ExportNames.sanitizeFileName("a".repeat(300)))
        // 50 three byte characters would be 150 bytes, which is over 75, so the cut lands at 25.
        assertEquals(25, ExportNames.sanitizeFileName("漫".repeat(300), maxLength = 50).length)
    }

    @Test
    fun `a taken name is numbered`() {
        val used = mutableSetOf<String>()
        assertEquals("Book.cbz", ExportNames.uniqueFileName("Book", "cbz", used))
        assertEquals("Book (2).cbz", ExportNames.uniqueFileName("Book", "cbz", used))
        assertEquals("BOOK (3).cbz", ExportNames.uniqueFileName("BOOK", "cbz", used))
    }

    @Test
    fun `the chapter number comes from the keyword else any number and a volume says nothing`() {
        assertEquals(12.5, ExportNames.chapterNumberFromLabel("Ch. 12.5 - Title"))
        assertEquals(7.0, ExportNames.chapterNumberFromLabel("Episode #7"))
        assertEquals(3.0, ExportNames.chapterNumberFromLabel("The 3rd gate"))
        assertNull(ExportNames.chapterNumberFromLabel("Vol. 2"))
        assertNull(ExportNames.chapterNumberFromLabel("Prologue"))
        assertEquals("12", ExportNames.formatChapterNumber(12.0))
        assertEquals("12.5", ExportNames.formatChapterNumber(12.5))
    }

    @Test
    fun `reading order uses numbers first and natural labels after`() {
        val labels = listOf("Chapter 10", "Chapter 2", "Epilogue", "Chapter 1", "Bonus")
        assertEquals(
            listOf("Chapter 1", "Chapter 2", "Chapter 10", "Bonus", "Epilogue"),
            ExportNames.sortInReadingOrder(labels, labelOf = { it }),
        )
    }

    @Test
    fun `an identifier part is percent encoded like encodeURIComponent`() {
        assertEquals("ext.id-1", ExportNames.percentEncode("ext.id-1"))
        assertEquals("a%20b%2Fc%3Ad", ExportNames.percentEncode("a b/c:d"))
        assertEquals("%E6%BC%AB", ExportNames.percentEncode("漫"))
        assertEquals("(!)~*'", ExportNames.percentEncode("(!)~*'"))
    }

    @Test
    fun `a source number wins over the label`() {
        val items = listOf("b" to 1.0, "a" to 2.0)
        assertEquals(
            listOf("b", "a"),
            ExportNames.sortInReadingOrder(items, labelOf = { it.first }, numberOf = { it.second }).map { it.first },
        )
    }

    private fun chapter(
        id: String,
        number: Double,
        volume: String? = null,
    ) = SourceChapter(id, "c$id", number, null, null, volume)

    @Test
    fun `source chapters come first chapter first however the source lists them`() {
        val newestFirst = listOf(chapter("3", 3.0), chapter("2", 2.0), chapter("1", 1.0))
        assertEquals(listOf("1", "2", "3"), ExportNames.inReadingOrder(newestFirst).map { it.id })
        // Equal numbers keep the source's order.
        val tied = listOf(chapter("a", 0.0), chapter("b", 0.0), chapter("c", 0.0))
        assertEquals(listOf("a", "b", "c"), ExportNames.inReadingOrder(tied).map { it.id })
    }

    @Test
    fun `when every chapter names a volume the volume comes first so numbers that start again still read in order`() {
        val chapters =
            listOf(
                chapter("v2c1", 1.0, "2"),
                chapter("v1c2", 2.0, "1"),
                chapter("v2c2", 2.0, "2"),
                chapter("v1c1", 1.0, "1"),
            )
        assertEquals(listOf("v1c1", "v1c2", "v2c1", "v2c2"), ExportNames.inReadingOrder(chapters).map { it.id })
        // A volume missing on any chapter leaves the numbers to decide.
        val partial = listOf(chapter("b", 2.0, "1"), chapter("a", 1.0, null))
        assertEquals(listOf("a", "b"), ExportNames.inReadingOrder(partial).map { it.id })
    }

    @Test
    fun `saved chapters with volumes in their names read volume by volume`() {
        val labels = listOf("Vol. 2 Ch. 1", "Vol. 1 Ch. 2", "Vol. 2 Ch. 2", "Vol. 1 Ch. 1")
        assertEquals(
            listOf("Vol. 1 Ch. 1", "Vol. 1 Ch. 2", "Vol. 2 Ch. 1", "Vol. 2 Ch. 2"),
            ExportNames.sortInReadingOrder(labels, labelOf = { it }),
        )
        assertEquals(2.0, ExportNames.volumeFromLabel("Volume 2, Chapter 5"))
        assertEquals(null, ExportNames.volumeFromLabel("Chapter 5"))
    }

    @Test
    fun `a language is read right to left by its first part`() {
        assertTrue(ExportNames.isRightToLeftLanguage("ar"))
        assertTrue(ExportNames.isRightToLeftLanguage("he-IL"))
        assertTrue(ExportNames.isRightToLeftLanguage("UR"))
        assertFalse(ExportNames.isRightToLeftLanguage("en-US"))
        assertFalse(ExportNames.isRightToLeftLanguage("und"))
    }
}
