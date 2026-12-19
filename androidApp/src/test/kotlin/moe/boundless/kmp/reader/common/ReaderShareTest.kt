package moe.boundless.kmp.reader.common

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReaderShareTest {
    @Test
    fun `the cards live under reader_share in the cache directory`() {
        assertEquals("reader_share", ReaderShare.DIRECTORY)
        assertEquals("reader_share_paths", ReaderShare.PATHS_RESOURCE)
        assertEquals("image/png", ReaderShare.MIME_TYPE)
    }

    @Test
    fun `the authority is the application id then reader dot share`() {
        assertEquals("moe.boundless.kmp.reader.share", ReaderShare.authority("moe.boundless.kmp"))
        assertEquals("moe.boundless.kmp.debug.reader.share", ReaderShare.authority("moe.boundless.kmp.debug"))
    }

    @Test
    fun `a card is named for the moment it was made`() {
        assertEquals("card_1760000000000.png", ReaderShare.cardFileName(1_760_000_000_000L))
    }

    @Test
    fun `later cards sort after earlier ones of the same width`() {
        val names = listOf(1_760_000_000_500L, 1_760_000_000_100L).map(ReaderShare::cardFileName)

        assertEquals(names.reversed(), names.sorted())
    }

    @Test
    fun `a name this object made is a card and nothing else is`() {
        assertTrue(ReaderShare.isCard(ReaderShare.cardFileName(42)))
        assertFalse(ReaderShare.isCard("card_.png"))
        assertFalse(ReaderShare.isCard("card_12a.png"))
        assertFalse(ReaderShare.isCard("card_12.jpg"))
        assertFalse(ReaderShare.isCard("notes.png"))
        assertFalse(ReaderShare.isCard(".nomedia"))
    }
}
