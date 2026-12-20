package app.inkstone.ui.app.pages

import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.history.HistoryRow
import moe.boundless.feature.history.HistorySection
import moe.boundless.feature.history.RecencyBucket
import kotlin.test.Test
import kotlin.test.assertEquals

/** History's headings: the recent ones by name, everything older under one. */
class HistoryGroupsTest {
    private fun row(key: String) =
        HistoryRow(
            key = key,
            series = SeriesRef("s", key),
            title = key,
            sourceLabel = "Source",
            cover = null,
            chapterId = "c",
            chapterLabel = "Chapter 1",
            timestampEpochMillis = 0L,
            progressPermille = 0,
            isNovel = false,
            inLibrary = false,
            otherChapterCount = 0,
        )

    private fun section(
        bucket: RecencyBucket?,
        vararg keys: String,
    ) = HistorySection(bucket, keys.map(::row))

    @Test
    fun `recent buckets keep their names and older months share one`() {
        val groups =
            historyGroups(
                listOf(
                    section(RecencyBucket.Today, "a"),
                    section(RecencyBucket.Yesterday, "b"),
                    section(RecencyBucket.ThisWeek, "c"),
                    section(RecencyBucket.LastWeek, "d"),
                    section(RecencyBucket.ThisMonth, "e"),
                    section(RecencyBucket.LastMonth, "f"),
                    section(RecencyBucket.Month(2026, 9, showYear = false), "g"),
                    section(RecencyBucket.Month(2025, 3, showYear = true), "h", "i"),
                ),
            )
        assertEquals(
            listOf("Today", "Yesterday", "This week", "Last week", "This month", "Last month", "A long time ago"),
            groups.map { it.first },
        )
        assertEquals(listOf("g", "h", "i"), groups.last().second.map { it.key })
    }

    @Test
    fun `a list with no dates has no headings`() {
        val groups = historyGroups(listOf(section(null, "a", "b")))
        assertEquals(listOf<String?>(null), groups.map { it.first })
    }
}
