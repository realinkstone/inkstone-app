package moe.boundless.desktop.platform

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadTrigger
import java.awt.Taskbar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DownloadPresenceTest {
    private fun record(
        id: String,
        status: DownloadStatus,
        pages: Int? = null,
        done: Int = 0,
        retryAt: Long? = null,
    ) = DownloadRecord(
        chapter = ChapterRef(SeriesRef("source", "title"), id),
        mangaTitle = "Title",
        chapterLabel = id,
        coverUrl = null,
        trigger = DownloadTrigger.Manual,
        status = status,
        pageCount = pages,
        downloadedPageCount = done,
        nextRetryAtEpochMillis = retryAt,
    )

    @Test
    fun `nothing transferring is not active`() {
        val presence = DownloadPresence.of(listOf(record("1", DownloadStatus.Queued), record("2", DownloadStatus.Failed)))

        assertFalse(presence.active)
        assertEquals(1, presence.chapters)
    }

    @Test
    fun `a queue between chapters or waiting to retry keeps the app alive`() {
        assertTrue(DownloadPresence.of(listOf(record("1", DownloadStatus.Queued))).pending)
        assertTrue(DownloadPresence.of(listOf(record("1", DownloadStatus.Failed, retryAt = 5L))).pending)
    }

    @Test
    fun `paused, failed for good and finished chapters do not keep the app alive`() {
        val rows = listOf(record("1", DownloadStatus.Paused), record("2", DownloadStatus.Failed), record("3", DownloadStatus.Completed))
        assertFalse(DownloadPresence.of(rows).pending)
    }

    @Test
    fun `the fraction is the pages done over the pages of the chapters transferring`() {
        val presence =
            DownloadPresence.of(
                listOf(
                    record("1", DownloadStatus.Downloading, pages = 10, done = 5),
                    record("2", DownloadStatus.Downloading, pages = 10, done = 0),
                    record("3", DownloadStatus.Queued),
                ),
            )

        assertTrue(presence.active)
        assertEquals(3, presence.chapters)
        assertEquals(0.25f, presence.fraction)
    }

    @Test
    fun `a chapter that does not know its pages yet has no fraction`() {
        assertNull(DownloadPresence.of(listOf(record("1", DownloadStatus.Downloading))).fraction)
    }

    @Test
    fun `the taskbar shows nothing, a running bar or the percent`() {
        assertEquals(Taskbar.State.OFF to 0, TaskbarProgress.stateOf(DownloadPresence()))
        assertEquals(Taskbar.State.INDETERMINATE to 0, TaskbarProgress.stateOf(DownloadPresence(active = true, chapters = 1)))
        assertEquals(Taskbar.State.NORMAL to 25, TaskbarProgress.stateOf(DownloadPresence(active = true, chapters = 1, fraction = 0.25f)))
    }
}
