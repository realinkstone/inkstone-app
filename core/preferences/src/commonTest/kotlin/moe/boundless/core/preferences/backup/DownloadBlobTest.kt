package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.downloads.AutoDownloadScope
import moe.boundless.core.model.downloads.ComicExportFormat
import moe.boundless.core.model.downloads.DownloadSettings
import moe.boundless.core.model.downloads.MeteredPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull

/** `download_preferences_store_v1` against a blob the Flutter app writes. */
class DownloadBlobTest {
    private val harness = BlobHarness()
    private val blob = harness.blob("download_preferences_store_v1")

    private val dart =
        parse(
            """{"downloadAhead":2,"autoDownloadNewChapters":true,"wifiOnlyForAutoDownloads":true,"exportFormat":"epub",
            |"exportIncludeMetadata":false,"pageThreads":5,"requestDelayMs":600,"retryCount":4,"retryDelayMs":3000,
            |"chapterDelaySeconds":2,"meteredPolicy":"ask","maxActiveSeries":2,"autoDownloadScope":"onlyTitlesWithDownloads"}
            """.trimMargin(),
        )

    @Test
    fun `the adapter is filed under download preferences`() {
        assertEquals(BackupSectionId.DownloadPreferences, blob.section)
    }

    @Test
    fun `a fresh store reads the Flutter defaults`() =
        runTest {
            val defaults =
                parse(
                    """{"downloadAhead":0,"autoDownloadNewChapters":false,"wifiOnlyForAutoDownloads":false,"exportFormat":"cbzSingle",
                    |"exportIncludeMetadata":true,"pageThreads":3,"requestDelayMs":0,"retryCount":2,"retryDelayMs":2000,
                    |"chapterDelaySeconds":0,"meteredPolicy":"allow","maxActiveSeries":1,"autoDownloadScope":"allLibrary"}
                    """.trimMargin(),
                )

            assertEquals(defaults, blob.read())
        }

    @Test
    fun `a Flutter blob round trips`() =
        runTest {
            assertIs<Outcome.Success<Unit>>(blob.write(dart))

            assertEquals(dart, blob.read())
        }

    @Test
    fun `the fields reach the store`() =
        runTest {
            blob.write(dart)

            assertEquals(
                DownloadSettings(
                    downloadAhead = 2,
                    autoDownloadNewChapters = true,
                    wifiOnlyForAutoDownloads = true,
                    exportFormat = ComicExportFormat.Epub,
                    exportIncludeMetadata = false,
                    pageThreads = 5,
                    requestDelayMs = 600,
                    retryCount = 4,
                    retryDelayMs = 3000,
                    chapterDelaySeconds = 2,
                    meteredPolicy = MeteredPolicy.Ask,
                    maxActiveSeries = 2,
                    autoDownloadScope = AutoDownloadScope.OnlyTitlesWithDownloads,
                ),
                harness.downloads.settings.first(),
            )
        }

    @Test
    fun `the automatic retry settings of this device are not in a backup and survive a restore`() =
        runTest {
            harness.downloads.update { it.copy(autoRetryFailed = false, autoRetryAttempts = 7) }

            blob.write(dart)

            val settings = harness.downloads.settings.first()
            assertFalse(settings.autoRetryFailed)
            assertEquals(7, settings.autoRetryAttempts)
            val written = assertNotNull(blob.read())
            assertEquals(emptyList(), written.keys.filter { it.startsWith("autoRetry") })
        }

    @Test
    fun `an unknown name or a number out of bounds is repaired`() =
        runTest {
            blob.write(parse("""{"meteredPolicy":"sometimes","pageThreads":400,"exportFormat":"zip","autoDownloadScope":"x"}"""))

            val settings = harness.downloads.settings.first()
            assertEquals(MeteredPolicy.Allow, settings.meteredPolicy)
            assertEquals(10, settings.pageThreads)
            assertEquals(ComicExportFormat.CbzSingle, settings.exportFormat)
            assertEquals(AutoDownloadScope.AllLibrary, settings.autoDownloadScope)
        }
}
