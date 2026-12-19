package moe.boundless.feature.series.metadata

import moe.boundless.data.metadata.MetaBucket
import moe.boundless.data.metadata.MetaLink
import moe.boundless.data.metadata.MetaPerson
import moe.boundless.data.metadata.MetaScore
import moe.boundless.data.metadata.MetaTag
import moe.boundless.data.metadata.SeriesMetadata
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun record(
    scores: List<MetaScore> = emptyList(),
    tags: List<MetaTag> = emptyList(),
) = SeriesMetadata(
    id = 1,
    title = "Solo Leveling",
    nativeTitle = "나 혼자만 레벨업",
    alternateTitles = listOf("Only I Level Up", "solo leveling", "Na Honjaman Level Up"),
    type = "Manhwa",
    status = "Completed",
    originalLanguage = "KO",
    contentRating = "safe",
    synopsis = null,
    startDate = "2018-03-04",
    endDate = "2021-12-25",
    totalChapters = 200,
    totalVolumes = 14,
    licensedInEnglish = true,
    publishers = listOf("Kakao", "D&C"),
    tags = tags,
    scores = scores,
    popularityRank = 12,
    authors = listOf("Chugong"),
    artists = listOf("DUBU"),
    links = listOf(MetaLink("Webtoon", "https://w", "read")),
    url = "https://mangabaka.org/3397",
    rankings = listOf("#3 Highest Rated All Time"),
    staff = listOf(MetaPerson("Gi Sung", "Story")),
    sources = listOf("MangaBaka", "AniList"),
)

class InfoSectionsTest {
    @Test
    fun `scores become cells with the site the number its scale and the ratings written in full`() {
        val tiles =
            buildInfoSections(
                record(
                    scores =
                        listOf(
                            MetaScore("MangaBaka", 87.0, 100, "87", 12_400),
                            MetaScore("MangaUpdates", 6.43, 10, "6.43", 1),
                            MetaScore("Kitsu", 4.1, 5, "4.1"),
                            MetaScore("Odd", 3.0, 0, "3"),
                        ),
                ),
                false,
            ).scores

        assertEquals(listOf("/ 100", "/ 10", "/ 5", null), tiles.map { it.outOf })
        assertEquals(listOf("12,400 ratings", "1 rating", null, null), tiles.map { it.votes })
    }

    @Test
    fun `a cell links to its site when the record knows the page`() {
        val tiles =
            buildInfoSections(
                record(
                    scores =
                        listOf(
                            MetaScore("MangaBaka", 80.0, 100, "80"),
                            MetaScore("AniList", 70.0, 100, "70"),
                            MetaScore("Kitsu", 7.0, 10, "7"),
                        ),
                ).copy(
                    links = listOf(MetaLink("AniList", "https://anilist.co/manga/1", "info"), MetaLink("Webtoon", "https://w", "read")),
                ),
                false,
            ).scores

        assertEquals(listOf("https://mangabaka.org/3397", "https://anilist.co/manga/1", null), tiles.map { it.url })
    }

    @Test
    fun `cells balance across the width and stack when only one fits`() {
        assertEquals(1, ScoreGridRules.columns(1, 500f, 150f))
        assertEquals(2, ScoreGridRules.columns(2, 400f, 150f))
        assertEquals(4, ScoreGridRules.columns(4, 700f, 150f))
        // Four cells with three fitting go two and two, not three and one.
        assertEquals(2, ScoreGridRules.columns(4, 480f, 150f))
        assertEquals(2, ScoreGridRules.columns(3, 330f, 150f))
        assertEquals(1, ScoreGridRules.columns(3, 200f, 150f))
        assertEquals(1, ScoreGridRules.columns(0, 300f, 150f))
    }

    @Test
    fun `digits are grouped by thousands`() {
        assertEquals("0", groupDigits(0))
        assertEquals("999", groupDigits(999))
        assertEquals("1,000", groupDigits(1_000))
        assertEquals("12,345,678", groupDigits(12_345_678))
    }

    @Test
    fun `details read in the Flutter order and carry only what the databases said`() {
        val rows = buildInfoSections(record(), false).details

        assertEquals(
            listOf(
                "Type",
                "Language",
                "Status",
                "Published",
                "Chapters",
                "Volumes",
                "Story",
                "Art",
                "English",
                "Content rating",
                "Publishers",
            ),
            rows.map { it.label },
        )
        assertEquals("Mar 2018 to Dec 2021", rows.first { it.label == "Published" }.value)
        assertEquals("Chugong, Gi Sung", rows.first { it.label == "Story" }.value)
        assertEquals("Licensed", rows.first { it.label == "English" }.value)
        assertEquals("Safe", rows.first { it.label == "Content rating" }.value)
        assertTrue(
            buildInfoSections(record().copy(type = null, startDate = "2018", endDate = null), false).details.any { it.value == "2018" },
        )
    }

    @Test
    fun `alternate titles leave out the shown one and repeats`() {
        assertEquals(
            listOf("나 혼자만 레벨업", "Only I Level Up", "Na Honjaman Level Up"),
            buildInfoSections(record(), false).altTitles,
        )
    }

    @Test
    fun `genres lead the tags and a spoiler tag waits for the switch`() {
        val tags = listOf(MetaTag("Longstrip", false, false), MetaTag("Action", true, false), MetaTag("Hidden death", false, true))

        val hidden = buildInfoSections(record(tags = tags), false)
        assertEquals(listOf("Action", "Longstrip"), hidden.tags.map { it.name })
        assertTrue(hidden.hasSpoilerTags)

        val shown = buildInfoSections(record(tags = tags), true)
        assertEquals(listOf("Action", "Longstrip", "Hidden death"), shown.tags.map { it.name })
        assertFalse(buildInfoSections(record(tags = tags.take(2)), false).hasSpoilerTags)
    }

    @Test
    fun `ranks credits and links come through`() {
        val sections = buildInfoSections(record(), false)

        assertEquals(listOf("#3 Highest Rated All Time", "Popularity rank #12"), sections.ranks)
        assertEquals("MangaBaka and AniList", sections.credits)
        assertEquals("https://mangabaka.org/3397", sections.pageUrl)
        assertEquals(1, sections.links.size)
    }

    @Test
    fun `the breakdown has the histogram against its tallest bar the shares of the lists and the counts that care`() {
        val breakdown =
            buildInfoSections(
                record().copy(
                    scoreDistribution = listOf(MetaBucket("10", 5), MetaBucket("90", 20)),
                    listDistribution = listOf(MetaBucket("Reading", 30), MetaBucket("Planning", 10)),
                    favourites = 1_500,
                    readers = 90_000,
                ),
                false,
            ).breakdown!!

        // Every step of the scale is a bar, the ones nobody gave empty.
        assertEquals((1..10).map { (it * 10).toString() }, breakdown.bars.map { it.label })
        assertEquals(listOf(0.25f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f), breakdown.bars.map { it.fraction })
        assertEquals(listOf(0.75f, 0.25f), breakdown.lists.map { it.share })
        assertEquals(listOf("1.5k", "90k"), breakdown.facts.map { it.value })
        assertEquals("AniList", breakdown.source)
    }

    @Test
    fun `scores out of ten are filled one to ten and anything else is left as the database gave it`() {
        fun bars(vararg labels: String) =
            buildInfoSections(record().copy(scoreDistribution = labels.map { MetaBucket(it, 3) }), false).breakdown!!.bars.map { it.label }

        assertEquals((1..10).map(Int::toString), bars("3", "7"))
        assertEquals(listOf("25", "50"), bars("25", "50"))
        assertEquals(listOf("A", "B"), bars("A", "B"))
    }

    @Test
    fun `the breakdown names no source when only the main database was read`() {
        val breakdown =
            buildInfoSections(
                record().copy(sources = listOf("MangaBaka"), listDistribution = listOf(MetaBucket("Reading", 3))),
                false,
            ).breakdown!!
        assertNull(breakdown.source)
    }

    @Test
    fun `no counts from any database leave no breakdown`() {
        assertNull(buildInfoSections(record(), false).breakdown)
    }

    @Test
    fun `characters come in a main group and a supporting group and a background one is left out`() {
        val groups =
            buildInfoSections(
                record().copy(
                    characters =
                        listOf(
                            MetaPerson("Sung Jinwoo", "Main"),
                            MetaPerson("Cha Hae-In", "Supporting"),
                            MetaPerson("Sung Jinwoo", "Main"),
                            MetaPerson("Crowd", "Background"),
                        ),
                ),
                false,
            ).characters

        assertEquals(listOf("Main characters", "Supporting characters"), groups.map { it.title })
        assertEquals(listOf("Sung Jinwoo"), groups[0].people.map { it.name })
        assertEquals(listOf("Cha Hae-In"), groups[1].people.map { it.name })
    }
}
