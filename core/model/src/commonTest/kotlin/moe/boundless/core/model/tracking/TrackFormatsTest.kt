package moe.boundless.core.model.tracking

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackFormatsTest {
    @Test
    fun `every tracker's word for a format reads as one label`() {
        assertEquals("Novel", TrackFormats.label("NOVEL"))
        assertEquals("Novel", TrackFormats.label("novel"))
        assertEquals("Light Novel", TrackFormats.label("light_novel"))
        assertEquals("One-shot", TrackFormats.label("ONE_SHOT"))
        assertEquals("One-shot", TrackFormats.label("ONESHOT"))
        assertEquals("One-shot", TrackFormats.label("one_shot"))
        assertEquals("Manga", TrackFormats.label("MANGA"))
        assertEquals("Manhwa", TrackFormats.label("Manhwa"))
        assertEquals("OEL", TrackFormats.label("oel"))
        assertEquals("Novel", TrackFormats.label("小说"))
        assertEquals("Manga", TrackFormats.label("漫画"))
        assertEquals("画集", TrackFormats.label("画集"))
    }

    @Test
    fun `blank and unknown formats have no label`() {
        assertNull(TrackFormats.label(null))
        assertNull(TrackFormats.label("  "))
        assertNull(TrackFormats.label("unknown"))
    }

    @Test
    fun `a novel is told from a comic by its format`() {
        assertTrue(TrackFormats.isNovel("Novel"))
        assertTrue(TrackFormats.isNovel("Light Novel"))
        assertTrue(TrackFormats.isNovel("light_novel"))
        assertTrue(TrackFormats.isNovel("小说"))
        assertFalse(TrackFormats.isNovel("Manga"))
        assertFalse(TrackFormats.isNovel("Manhwa"))
        assertFalse(TrackFormats.isNovel(null))
    }

    private fun result(
        id: String,
        format: String?,
    ) = TrackSearchResult(TrackerId.AniList, id, "T$id", format = format)

    @Test
    fun `results of the title's own kind come first and keep their order`() {
        val found = listOf(result("1", "Manga"), result("2", "Novel"), result("3", null), result("4", "Light Novel"))
        assertEquals(listOf("2", "4", "1", "3"), TrackFormats.ordered(found, novel = true).map { it.remoteId })
        assertEquals(listOf("1", "3", "2", "4"), TrackFormats.ordered(found, novel = false).map { it.remoteId })
    }
}
