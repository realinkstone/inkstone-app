package moe.boundless.core.model.library

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TitleOverridesTest {
    private val series = SeriesRef("ext", "m1")
    private val other = SeriesRef("ext", "m2")

    @Test
    fun `a title is trimmed capped and blank means none`() {
        assertNull(cleanDisplayTitle(null))
        assertNull(cleanDisplayTitle("   "))
        assertEquals("Solo", cleanDisplayTitle("  Solo  "))
        val long = "a".repeat(200)
        assertEquals(TitleOverrides.TITLE_LIMIT, cleanDisplayTitle(long)?.length)
    }

    @Test
    fun `the cap counts characters so a pair of surrogates is never cut`() {
        val face = "😀"
        val text = face.repeat(TitleOverrides.TITLE_LIMIT + 5)
        val cleaned = cleanDisplayTitle(text)
        assertEquals(TitleOverrides.TITLE_LIMIT * 2, cleaned?.length)
        assertTrue(cleaned!!.endsWith(face))
    }

    @Test
    fun `setting details stores them under the library key and reads them back`() {
        val result = TitleOverrides().setDetails(series, " My Title ", ContentRating.Mature, now = 7)

        assertEquals("My Title", result.displayTitle(series, "Original"))
        assertEquals("Original", result.displayTitle(other, "Original"))
        assertEquals(ContentRating.Mature, result.ratingOf(series))
        assertNull(result.ratingOf(other))
        assertEquals(TitleOverride("My Title", ContentRating.Mature, 7), result[series])
        assertEquals(setOf("ext:m1"), result.entries.keys)
        assertEquals(mapOf("ext:m1" to ContentRating.Mature), result.ratings)
    }

    @Test
    fun `an unknown rating is no rating and a blank title with no rating removes the override`() {
        val set = TitleOverrides().setDetails(series, "A", ContentRating.Unknown, now = 1)
        assertNull(set.ratingOf(series))

        val cleared = set.setDetails(series, "  ", null, now = 2)
        assertTrue(cleared.entries.isEmpty())
    }

    @Test
    fun `the same details give the same instance and keep the old time`() {
        val first = TitleOverrides().setDetails(series, "A", null, now = 1)
        assertSame(first, first.setDetails(series, "A", null, now = 99))
        assertSame(first, first.setDetails(other, "", null, now = 99))
        assertEquals(1, first[series]?.updatedAt)
    }

    @Test
    fun `a title can be given a rating alone`() {
        val result = TitleOverrides().setDetails(series, null, ContentRating.Restricted, now = 3)
        assertNull(result[series]?.title)
        assertEquals("Original", result.displayTitle(series, "Original"))
        assertEquals(ContentRating.Restricted, result.ratingOf(series))
    }

    @Test
    fun `search finds the keys whose display title holds the needle`() {
        val overrides =
            TitleOverrides()
                .setDetails(series, "The Great Escape", null, now = 1)
                .setDetails(other, "Other Name", ContentRating.Mature, now = 1)

        assertEquals(setOf("ext:m1"), overrides.keysMatching("great"))
        assertEquals(setOf("ext:m1", "ext:m2"), overrides.keysMatching("e"))
        assertEquals(emptySet(), overrides.keysMatching(""))
        assertEquals(emptySet(), overrides.keysMatching("zzz"))
    }

    @Test
    fun `a merge takes what is newer and keeps what is as new or newer here`() {
        val local =
            TitleOverrides()
                .setDetails(series, "Local", null, now = 10)
                .setDetails(other, "Other", null, now = 5)
        val incoming =
            TitleOverrides(
                mapOf(
                    "ext:m1" to TitleOverride("Older", null, 9),
                    "ext:m2" to TitleOverride("Newer", ContentRating.Mature, 6),
                    "ext:m3" to TitleOverride("Third", null, 1),
                ),
            )

        val merged = local.merge(incoming)

        assertEquals("Local", merged.displayTitle(series, "-"))
        assertEquals("Newer", merged.displayTitle(other, "-"))
        assertEquals(ContentRating.Mature, merged.ratingOf(other))
        assertEquals("Third", merged.displayTitle(SeriesRef("ext", "m3"), "-"))
    }

    @Test
    fun `a merge with nothing newer returns the same instance`() {
        val local = TitleOverrides().setDetails(series, "Local", null, now = 10)

        assertSame(local, local.merge(TitleOverrides(mapOf("ext:m1" to TitleOverride("Old", null, 10)))))
        assertSame(local, local.merge(TitleOverrides()))
    }

    @Test
    fun `the rating choices offer Unrestricted only once it is unlocked or already chosen`() {
        assertEquals(listOf(ContentRating.Mature), TitleOverrides.ratingChoices(false, null))
        assertEquals(
            listOf(ContentRating.Mature, ContentRating.Restricted),
            TitleOverrides.ratingChoices(true, null),
        )
        assertEquals(
            listOf(ContentRating.Mature, ContentRating.Restricted),
            TitleOverrides.ratingChoices(false, ContentRating.Restricted),
        )
    }
}
