package moe.boundless.feature.downloads.engine

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadTrigger
import moe.boundless.core.model.downloads.DownloadWait
import moe.boundless.core.model.security.SafetyHideLevel
import moe.boundless.core.model.security.SafetyLens
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.model.security.SourceSafetySettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TransferSummariesTest {
    private fun record(
        id: String,
        status: DownloadStatus,
        pages: Int? = null,
        done: Int = 0,
    ) = DownloadRecord(
        chapter = ChapterRef(SeriesRef("src", "manga"), id),
        mangaTitle = "A Title",
        chapterLabel = "Chapter $id",
        coverUrl = null,
        trigger = DownloadTrigger.Manual,
        status = status,
        pageCount = pages,
        downloadedPageCount = done,
    )

    @Test
    fun `the chapter being fetched is the card, with how far it is and how many wait behind it`() {
        val queue =
            listOf(
                record("1", DownloadStatus.Downloading, pages = 20, done = 5),
                record("2", DownloadStatus.Queued),
                record("3", DownloadStatus.Queued),
                record("4", DownloadStatus.Failed),
            )
        val summary = TransferSummaries.of(DownloadEngineState(active = setOf(queue[0].key)), queue)
        assertEquals(TransferSummary("A Title", "Chapter 1", 0.25, 1, 2, TransferPhase.Running), summary)
    }

    @Test
    fun `a chapter whose page count is not known yet has no fraction`() {
        val queue = listOf(record("1", DownloadStatus.Downloading))
        assertEquals(-1.0, TransferSummaries.of(DownloadEngineState(active = setOf(queue[0].key)), queue)?.fraction)
    }

    @Test
    fun `chapters held for wifi are a card of their own and chapters held for approval another`() {
        val queue = listOf(record("1", DownloadStatus.Queued), record("2", DownloadStatus.Queued))
        val wifi = TransferSummaries.of(DownloadEngineState(waits = mapOf(queue[0].key to DownloadWait.Wifi)), queue)
        assertEquals(TransferPhase.WaitingForWifi, wifi?.phase)
        assertEquals(1, wifi?.waiting)
        val approval = TransferSummaries.of(DownloadEngineState(waits = mapOf(queue[0].key to DownloadWait.CellularApproval)), queue)
        assertEquals(TransferPhase.WaitingForApproval, approval?.phase)
    }

    @Test
    fun `nothing moving and nothing held is no card, and neither is a paused or failed queue`() {
        assertNull(TransferSummaries.of(DownloadEngineState(), emptyList()))
        assertNull(
            TransferSummaries.of(DownloadEngineState(), listOf(record("1", DownloadStatus.Paused), record("2", DownloadStatus.Failed))),
        )
        assertNull(TransferSummaries.of(DownloadEngineState(), listOf(record("1", DownloadStatus.Queued))))
    }

    @Test
    fun `with App Lock on the card is generic with the count and progress kept`() {
        val queue = listOf(record("1", DownloadStatus.Downloading, pages = 20, done = 5), record("2", DownloadStatus.Queued))
        val summary = TransferSummaries.of(DownloadEngineState(active = setOf(queue[0].key)), queue, TransferPrivacy(locked = true))
        assertEquals(TransferSummary("Downloading", "", 0.25, 1, 1, TransferPhase.Running, generic = true), summary)
    }

    @Test
    fun `a held chapter is generic too when the lock is on`() {
        val queue = listOf(record("1", DownloadStatus.Queued), record("2", DownloadStatus.Queued))
        val state = DownloadEngineState(waits = mapOf(queue[0].key to DownloadWait.Wifi))
        val summary = TransferSummaries.of(state, queue, TransferPrivacy(locked = true))!!
        assertEquals("", summary.detail)
        assertEquals(1, summary.waiting)
        assertEquals(true, summary.generic)
    }

    @Test
    fun `with no lock and nothing hidden the title is named`() {
        val queue = listOf(record("1", DownloadStatus.Downloading, pages = 10, done = 1))
        val summary = TransferSummaries.of(DownloadEngineState(active = setOf(queue[0].key)), queue, TransferPrivacy())!!
        assertEquals("A Title", summary.title)
        assertEquals(false, summary.generic)
    }

    @Test
    fun `a series the content rules hide from outward surfaces is generic without the lock`() {
        val mature =
            InstalledSource(
                id = "src",
                name = "src",
                version = "1",
                repoUrl = "https://example.com/repo",
                medium = SourceMedium.Comics,
                description = null,
                website = null,
                iconUrl = null,
                rating = SourceContentRating.Mature,
                language = null,
                sha256 = null,
                hosts = emptyList(),
                settingsSchema = emptyList(),
            )
        val safety = SourceSafetySettings().withLevel(SafetySurface.HomeWidget, SafetyHideLevel.MatureAndRestricted)
        val lens = SafetyLens.of(ContentRules(safety = safety), listOf(mature))
        val queue = listOf(record("1", DownloadStatus.Downloading, pages = 10, done = 5))
        val summary = TransferSummaries.of(DownloadEngineState(active = setOf(queue[0].key)), queue, TransferPrivacy(lens = lens))!!
        assertEquals(true, summary.generic)
        assertEquals("Downloading", summary.title)
    }
}
