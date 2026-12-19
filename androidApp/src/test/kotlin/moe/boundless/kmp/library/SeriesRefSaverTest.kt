package moe.boundless.kmp.library

import moe.boundless.core.model.SeriesRef
import moe.boundless.kmp.library.assign.SeriesRefCodec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SeriesRefSaverTest {
    @Test
    fun `titles survive a round trip in order`() {
        val refs = listOf(SeriesRef("a", "1"), SeriesRef("b", "2"), SeriesRef("a", "3"))
        assertEquals(refs, SeriesRefCodec.decode(SeriesRefCodec.encode(refs)))
    }

    @Test
    fun `an id with a colon or a comma is not confused with the split`() {
        val refs = listOf(SeriesRef("src:x", "m,1:2"))
        assertEquals(refs, SeriesRefCodec.decode(SeriesRefCodec.encode(refs)))
    }

    @Test
    fun `nothing encodes to nothing`() {
        assertTrue(SeriesRefCodec.encode(emptyList()).isEmpty())
        assertTrue(SeriesRefCodec.decode(emptyList()).isEmpty())
    }

    @Test
    fun `a dangling id without a partner is dropped`() {
        assertEquals(listOf(SeriesRef("a", "1")), SeriesRefCodec.decode(listOf("a", "1", "b")))
    }
}
