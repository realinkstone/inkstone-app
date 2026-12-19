package moe.boundless.core.preferences

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.library.TitleOverride
import moe.boundless.core.model.library.TitleOverrides
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TitleOverrideJsonTest {
    @Test
    fun `the Flutter document reads and writes back byte for byte`() {
        val text =
            """{"titles":{"ext:m1":{"title":"Mine","rating":"mature","updatedAt":5},""" +
                """"ext:m2":{"rating":"restricted","updatedAt":6}}}"""

        val overrides = TitleOverrideJson.decode(text)

        assertEquals(TitleOverride("Mine", ContentRating.Mature, 5), overrides.entries["ext:m1"])
        assertEquals(TitleOverride(null, ContentRating.Restricted, 6), overrides.entries["ext:m2"])
        assertEquals(text, TitleOverrideJson.encodeText(overrides))
    }

    @Test
    fun `reading is lenient about what is wrong`() {
        val text =
            """{"titles":{"a:b":{"title":"  Trim  ","rating":"safe","updatedAt":"x"},
            |"c:d":{"title":"","rating":"unknown"},"e:f":"nope","g:h":{"rating":"mature"}}}
            """.trimMargin()

        val overrides = TitleOverrideJson.decode(text)

        assertEquals(setOf("a:b", "g:h"), overrides.entries.keys)
        assertEquals(TitleOverride("Trim", null, 0), overrides.entries["a:b"])
        assertEquals(TitleOverride(null, ContentRating.Mature, 0), overrides.entries["g:h"])
    }

    @Test
    fun `a missing or damaged document reads as empty`() {
        assertTrue(TitleOverrideJson.decode(null).entries.isEmpty())
        assertTrue(TitleOverrideJson.decode("").entries.isEmpty())
        assertTrue(TitleOverrideJson.decode("[1,2]").entries.isEmpty())
        assertTrue(TitleOverrideJson.decode("{").entries.isEmpty())
        assertTrue(TitleOverrideJson.decode("""{"titles":[1]}""").entries.isEmpty())
    }

    @Test
    fun `a long title is cut when it is read`() {
        val long = "x".repeat(300)

        val overrides = TitleOverrideJson.decode("""{"titles":{"a:b":{"title":"$long","updatedAt":1}}}""")

        assertEquals(
            TitleOverrides.TITLE_LIMIT,
            overrides.entries
                .getValue("a:b")
                .title
                ?.length,
        )
    }
}
