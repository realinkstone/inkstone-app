package moe.boundless.feature.history.grouping

import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.feature.history.RecencyBucket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

class HistoryGroupingTest {
    private fun group(
        entries: List<HistoryRecord>,
        sort: HistorySortOrder = HistorySortOrder.LastRead,
        grouped: Boolean = true,
        progressOf: (HistoryRecord) -> Double = HistoryRecord::progressFraction,
    ): List<GroupedSection> = groupHistoryByRecency(entries, NOW, ZONE, sort, grouped, progressOf)

    private fun titles(sections: List<GroupedSection>): List<String> = sections.flatMap { s -> s.entries.map { it.title } }

    @Test
    fun `only the latest entry of a title is kept`() {
        val latest = hoursAgo(1)
        val sections = group(listOf(rec("Solo Leveling", latest, chapter = "a"), rec("Solo Leveling", hoursAgo(2), chapter = "b")))

        val all = sections.flatMap { it.entries }
        assertEquals(1, all.size)
        assertEquals(latest.toEpochMilliseconds(), all.single().timestampEpochMillis)
    }

    @Test
    fun `entries are newest first within a section`() {
        val sections = group(listOf(rec("a", hoursAgo(3)), rec("b", hoursAgo(2)), rec("c", hoursAgo(1))))

        assertEquals(1, sections.size)
        assertEquals(RecencyBucket.Today, sections.single().bucket)
        assertEquals(listOf("c", "b", "a"), titles(sections))
    }

    @Test
    fun `entries are split across sections by recency bucket`() {
        val sections = group(listOf(rec("today-title", hoursAgo(1)), rec("last-week-title", daysAgo(9))))

        assertEquals(listOf<RecencyBucket?>(RecencyBucket.Today, RecencyBucket.LastWeek), sections.map { it.bucket })
    }

    @Test
    fun `a higher chapter number beats a more recent timestamp`() {
        val sections =
            group(
                listOf(
                    rec("Solo Leveling", hoursAgo(1), number = 5.0),
                    rec("Solo Leveling", hoursAgo(48), number = 20.0),
                ),
            )

        val shown = sections.single().entries.single()
        assertEquals(20.0, shown.chapterNumber)
        // The chosen record's own time buckets the title, so the list stays in time order: two days back is This Week.
        assertEquals(RecencyBucket.ThisWeek, sections.single().bucket)
    }

    @Test
    fun `the most recent entry wins when neither has a chapter number`() {
        val latest = hoursAgo(1)
        val sections = group(listOf(rec("Solo Leveling", hoursAgo(48), chapter = "a"), rec("Solo Leveling", latest, chapter = "b")))

        assertEquals(
            latest.toEpochMilliseconds(),
            sections
                .single()
                .entries
                .single()
                .timestampEpochMillis,
        )
    }

    @Test
    fun `a numbered entry beats a numberless one whatever the recency`() {
        val sections =
            group(
                listOf(
                    rec("Solo Leveling", hoursAgo(1), chapter = "a"),
                    rec("Solo Leveling", hoursAgo(48), number = 3.0),
                ),
            )

        assertEquals(
            3.0,
            sections
                .single()
                .entries
                .single()
                .chapterNumber,
        )
    }

    @Test
    fun `equal chapter numbers keep the newest`() {
        val sections =
            group(
                listOf(
                    rec("Solo", hoursAgo(5), number = 7.0, chapter = "old"),
                    rec("Solo", hoursAgo(1), number = 7.0, chapter = "new"),
                ),
            )

        assertEquals(
            "new",
            sections
                .single()
                .entries
                .single()
                .chapterId,
        )
    }

    @Test
    fun `the answer does not depend on the order the entries arrive in`() {
        val entries =
            listOf(
                rec("Solo", hoursAgo(1), number = 5.0, chapter = "five"),
                rec("Solo", hoursAgo(48), number = 20.0, chapter = "twenty"),
                rec("Solo", hoursAgo(3), chapter = "none"),
            )

        for (order in listOf(entries, entries.reversed(), listOf(entries[1], entries[2], entries[0]))) {
            assertEquals(
                "twenty",
                group(order)
                    .single()
                    .entries
                    .single()
                    .chapterId,
            )
        }
    }

    @Test
    fun `two rows of one title are one entry`() {
        val sections = group(listOf(rec("Solo", hoursAgo(1), chapter = "a"), rec("Solo", hoursAgo(2), chapter = "b")))

        assertEquals(listOf("Solo"), titles(sections))
    }

    @Test
    fun `two titles of the same name from two sources are two entries`() {
        val sections =
            group(
                listOf(
                    rec("Solo", hoursAgo(1), source = "toonily"),
                    rec("Solo", hoursAgo(2), source = "asura"),
                ),
            )

        assertEquals(listOf("toonily", "asura"), sections.single().entries.map { it.series.sourceId })
    }

    private val orderEntries =
        listOf(
            rec("banana", hoursAgo(5)),
            rec("Apple", hoursAgo(1)),
            rec("cherry", daysAgo(9)),
        )

    @Test
    fun `oldest read lists the oldest title first with ascending headers`() {
        val sections = group(orderEntries, sort = HistorySortOrder.OldestRead)

        assertEquals(listOf("cherry", "banana", "Apple"), titles(sections))
        assertEquals(listOf<RecencyBucket?>(RecencyBucket.LastWeek, RecencyBucket.Today), sections.map { it.bucket })
    }

    @Test
    fun `title orders are flat and ignore case`() {
        val ascending = group(orderEntries, sort = HistorySortOrder.TitleAscending)
        assertEquals(1, ascending.size)
        assertTrue(ascending.single().isFlat)
        assertEquals(listOf("Apple", "banana", "cherry"), titles(ascending))

        val descending = group(orderEntries, sort = HistorySortOrder.TitleDescending)
        assertTrue(descending.single().isFlat)
        assertEquals(listOf("cherry", "banana", "Apple"), titles(descending))
    }

    @Test
    fun `equal titles in a title order fall back to the newest first`() {
        val sections =
            group(
                listOf(rec("Same", hoursAgo(5), manga = "old"), rec("Same", hoursAgo(1), manga = "new")),
                sort = HistorySortOrder.TitleAscending,
            )

        assertEquals(listOf("new", "old"), sections.single().entries.map { it.series.mangaId })
    }

    @Test
    fun `progress puts the furthest along first with the newest breaking ties`() {
        val progress = mapOf("banana" to 0.9, "Apple" to 0.3, "cherry" to 0.9)

        val sections = group(orderEntries, sort = HistorySortOrder.Progress) { progress.getValue(it.title) }

        assertTrue(sections.single().isFlat)
        assertEquals(listOf("banana", "cherry", "Apple"), titles(sections))
    }

    @Test
    fun `turning grouping off makes a date order one headerless list`() {
        val sections = group(orderEntries, grouped = false)

        assertEquals(1, sections.size)
        assertTrue(sections.single().isFlat)
        assertEquals(listOf("Apple", "banana", "cherry"), titles(sections))
    }

    @Test
    fun `headers stay for the default arguments`() {
        assertTrue(group(orderEntries).none { it.isFlat })
    }

    @Test
    fun `nothing to group gives no sections in every order`() {
        for (sort in HistorySortOrder.entries) {
            assertTrue(group(emptyList(), sort = sort).isEmpty(), sort.name)
        }
    }

    @Test
    fun `the row shown per title is still the furthest chapter in a title order`() {
        val sections =
            group(
                listOf(rec("Solo", hoursAgo(1), number = 5.0), rec("Solo", hoursAgo(48), number = 20.0)),
                sort = HistorySortOrder.TitleAscending,
            )

        assertEquals(
            20.0,
            sections
                .single()
                .entries
                .single()
                .chapterNumber,
        )
    }

    @Test
    fun `a moment ahead of now sits in Today`() {
        val sections = group(listOf(rec("Future", NOW + 3.hours), rec("Past", hoursAgo(1))))

        assertEquals(listOf<RecencyBucket?>(RecencyBucket.Today), sections.map { it.bucket })
    }

    @Test
    fun `entries of one bucket stay together even when the order is oldest first`() {
        val sections =
            group(
                listOf(rec("a", hoursAgo(1)), rec("b", hoursAgo(2)), rec("c", daysAgo(9)), rec("d", daysAgo(8))),
                sort = HistorySortOrder.OldestRead,
            )

        assertEquals(listOf<RecencyBucket?>(RecencyBucket.LastWeek, RecencyBucket.Today), sections.map { it.bucket })
        assertEquals(listOf("c", "d"), sections.first().entries.map { it.title })
        assertEquals(listOf("b", "a"), sections.last().entries.map { it.title })
    }

    @Test
    fun `shown progress reads one for a finished chapter whatever was saved`() {
        assertEquals(1.0, shownProgress(rec("a", progress = 0.99)))
        assertEquals(0.4, shownProgress(rec("a", progress = 0.4)))
        assertEquals(0.0, shownProgress(rec("a", progress = -3.0)))
        assertFalse(shownProgress(rec("a", progress = 0.5)) == 1.0)
    }

    // otherEntriesForTitle

    @Test
    fun `the other entries of a title are every one but the shown and come newest first`() {
        val shown = rec("Solo Leveling", hoursAgo(1), chapter = "shown")
        val older = rec("Solo Leveling", hoursAgo(5), chapter = "older")
        val newerOther = rec("Solo Leveling", hoursAgo(3), chapter = "newer")

        val others = otherEntriesForTitle(listOf(shown, older, newerOther), seriesOf("Solo Leveling"), shown)

        assertEquals(listOf("newer", "older"), others.map { it.chapterId })
    }

    @Test
    fun `the shown entry is told apart by its chapter and not by matching fields`() {
        val shown = rec("Solo Leveling", hoursAgo(1), chapter = "shown")
        val lookalike = rec("Solo Leveling", hoursAgo(1), chapter = "lookalike")

        val others = otherEntriesForTitle(listOf(shown, lookalike), seriesOf("Solo Leveling"), shown)

        assertEquals(listOf("lookalike"), others.map { it.chapterId })
    }

    @Test
    fun `the other entries ignore other titles`() {
        val shown = rec("Solo Leveling", hoursAgo(1), chapter = "shown")
        val other = rec("Solo Leveling", hoursAgo(2), chapter = "other")
        val unrelated = rec("Omniscient Reader", hoursAgo(1), chapter = "shown")
        val sameName = rec("Solo Leveling", hoursAgo(2), source = "asura", manga = "Solo Leveling", chapter = "other")

        val others = otherEntriesForTitle(listOf(shown, other, unrelated, sameName), seriesOf("Solo Leveling"), shown)

        assertEquals(listOf(other), others)
    }
}
