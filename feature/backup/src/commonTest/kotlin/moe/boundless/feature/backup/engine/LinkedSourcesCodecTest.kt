package moe.boundless.feature.backup.engine

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LinkedSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The `linkedSources` array of a library record, as the Flutter file spells it. */
class LinkedSourcesCodecTest {
    private val links = listOf(LinkedSource(SeriesRef("two", "x"), "Two"), LinkedSource(SeriesRef("three", "y/z"), "Three"))

    @Test
    fun `links survive a round trip in order`() {
        assertEquals(links, LinkedSourcesCodec.decode(LinkedSourcesCodec.encode(links)))
    }

    @Test
    fun `no links are no text and no text is no links`() {
        assertNull(LinkedSourcesCodec.encode(emptyList()))
        assertEquals(emptyList(), LinkedSourcesCodec.decode(null))
    }

    @Test
    fun `the keys are the ones the Flutter app writes`() {
        assertEquals("""[{"extensionId":"two","mangaId":"x","sourceLabel":"Two"}]""", LinkedSourcesCodec.encode(links.take(1)))
    }

    @Test
    fun `a member that is not a complete link is skipped and damaged text gives none`() {
        val text =
            """[{"extensionId":"a","mangaId":"1","sourceLabel":"A"},{"extensionId":"b"},{"extensionId":"","mangaId":"2",""" +
                """"sourceLabel":"C"},7]"""

        assertEquals(listOf(LinkedSource(SeriesRef("a", "1"), "A")), LinkedSourcesCodec.decode(text))
        assertEquals(emptyList(), LinkedSourcesCodec.decode("{not json"))
        assertEquals(emptyList(), LinkedSourcesCodec.decode("""{"extensionId":"a"}"""))
    }
}
