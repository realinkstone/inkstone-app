package moe.boundless.core.model.downloads

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DownloadSettingsTest {
    @Test
    fun `the defaults are the Flutter ones`() {
        val settings = DownloadSettings()

        assertEquals(0, settings.downloadAhead)
        assertEquals(3, settings.pageThreads)
        assertEquals(0, settings.requestDelayMs)
        assertEquals(2, settings.retryCount)
        assertEquals(2000, settings.retryDelayMs)
        assertEquals(0, settings.chapterDelaySeconds)
        assertEquals(1, settings.maxActiveSeries)
        assertEquals(MeteredPolicy.Allow, settings.meteredPolicy)
        assertEquals(AutoDownloadScope.AllLibrary, settings.autoDownloadScope)
        assertTrue(settings.autoRetryFailed)
        assertEquals(3, settings.autoRetryAttempts)
        assertEquals(DownloadSettings(), settings.bounded())
    }

    @Test
    fun `numbers outside their bounds are pulled in`() {
        val settings =
            DownloadSettings(
                downloadAhead = 9,
                pageThreads = 0,
                requestDelayMs = 9000,
                retryCount = -3,
                retryDelayMs = 100,
                chapterDelaySeconds = 99,
                maxActiveSeries = 20,
                autoRetryAttempts = 40,
            ).bounded()

        assertEquals(5, settings.downloadAhead)
        assertEquals(1, settings.pageThreads)
        assertEquals(5000, settings.requestDelayMs)
        assertEquals(0, settings.retryCount)
        assertEquals(500, settings.retryDelayMs)
        assertEquals(10, settings.chapterDelaySeconds)
        assertEquals(6, settings.maxActiveSeries)
        assertEquals(10, settings.autoRetryAttempts)
        assertEquals(1, DownloadSettings(autoRetryAttempts = 0).bounded().autoRetryAttempts)
        assertEquals(1, DownloadSettings(autoRetryAttempts = -4).bounded().autoRetryAttempts)
        assertEquals(7, DownloadSettings(autoRetryAttempts = 7).bounded().autoRetryAttempts)
    }

    @Test
    fun `the delays snap to their steps`() {
        assertEquals(300, DownloadSettings(requestDelayMs = 260).bounded().requestDelayMs)
        assertEquals(300, DownloadSettings(requestDelayMs = 250).bounded().requestDelayMs)
        assertEquals(200, DownloadSettings(requestDelayMs = 249).bounded().requestDelayMs)
        assertEquals(1500, DownloadSettings(retryDelayMs = 1400).bounded().retryDelayMs)
        assertEquals(2000, DownloadSettings(retryDelayMs = 1750).bounded().retryDelayMs)
    }

    @Test
    fun `a stored name that is unknown falls back`() {
        assertEquals(MeteredPolicy.Ask, MeteredPolicy.of("ask", MeteredPolicy.Allow))
        assertEquals(MeteredPolicy.Allow, MeteredPolicy.of("sometimes", MeteredPolicy.Allow))
        assertEquals(DownloadStatus.Failed, DownloadStatus.of("odd", DownloadStatus.Failed))
        assertEquals(ComicExportFormat.Epub, ComicExportFormat.of("epub", ComicExportFormat.CbzSingle))
        assertEquals(
            AutoDownloadScope.OnlyTitlesWithDownloads,
            AutoDownloadScope.of("onlyTitlesWithDownloads", AutoDownloadScope.AllLibrary),
        )
    }
}
