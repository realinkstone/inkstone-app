package moe.boundless.feature.shell.resume

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.presence.HandoffTarget
import kotlin.test.Test
import kotlin.test.assertEquals

class HandoffRecordsTest {
    private val series = SeriesRef("asura", "solo")

    private val target =
        HandoffTarget(series, chapterId = "c2", chapterIndex = 1, progress = 0.6, title = "Solo", sourceLabel = "Asura", isNovel = true)

    private fun local(
        chapterId: String,
        progress: Double,
    ) = HistoryRecord(
        series = series,
        chapterId = chapterId,
        sourceLabel = "Asura Scans",
        title = "Solo Leveling",
        chapterLabel = "Chapter 2",
        chapterIndex = 1,
        chapterNumber = 2.0,
        progressFraction = progress,
        timeReadMs = 5_000L,
        isNovel = false,
        timestampEpochMillis = 10L,
        updatedAtEpochMillis = 11L,
        coverUrl = "https://cdn.example/c.jpg",
    )

    @Test
    fun `this devices own row is used with the progress the other device reached`() {
        val record = HandoffRecords.of(target, listOf(local("c1", 0.1), local("c2", 0.2)), nowMillis = 99L)

        assertEquals("Solo Leveling", record.title)
        assertEquals("Chapter 2", record.chapterLabel)
        assertEquals(0.6, record.progressFraction)
        assertEquals(5_000L, record.timeReadMs)
    }

    @Test
    fun `a row keeps its own progress when the other device did not say one`() {
        val record = HandoffRecords.of(target.copy(progress = null), listOf(local("c2", 0.2)), nowMillis = 99L)
        assertEquals(0.2, record.progressFraction)
    }

    @Test
    fun `a chapter this device never read is built from what the other device said`() {
        val record = HandoffRecords.of(target, listOf(local("c1", 0.1)), nowMillis = 99L)

        assertEquals(series, record.series)
        assertEquals("c2", record.chapterId)
        assertEquals("Solo", record.title)
        assertEquals("Asura", record.sourceLabel)
        assertEquals(1, record.chapterIndex)
        assertEquals(0.6, record.progressFraction)
        assertEquals(true, record.isNovel)
        assertEquals(99L, record.timestampEpochMillis)
        assertEquals("", record.chapterLabel)
    }

    @Test
    fun `words the other device left out fall back to the ids and progress to zero`() {
        val bare = target.copy(title = null, sourceLabel = null, progress = null)
        val record = HandoffRecords.of(bare, emptyList(), nowMillis = 1L)

        assertEquals("solo", record.title)
        assertEquals("asura", record.sourceLabel)
        assertEquals(0.0, record.progressFraction)
    }

    @Test
    fun `the same series with another chapter id is not this chapter`() {
        val record = HandoffRecords.of(target.copy(chapterId = "other"), listOf(local("c2", 0.2)), nowMillis = 1L)
        assertEquals("other", record.chapterId)
        assertEquals("Solo", record.title)
    }
}
