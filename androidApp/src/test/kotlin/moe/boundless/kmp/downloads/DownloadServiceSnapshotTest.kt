package moe.boundless.kmp.downloads

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadTrigger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class DownloadServiceSnapshotTest {
    private fun head(
        done: Int,
        pages: Int = 200,
        label: String = "Chapter 1",
    ) = DownloadRecord(
        ChapterRef(SeriesRef("s", "m"), "c1"),
        "Title",
        label,
        null,
        DownloadTrigger.Manual,
        DownloadStatus.Downloading,
        pageCount = pages,
        downloadedPageCount = done,
    )

    private fun shown(
        record: DownloadRecord,
        generic: Boolean = false,
    ) = DownloadService.Snapshot(active = 1, head = record, waiting = 0, generic = generic).shown

    @Test
    fun `a page that does not move the percentage leaves the notification as it was`() {
        assertEquals(shown(head(40)), shown(head(41)))
        assertNotEquals(shown(head(40)), shown(head(42)))
    }

    @Test
    fun `a new chapter or a new text changes what is shown`() {
        assertNotEquals(shown(head(40)), shown(head(40, label = "Chapter 2")))
    }

    @Test
    fun `a hidden title shows no name so a name change shows nothing new`() {
        assertEquals(shown(head(40, label = "A"), generic = true), shown(head(40, label = "B"), generic = true))
    }
}
