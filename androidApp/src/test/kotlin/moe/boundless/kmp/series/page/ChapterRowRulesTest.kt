package moe.boundless.kmp.series.page

import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.feature.series.ChapterDownload
import moe.boundless.feature.series.ChapterRow
import moe.boundless.feature.series.SeriesEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The context menu of a chapter row and the thin bar under a chapter in progress (design section 5.4). */
class ChapterRowRulesTest {
    private fun row(
        id: String = "c7",
        number: String = "7",
        isRead: Boolean = false,
        progress: Double = 0.0,
        download: DownloadStatus? = null,
        starred: Boolean = false,
    ) = ChapterRow(
        id = id,
        title = "Chapter $number",
        numberText = number,
        timeEpochMillis = null,
        scanlator = null,
        volume = null,
        isRead = isRead,
        lockedCountdown = null,
        isResume = false,
        progressFraction = progress,
        download = download?.let { ChapterDownload(it, progress = null) },
        isStarred = starred,
    )

    // The menu

    @Test
    fun `an unread chapter offers mark as read, mark up to here and star`() {
        assertEquals(
            listOf(
                ChapterMenuItem(ChapterMenuAction.MarkRead, true),
                ChapterMenuItem(ChapterMenuAction.MarkUpTo, true),
                ChapterMenuItem(ChapterMenuAction.Star, true),
            ),
            ChapterRowRules.menuFor(row(isRead = false), sourceOrdered = false),
        )
    }

    @Test
    fun `a read chapter offers mark as unread instead of mark as read`() {
        assertEquals(
            listOf(
                ChapterMenuItem(ChapterMenuAction.MarkUnread, true),
                ChapterMenuItem(ChapterMenuAction.MarkUpTo, true),
                ChapterMenuItem(ChapterMenuAction.Star, true),
            ),
            ChapterRowRules.menuFor(row(isRead = true), sourceOrdered = false),
        )
    }

    @Test
    fun `a starred chapter offers remove star instead of star`() {
        val actions = ChapterRowRules.menuFor(row(starred = true), sourceOrdered = false).map { it.action }
        assertTrue(ChapterMenuAction.Unstar in actions)
        assertFalse(ChapterMenuAction.Star in actions)
        val plain = ChapterRowRules.menuFor(row(starred = false), sourceOrdered = false).map { it.action }
        assertTrue(ChapterMenuAction.Star in plain)
        assertFalse(ChapterMenuAction.Unstar in plain)
    }

    @Test
    fun `the star items send the star event for their chapter`() {
        val chapter = row(id = "c5")
        assertEquals(SeriesEvent.SetChapterStarred("c5", starred = true), ChapterRowRules.event(ChapterMenuAction.Star, chapter))
        assertEquals(SeriesEvent.SetChapterStarred("c5", starred = false), ChapterRowRules.event(ChapterMenuAction.Unstar, chapter))
    }

    @Test
    fun `mark as read and mark as unread are never offered together`() {
        for (read in listOf(true, false)) {
            val actions = ChapterRowRules.menuFor(row(isRead = read), sourceOrdered = false).map { it.action }
            assertEquals(1, actions.count { it == ChapterMenuAction.MarkRead || it == ChapterMenuAction.MarkUnread })
        }
    }

    @Test
    fun `mark up to here is on for a chapter with a number`() {
        assertTrue(ChapterRowRules.canMarkUpTo(row(number = "12.5"), sourceOrdered = false))
    }

    @Test
    fun `mark up to here is off for a comic chapter without a number`() {
        assertFalse(ChapterRowRules.canMarkUpTo(row(number = ""), sourceOrdered = false))
        val item = ChapterRowRules.menuFor(row(number = ""), sourceOrdered = false).single { it.action == ChapterMenuAction.MarkUpTo }
        assertFalse(item.enabled)
    }

    @Test
    fun `mark up to here is on for a novel chapter without a number`() {
        assertTrue(ChapterRowRules.canMarkUpTo(row(number = ""), sourceOrdered = true))
    }

    @Test
    fun `mark as read and unread stay on for a chapter without a number`() {
        val first = ChapterRowRules.menuFor(row(number = ""), sourceOrdered = false).first()
        assertTrue(first.enabled)
    }

    @Test
    fun `each menu item sends the event for its chapter`() {
        val chapter = row(id = "c42")
        assertEquals(SeriesEvent.SetChapterRead("c42", read = true), ChapterRowRules.event(ChapterMenuAction.MarkRead, chapter))
        assertEquals(SeriesEvent.SetChapterRead("c42", read = false), ChapterRowRules.event(ChapterMenuAction.MarkUnread, chapter))
        assertEquals(SeriesEvent.MarkReadUpTo("c42"), ChapterRowRules.event(ChapterMenuAction.MarkUpTo, chapter))
    }

    @Test
    fun `a pick of the menu goes through the actions to the holder`() {
        val sent = mutableListOf<SeriesEvent>()
        val actions = SeriesActions { sent += it }
        actions.chapterMenu(ChapterMenuAction.MarkUnread, row(id = "c3"))
        actions.chapterMenu(ChapterMenuAction.MarkUpTo, row(id = "c4"))
        assertEquals(listOf(SeriesEvent.SetChapterRead("c3", read = false), SeriesEvent.MarkReadUpTo("c4")), sent)
    }

    @Test
    fun `a title that cannot be downloaded offers no download item`() {
        val actions = ChapterRowRules.menuFor(row(), sourceOrdered = false, canDownload = false).map { it.action }
        assertFalse(
            ChapterMenuAction.Download in actions || ChapterMenuAction.DeleteDownload in actions ||
                ChapterMenuAction.CancelDownload in actions,
        )
    }

    @Test
    fun `a chapter with no download, or a failed one, offers download`() {
        for (status in listOf(null, DownloadStatus.Failed)) {
            assertEquals(
                ChapterMenuAction.Download,
                ChapterRowRules.menuFor(row(download = status), false, canDownload = true).last().action,
            )
        }
    }

    @Test
    fun `a queued, running or paused chapter offers cancel`() {
        for (status in listOf(DownloadStatus.Queued, DownloadStatus.Downloading, DownloadStatus.Paused)) {
            assertEquals(
                ChapterMenuAction.CancelDownload,
                ChapterRowRules.menuFor(row(download = status), false, canDownload = true).last().action,
            )
        }
    }

    @Test
    fun `a saved chapter offers delete`() {
        val last = ChapterRowRules.menuFor(row(download = DownloadStatus.Completed), false, canDownload = true).last()
        assertEquals(ChapterMenuAction.DeleteDownload, last.action)
        assertTrue(last.enabled)
    }

    @Test
    fun `the download items send the download events for the row`() {
        val chapter = row(id = "c9")
        assertEquals(SeriesEvent.DownloadChapters(listOf("c9")), ChapterRowRules.event(ChapterMenuAction.Download, chapter))
        assertEquals(SeriesEvent.DeleteDownloads(listOf("c9")), ChapterRowRules.event(ChapterMenuAction.CancelDownload, chapter))
        assertEquals(SeriesEvent.DeleteDownloads(listOf("c9")), ChapterRowRules.event(ChapterMenuAction.DeleteDownload, chapter))
    }

    @Test
    fun `the header download choices send their events`() {
        assertEquals(SeriesEvent.DownloadNext(5), DownloadChoice.Next5.event())
        assertEquals(SeriesEvent.DownloadNext(10), DownloadChoice.Next10.event())
        assertEquals(SeriesEvent.DownloadUnread, DownloadChoice.Unread.event())
        assertEquals(SeriesEvent.DownloadAll, DownloadChoice.All.event())
        assertEquals(SeriesEvent.DeleteAllDownloads, DownloadChoice.DeleteAll.event())
        assertEquals(
            DownloadChoice.entries.size,
            DownloadChoice.entries
                .map { it.tag }
                .toSet()
                .size,
        )
    }

    @Test
    fun `every menu item has its own label and tag`() {
        val actions = ChapterMenuAction.entries
        assertEquals(actions.size, actions.map { it.labelRes }.toSet().size)
        assertEquals(actions.size, actions.map { it.tag }.toSet().size)
    }

    @Test
    fun `the screen reader labels follow the actions`() {
        val labels =
            ChapterMenuLabels(
                markRead = "read",
                markUnread = "unread",
                markUpTo = "up to",
                longClick = "actions",
                star = "star",
                unstar = "unstar",
            )
        assertEquals("read", labels.of(ChapterMenuAction.MarkRead))
        assertEquals("unread", labels.of(ChapterMenuAction.MarkUnread))
        assertEquals("up to", labels.of(ChapterMenuAction.MarkUpTo))
        assertEquals("star", labels.of(ChapterMenuAction.Star))
        assertEquals("unstar", labels.of(ChapterMenuAction.Unstar))
        assertEquals("actions", labels.longClick)
        assertEquals("", labels.of(ChapterMenuAction.Download))
    }

    // The bar

    @Test
    fun `a chapter never opened has no bar`() {
        assertNull(ChapterRowRules.barFraction(0.0))
        assertEquals(0, ChapterRowRules.barPercent(0.0))
    }

    @Test
    fun `a chapter in progress has a bar filled to the fraction`() {
        assertEquals(0.45f, ChapterRowRules.barFraction(0.45))
        assertEquals(45, ChapterRowRules.barPercent(0.45))
    }

    @Test
    fun `a chapter just begun still shows a sliver`() {
        assertEquals(ChapterRowRules.MIN_BAR_FILL, ChapterRowRules.barFraction(0.001))
        assertEquals(1, ChapterRowRules.barPercent(0.001))
    }

    @Test
    fun `a fraction past one cannot overfill the bar`() {
        assertEquals(1f, ChapterRowRules.barFraction(1.7))
        assertEquals(100, ChapterRowRules.barPercent(1.7))
    }

    @Test
    fun `a fraction that is not a number or below zero shows no bar`() {
        assertNull(ChapterRowRules.barFraction(Double.NaN))
        assertNull(ChapterRowRules.barFraction(-0.3))
        assertEquals(0, ChapterRowRules.barPercent(Double.NaN))
    }
}
