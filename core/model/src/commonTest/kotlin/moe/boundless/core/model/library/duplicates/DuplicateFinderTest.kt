package moe.boundless.core.model.library.duplicates

import moe.boundless.core.model.SeriesRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DuplicateFinderTest {
    private fun item(
        source: String,
        id: String,
        title: String,
        added: Long = 1_000,
        novel: Boolean? = null,
        weight: TitleWeight = TitleWeight(),
    ) = DuplicateCandidate(
        series = SeriesRef(source, id),
        sourceLabel = source,
        title = title,
        novel = novel,
        local = source == "local",
        addedAtEpochMillis = added,
        pinned = false,
        weight = weight,
    )

    private fun keys(group: DuplicateGroup) = group.all.map { it.key }

    @Test
    fun `the same book on two sources is one group`() {
        val groups =
            findDuplicateGroups(
                listOf(item("asura", "1", "Solo Leveling"), item("dex", "abc", "Solo Leveling"), item("asura", "2", "Other Book")),
            )

        assertEquals(1, groups.size)
        assertEquals(setOf("asura:1", "dex:abc"), keys(groups.single()).toSet())
    }

    @Test
    fun `one site holding a book under two ids is a group`() {
        val groups = findDuplicateGroups(listOf(item("asura", "slug-1a2b", "Solo Leveling"), item("asura", "1011", "Solo Leveling")))

        assertEquals(1, groups.single().others.size)
    }

    @Test
    fun `a local copy joins the source copy and the source copy is kept`() {
        val group = findDuplicateGroups(listOf(item("local", "lf-1", "Solo Leveling"), item("asura", "1", "Solo Leveling"))).single()

        assertEquals("asura:1", group.keeper.key)
        assertEquals(listOf("local:lf-1"), group.others.map { it.key })
    }

    @Test
    fun `a sequel an edition and a different book stay alone`() {
        val groups =
            findDuplicateGroups(
                listOf(
                    item("a", "1", "Tower of God"),
                    item("b", "1", "Tower of God 2"),
                    item("a", "2", "Solo Leveling"),
                    item("b", "2", "Solo Leveling (Colored)"),
                    item("a", "3", "Omniscient Reader"),
                    item("b", "3", "Omniscient Reader (Novel)"),
                ),
            )

        assertTrue(groups.isEmpty())
    }

    @Test
    fun `a title under three letters never groups`() {
        assertTrue(findDuplicateGroups(listOf(item("a", "1", "Ab"), item("b", "1", "Ab"))).isEmpty())
    }

    @Test
    fun `three copies make one group`() {
        val groups =
            findDuplicateGroups(listOf(item("a", "1", "Solo Leveling"), item("b", "1", "Solo Leveling"), item("c", "1", "Solo Leveling")))

        assertEquals(1, groups.size)
        assertEquals(2, groups.single().others.size)
    }

    @Test
    fun `a novel and a comic of one name are not a group`() {
        val groups =
            findDuplicateGroups(listOf(item("a", "1", "Solo Leveling", novel = true), item("b", "1", "Solo Leveling", novel = false)))

        assertTrue(groups.isEmpty())
    }

    @Test
    fun `a title that does not say its medium joins either`() {
        val groups =
            findDuplicateGroups(listOf(item("a", "1", "Solo Leveling", novel = true), item("b", "1", "Solo Leveling", novel = null)))

        assertEquals(1, groups.size)
    }

    @Test
    fun `the order of the input does not change the groups`() {
        val items =
            listOf(
                item("a", "1", "Solo Leveling"),
                item("b", "1", "Solo Leveling"),
                item("c", "9", "Another Title"),
                item("d", "9", "Another Title"),
            )

        assertEquals(findDuplicateGroups(items).map(::keys), findDuplicateGroups(items.reversed()).map(::keys))
    }

    @Test
    fun `groups come in title order`() {
        val groups =
            findDuplicateGroups(
                listOf(
                    item("a", "1", "Zebra Story"),
                    item("b", "1", "Zebra Story"),
                    item("a", "2", "Alpha Story"),
                    item("b", "2", "Alpha Story"),
                ),
            )

        assertEquals(listOf("Alpha Story", "Zebra Story"), groups.map { it.keeper.title })
    }

    @Test
    fun `an installed source beats one that is not then the more read`() {
        val group =
            findDuplicateGroups(
                listOf(
                    item("gone", "1", "Solo Leveling", weight = TitleWeight(reads = 99)),
                    item("quiet", "1", "Solo Leveling", weight = TitleWeight(reads = 2, installed = true)),
                    item("busy", "1", "Solo Leveling", weight = TitleWeight(reads = 40, installed = true)),
                ),
            ).single()

        assertEquals("busy:1", group.keeper.key)
    }

    @Test
    fun `then history then a tracker then the earliest add date`() {
        val byHistory =
            findDuplicateGroups(
                listOf(item("a", "1", "Solo Leveling"), item("b", "1", "Solo Leveling", weight = TitleWeight(history = 3))),
            ).single()
        val byTracker =
            findDuplicateGroups(
                listOf(item("a", "1", "Solo Leveling"), item("b", "1", "Solo Leveling", weight = TitleWeight(tracked = true))),
            ).single()
        val byDate =
            findDuplicateGroups(
                listOf(item("a", "1", "Solo Leveling", added = 2), item("b", "1", "Solo Leveling", added = 1)),
            ).single()

        assertEquals("b:1", byHistory.keeper.key)
        assertEquals("b:1", byTracker.keeper.key)
        assertEquals("b:1", byDate.keeper.key)
    }

    @Test
    fun `a local file is never kept over a source however much it was read`() {
        val group =
            findDuplicateGroups(
                listOf(item("local", "f", "Solo Leveling", weight = TitleWeight(reads = 500)), item("asura", "1", "Solo Leveling")),
            ).single()

        assertEquals("asura:1", group.keeper.key)
    }

    @Test
    fun `keeping narrows a group to the chosen titles`() {
        val group =
            findDuplicateGroups(
                listOf(item("a", "1", "Solo Leveling"), item("b", "1", "Solo Leveling"), item("c", "1", "Solo Leveling")),
            ).single()
        val others = group.others.map { it.key }

        assertEquals(listOf(others[1]), group.keeping(setOf(others[1]))?.others?.map { it.key })
        assertNull(group.keeping(emptySet()))
    }
}
