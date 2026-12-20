package moe.boundless.feature.series.chapters

import moe.boundless.core.model.SourceChapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Seasons on the episode list of a video title. */
class ChapterSeasonsTest {
    private fun ep(
        id: String,
        number: Double,
        season: Int? = null,
        name: String = "Episode ${number.toInt()}",
    ) = SourceChapter(
        id = id,
        name = name,
        number = number,
        timeEpochMillis = null,
        scanlator = null,
        volume = null,
        season = season,
    )

    // Two seasons of three, listed newest first the way many sites send them, and one special.
    private val show =
        listOf(
            ep("s2e3", 3.0, 2),
            ep("s2e2", 2.0, 2),
            ep("s2e1", 1.0, 2),
            ep("s1e3", 3.0, 1),
            ep("s1e2", 2.0, 1),
            ep("s1e1", 1.0, 1),
            ep("sp1", 1.0, 0, name = "Special"),
        )

    private fun built(
        chapters: List<SourceChapter> = show,
        video: Boolean = true,
        read: Set<String> = emptySet(),
        newestFirst: Boolean = false,
        merge: Boolean = false,
    ) = buildChapters(
        ChapterListInput(
            chapters = chapters,
            isNovel = false,
            readIds = read,
            inProgress = emptyMap(),
            anchor = null,
            hideRead = false,
            mergeDuplicates = merge,
            newestFirst = newestFirst,
            query = "",
            scanlator = null,
            isVideo = video,
        ),
    )

    @Test
    fun `a video title with seasons gets a tab for each, in watching order`() {
        val tabs = built(read = setOf("s1e1", "s1e2", "s1e3")).seasons

        assertEquals(listOf("Season 1", "Season 2", "Specials"), tabs.map { it.label })
        assertEquals(listOf(3, 3, 1), tabs.map { it.count })
        assertEquals(listOf(3, 0, 0), tabs.map { it.watched })
    }

    @Test
    fun `episodes run season by season and by number inside each`() {
        val rows = built().rows

        assertEquals(listOf("s1e1", "s1e2", "s1e3", "s2e1", "s2e2", "s2e3", "sp1"), rows.map { it.id })
        assertEquals(listOf("s1", "s1", "s1", "s2", "s2", "s2", "specials"), rows.map { it.season })
    }

    @Test
    fun `newest first turns each season around`() {
        val rows = built(newestFirst = true).rows.filter { it.season == "s1" }

        assertEquals(listOf("s1e3", "s1e2", "s1e1"), rows.map { it.id })
    }

    @Test
    fun `merging duplicates never folds episode 1 of two seasons together`() {
        val built = built(merge = true)

        assertEquals(7, built.rows.size)
        assertTrue(!built.hasDuplicates)
    }

    @Test
    fun `seasons written only in the names are found too`() {
        val named =
            listOf(
                ep("a", 1.0, name = "S01E01"),
                ep("b", 2.0, name = "S01E02"),
                ep("c", 1.0, name = "S02E01"),
                ep("d", 2.0, name = "S02E02"),
            )

        assertEquals(listOf("Season 1", "Season 2"), built(named).seasons.map { it.label })
    }

    @Test
    fun `a comic, and a show with one season, stay one list`() {
        assertTrue(built(video = false).seasons.isEmpty())
        assertTrue(built(video = false).rows.all { it.season == null })
        val one = listOf(ep("a", 1.0, 1), ep("b", 2.0, 1))
        assertTrue(built(one).seasons.isEmpty())
    }
}
