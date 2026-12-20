package moe.boundless.core.model.backup

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.BackupSectionId.History
import moe.boundless.core.model.backup.BackupSectionId.LibraryAndCategories
import moe.boundless.core.model.backup.BackupSectionId.TrackingLinks
import moe.boundless.core.model.library.Category
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BackupRecordsTest {
    @Test
    fun `a read mark key splits at the first separator`() {
        assertEquals(SeriesRef("ext", "m1"), ReadMarkGroup.seriesOf("ext|m1"))
        assertEquals(SeriesRef("ext", "a|b"), ReadMarkGroup.seriesOf("ext|a|b"))
        assertEquals("ext|m1", ReadMarkGroup.keyOf(SeriesRef("ext", "m1")))
        assertEquals(SeriesRef("e", "m"), ReadMarkGroup.seriesOf(ReadMarkGroup.keyOf(SeriesRef("e", "m"))))
    }

    @Test
    fun `a read mark key with no separator or an empty half is not a title`() {
        assertNull(ReadMarkGroup.seriesOf("ext"))
        assertNull(ReadMarkGroup.seriesOf("|m1"))
        assertNull(ReadMarkGroup.seriesOf("ext|"))
        assertNull(ReadMarkGroup.seriesOf(""))
    }

    @Test
    fun `a chapter number is stored in thousandths`() {
        assertEquals(1_000L, ImportedNumbers.keyOf(1.0))
        assertEquals(12_500L, ImportedNumbers.keyOf(12.5))
        assertEquals(100L, ImportedNumbers.keyOf(0.1))
        assertEquals(1L, ImportedNumbers.keyOf(0.001))
        assertEquals(2_000L, ImportedNumbers.keyOf(1.9996))
        assertEquals(20_240_115_000L, ImportedNumbers.keyOf(20_240_115.0))
    }

    @Test
    fun `only a finite number above zero is stored`() {
        assertNull(ImportedNumbers.keyOf(0.0))
        assertNull(ImportedNumbers.keyOf(-1.0))
        assertNull(ImportedNumbers.keyOf(-0.0))
        assertNull(ImportedNumbers.keyOf(Double.NaN))
        assertNull(ImportedNumbers.keyOf(Double.POSITIVE_INFINITY))
        assertNull(ImportedNumbers.keyOf(Double.NEGATIVE_INFINITY))
        assertNull(ImportedNumbers.keyOf(1.0e20))
        assertEquals(0L, ImportedNumbers.keyOf(0.0001))
    }

    @Test
    fun `the tracker names are the seven the file uses and Hardcover which only this app writes`() {
        assertEquals(
            listOf("anilist", "mal", "kitsu", "shikimori", "bangumi", "mangaupdates", "mangabaka", "hardcover"),
            TrackerNames.all,
        )
        assertTrue(TrackerNames.isKnown("mangabaka"))
        assertTrue(TrackerNames.isKnown("hardcover"))
        assertFalse(TrackerNames.isKnown("goodreads"))
        assertEquals("anilist", TrackingLink(SeriesRef("e", "m"), TrackerNames.ANILIST, "21").tracker)
    }

    @Test
    fun `the header defaults to the one version there is`() {
        val header = BackupHeader()

        assertEquals(1, header.version)
        assertEquals(1, BackupHeader.FORMAT_VERSION)
        assertEquals(1, BackupHeader.KMP_FORMAT)
        assertNull(header.exportedAtEpochMillis)
        assertNull(header.importSource)
        assertNull(header.kmpFormat)
    }

    @Test
    fun `a backup category carries the order of its members`() {
        val category = Category(id = "c1", name = "Reading", sortOrder = 0, updatedAtEpochMillis = 5L)
        val backup = BackupCategory(category, manualOrder = listOf("ext:m2", "ext:m1"))

        assertEquals(category, backup.category)
        assertEquals(listOf("ext:m2", "ext:m1"), backup.manualOrder)
        assertFalse(backup.deleted)
        assertTrue(BackupCategory(category, deleted = true).deleted)
    }

    @Test
    fun `the origins are the eight formats`() {
        assertEquals(
            listOf("Boundless", "BoundlessKmp", "LegacyJson", "Boundless2", "Mihon", "Paperback", "Sumizuri", "Mangayomi"),
            BackupOrigin.entries.map { it.name },
        )
    }

    @Test
    fun `a preview has changes when anything would be added or updated`() {
        assertFalse(SectionPreview().hasChanges)
        assertFalse(SectionPreview(unchanged = 4, unreadable = 1).hasChanges)
        assertTrue(SectionPreview(toAdd = 1).hasChanges)
        assertTrue(SectionPreview(toUpdate = 1).hasChanges)
        assertTrue(SectionPreview(secondaryToAdd = 2).hasChanges)
        assertTrue(SectionPreview.Unavailable.unavailable)
        assertFalse(SectionPreview.Unavailable.hasChanges)
    }

    @Test
    fun `a restore preview looks a section up and knows when nothing would change`() {
        val none = RestorePreview(mapOf(LibraryAndCategories to SectionPreview(unchanged = 3)))
        val some = RestorePreview(mapOf(LibraryAndCategories to SectionPreview(unchanged = 3), History to SectionPreview(toAdd = 2)))

        assertFalse(none.hasChanges)
        assertTrue(some.hasChanges)
        assertEquals(SectionPreview(toAdd = 2), some[History])
        assertNull(some[TrackingLinks])
    }

    @Test
    fun `only a done section has counts`() {
        val done = SectionResult.Done(added = 3, updated = 1, failedRecords = 2, firstProblem = "bad title", notes = listOf("n"))

        assertEquals(3, done.added)
        assertEquals("bad title", done.firstProblem)
        for (other in listOf(SectionResult.Skipped(), SectionResult.Failed("disk full"), SectionResult.Cancelled)) {
            assertEquals(0, other.added)
            assertEquals(0, other.updated)
            assertEquals(0, other.failedRecords)
        }
        assertEquals("disk full", SectionResult.Failed("disk full").firstProblem)
        assertNull(SectionResult.Cancelled.firstProblem)
        assertEquals(listOf("not in this file"), SectionResult.Skipped(listOf("not in this file")).notes)
    }

    @Test
    fun `a summary adds up its sections`() {
        val summary =
            RestoreSummary(
                results =
                    linkedMapOf(
                        LibraryAndCategories to SectionResult.Done(added = 10, updated = 2, failedRecords = 1),
                        History to SectionResult.Done(added = 5),
                        TrackingLinks to SectionResult.Failed("storage"),
                    ),
                notes = listOf("left out"),
            )

        assertEquals(15, summary.totalAdded)
        assertEquals(2, summary.totalUpdated)
        assertEquals(1, summary.totalFailedRecords)
        assertEquals(listOf(TrackingLinks), summary.failedSections)
        assertFalse(summary.isClean)
        assertFalse(summary.wasCancelled)
        assertEquals(listOf(LibraryAndCategories, History, TrackingLinks), summary.results.keys.toList())
    }

    @Test
    fun `a clean summary and a cancelled one`() {
        val clean = RestoreSummary(mapOf(History to SectionResult.Done(added = 1), TrackingLinks to SectionResult.Skipped()))
        val cancelled = RestoreSummary(mapOf(History to SectionResult.Done(added = 1), TrackingLinks to SectionResult.Cancelled))

        assertTrue(clean.isClean)
        assertFalse(clean.wasCancelled)
        assertTrue(cancelled.wasCancelled)
        assertFalse(cancelled.isClean)
        assertTrue(RestoreSummary(emptyMap()).isClean)
    }

    @Test
    fun `progress events carry the section and the count`() {
        val result = SectionResult.Done(added = 2)
        val events: List<RestoreProgress> =
            listOf(
                RestoreProgress.SectionStarted(History, total = 40),
                RestoreProgress.SectionProgress(History, done = 12),
                RestoreProgress.SectionFinished(History, result),
                RestoreProgress.Finished(RestoreSummary(mapOf(History to result))),
            )

        assertEquals(40, (events[0] as RestoreProgress.SectionStarted).total)
        assertEquals(12, (events[1] as RestoreProgress.SectionProgress).done)
        assertEquals(result, (events[2] as RestoreProgress.SectionFinished).result)
        assertEquals(2, (events[3] as RestoreProgress.Finished).summary.totalAdded)
    }
}
