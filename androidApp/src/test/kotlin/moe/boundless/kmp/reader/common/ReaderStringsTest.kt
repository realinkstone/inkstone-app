package moe.boundless.kmp.reader.common

import moe.boundless.core.model.reader.CacheAhead
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.NetworkGate
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.core.model.reader.PullSensitivity
import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.core.model.reader.RotationLock
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReaderStringsTest {
    private fun <E> distinctIds(
        entries: List<E>,
        id: (E) -> Int,
    ) {
        val ids = entries.map(id)
        assertEquals(entries.size, ids.toSet().size, "two entries share a string: $entries")
    }

    @Test
    fun `every entry of every mapped enum has its own string`() {
        distinctIds(ComicReadingMode.entries, ReaderStrings::of)
        distinctIds(NovelReadingMode.entries, ReaderStrings::of)
        distinctIds(RotationLock.entries, ReaderStrings::of)
        distinctIds(ChapterNavigationMode.entries, ReaderStrings::of)
        distinctIds(PullSensitivity.entries, ReaderStrings::of)
        distinctIds(NetworkGate.entries, ReaderStrings::of)
        distinctIds(CacheAhead.entries, ReaderStrings::of)
        distinctIds(ReaderFloatingButton.entries, ReaderStrings::of)
    }

    @Test
    fun `the strings file uses the reader prefix and has no dash punctuation`() {
        val xml = File("src/main/res/values/strings_reader.xml").readText()
        val names = Regex("""<string name="([^"]+)"""").findAll(xml).map { it.groupValues[1] }.toList()

        assertTrue(names.isNotEmpty())
        assertTrue(names.all { it.startsWith("reader_") }, "a name without the prefix: $names")
        assertEquals(names.size, names.toSet().size, "a repeated name")
        assertTrue(Char(EN_DASH) !in xml && Char(EM_DASH) !in xml && "--" !in xml.substringAfter("<resources>"))
    }

    private companion object {
        const val EN_DASH = 0x2013
        const val EM_DASH = 0x2014
    }
}
