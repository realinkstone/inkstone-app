package moe.boundless.core.model.catalog

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.duplicates.sameBookTitle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class CatalogMatchingTest {
    private fun key(
        title: String,
        source: String = "a",
        id: String = title,
    ) = catalogGroupKey(title, SeriesRef(source, id))

    private fun copy(
        source: String,
        id: String,
        title: String,
        medium: SourceMedium? = SourceMedium.Comics,
        chapters: Int? = null,
    ) = CatalogCopy(
        series = SeriesRef(source, id),
        title = title,
        image = null,
        headers = null,
        medium = medium,
        chapterCount = chapters,
        status = null,
        contentRating = null,
        tags = emptyList(),
        groupKey = catalogGroupKey(title, SeriesRef(source, id)),
        seenAtEpochMillis = 0,
    )

    @Test
    fun `the key agrees with sameBook on every pair`() {
        val titles =
            listOf(
                "Solo Leveling",
                "SOLO-LEVELING",
                "Solo Leveling (Official Colored)",
                "Solo Leveling 2",
                "Solo Leveling Season 2",
                "Tower of God",
                "The Tower of God",
                "A Regressor's Tale of Cultivation",
                "A Regressor’s Tale of Cultivation",
                "Omniscient Reader",
                "Omniscient Reader (Novel)",
                "Overgeared [Raw]",
                "Overgeared",
                "One Piece",
            )
        for (a in titles) {
            for (b in titles) {
                val sameKey = key(a, "x", a) == key(b, "y", b)
                assertEquals(sameBookTitle(a, b), sameKey, "$a / $b")
            }
        }
    }

    @Test
    fun `a short title never merges`() {
        assertNotEquals(key("Ao", "a", "1"), key("Ao", "b", "2"))
    }

    @Test
    fun `copies of one work become one entry with the saved copy first`() {
        val entries =
            CatalogFolding.fold(
                listOf(
                    copy("a", "1", "Solo Leveling", chapters = 100),
                    copy("b", "9", "solo leveling", chapters = 180),
                    copy("c", "4", "Tower of God"),
                ),
                sourceOrder = listOf("a", "b", "c"),
                saved = setOf("b:9"),
            )
        assertEquals(2, entries.size)
        val solo = entries.first()
        assertEquals(SeriesRef("b", "9"), solo.face.series)
        assertEquals(2, solo.sourceCount)
        assertEquals(180, solo.chapterCount)
    }

    @Test
    fun `source order picks the face when nothing is saved`() {
        val entry =
            CatalogFolding
                .fold(
                    listOf(copy("b", "9", "Solo Leveling"), copy("a", "1", "Solo Leveling")),
                    sourceOrder = listOf("a", "b"),
                ).single()
        assertEquals("a", entry.face.series.sourceId)
    }

    @Test
    fun `a comic and a novel of one name stay apart and an unknown joins the larger side`() {
        val entries =
            CatalogFolding.fold(
                listOf(
                    copy("a", "1", "Omniscient Reader", SourceMedium.Comics),
                    copy("b", "2", "Omniscient Reader", SourceMedium.Comics),
                    copy("c", "3", "Omniscient Reader", SourceMedium.Novel),
                    copy("d", "4", "Omniscient Reader", null),
                ),
                sourceOrder = listOf("a", "b", "c", "d"),
            )
        assertEquals(2, entries.size)
        assertEquals(setOf("a", "b", "d"), entries[0].copies.map { it.series.sourceId }.toSet())
        assertEquals(listOf("c"), entries[1].copies.map { it.series.sourceId })
    }

    @Test
    fun `a comic and its novel are two entries that each know the other is there`() {
        val entries =
            CatalogFolding.fold(
                listOf(
                    copy("mangadex", "dc07", "I Met the Male Lead in Prison", SourceMedium.Comics),
                    copy("atsu", "N6hA", "I Met the Male Lead in Prison", SourceMedium.Comics),
                    copy("atsu", "nCAj", "I Met the Male Lead in Prison", SourceMedium.Novel),
                ),
                sourceOrder = listOf("mangadex", "atsu"),
            )

        assertEquals(2, entries.size)
        val comic = entries[0]
        val novel = entries[1]
        assertEquals(SourceMedium.Comics, comic.face.medium)
        assertEquals(SourceMedium.Novel, novel.face.medium)
        assertEquals(2, comic.sourceCount, "the two comic copies are one card counted on both sources")
        assertEquals(1, novel.sourceCount)
        assertTrue(comic.otherKind && novel.otherKind)
        assertEquals(comic.groupKey, novel.groupKey)
        assertNotEquals(comic.id, novel.id)
    }

    @Test
    fun `an entry with one kind alone does not say another kind exists`() {
        val entries =
            CatalogFolding.fold(
                listOf(copy("a", "1", "Solo Leveling", SourceMedium.Comics), copy("b", "2", "Solo Leveling", SourceMedium.Comics)),
                sourceOrder = listOf("a", "b"),
            )

        assertEquals(1, entries.size)
        assertEquals(false, entries.single().otherKind)
    }

    @Test
    fun `a novel alone and a comic alone keep their own entries unmarked`() {
        val entries =
            CatalogFolding.fold(
                listOf(copy("a", "1", "Only Comic", SourceMedium.Comics), copy("b", "2", "Only Novel", SourceMedium.Novel)),
                sourceOrder = listOf("a", "b"),
            )

        assertEquals(2, entries.size)
        assertTrue(entries.none { it.otherKind })
    }

    @Test
    fun `the comic comes first and the novel right after it wherever the group stands`() {
        val entries =
            CatalogFolding.fold(
                listOf(
                    copy("a", "0", "First Work", SourceMedium.Comics),
                    copy("c", "3", "Twin Work", SourceMedium.Novel),
                    copy("b", "2", "Twin Work", SourceMedium.Comics),
                    copy("a", "9", "Last Work", SourceMedium.Comics),
                ),
                sourceOrder = listOf("a", "b", "c"),
            )

        assertEquals(listOf("First Work", "Twin Work", "Twin Work", "Last Work"), entries.map { it.face.title })
        assertEquals(
            listOf(SourceMedium.Comics, SourceMedium.Comics, SourceMedium.Novel, SourceMedium.Comics),
            entries.map { it.face.medium },
        )
    }

    @Test
    fun `the same copy twice is kept once`() {
        val entry = CatalogFolding.fold(listOf(copy("a", "1", "Solo Leveling"), copy("a", "1", "Solo Leveling")), listOf("a")).single()
        assertEquals(1, entry.copies.size)
    }

    private fun chapter(
        id: String,
        number: Double,
    ) = SourceChapter(id = id, name = "", number = number, timeEpochMillis = null, scanlator = null, volume = null)

    @Test
    fun `chapters merge by number with this source first`() {
        val here = SeriesRef("a", "1")
        val there = SeriesRef("b", "2")
        val rows =
            ChapterMerging.merge(
                listOf(
                    SourceChapters(there, listOf(chapter("b3", 3.0), chapter("b2", 2.0), chapter("b1", 1.0))),
                    SourceChapters(here, listOf(chapter("a2", 2.0), chapter("a1", 1.0), chapter("a15", 1.5))),
                ),
                primary = here,
                sourceOrder = listOf("b", "a"),
            )
        assertEquals(listOf(3000, 2000, 1500, 1000), rows.map { it.numberKey })
        assertEquals("b3", rows[0].main.chapter.id)
        assertEquals("a2", rows[1].main.chapter.id)
        assertEquals(listOf("b2"), rows[1].others.map { it.chapter.id })
        assertEquals("a15", rows[2].main.chapter.id)
    }

    @Test
    fun `a number listed twice by one source keeps both rows and unnumbered chapters go last`() {
        val here = SeriesRef("a", "1")
        val rows =
            ChapterMerging.merge(
                listOf(SourceChapters(here, listOf(chapter("x", 1.0), chapter("y", 1.0), chapter("extra", 0.0)))),
                primary = here,
                sourceOrder = listOf("a"),
            )
        assertEquals(listOf("x", "y", "extra"), rows.map { it.main.chapter.id })
        assertEquals(null, rows.last().numberKey)
    }

    @Test
    fun `a row is read when any copy was read`() {
        val here = SeriesRef("a", "1")
        val there = SeriesRef("b", "2")
        val row =
            ChapterMerging
                .merge(
                    listOf(SourceChapters(here, listOf(chapter("a1", 1.0))), SourceChapters(there, listOf(chapter("b1", 1.0)))),
                    here,
                    listOf("a", "b"),
                ).single()
        assertTrue(ChapterMerging.isRead(row, setOf("b:2:b1")))
    }
}
